package com.minecraftcitiesnetwork.prettymap.skin;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gets the faces of players from Mojang's skins, and keeps them in memory and on disk. Visitors get them from here, so
 * their browsers never ask Mojang. Only players on the map start a download, never a visitor.
 */
public final class FaceStore implements AutoCloseable {

    public static final URI MOJANG = URI.create("https://textures.minecraft.net/texture/");

    private static final Pattern PATH = Pattern.compile("/texture/([0-9a-f]{1,64})");
    /** The start of a texture's id tells skins apart well enough, and every page gets it for every player. */
    private static final int KEY_LENGTH = 20;
    private static final Pattern KEY = Pattern.compile("[0-9a-f]{1," + KEY_LENGTH + "}");
    private static final int IN_MEMORY = 2000;
    private static final int LARGEST_SKIN = 64 * 1024;
    private static final int AT_ONCE = 4;
    /** Old faces go after this long. Whoever still plays gets a new one. */
    private static final Duration KEEP = Duration.ofDays(60);
    private static final Duration RETRY = Duration.ofMinutes(10);

    private final Path folder;
    private final URI skins;
    private final Duration patience;
    private final Logger logger;
    private final HttpClient client;
    private final ExecutorService threads =
            Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("PrettyMap faces").factory());
    /** Whoever has waited for longest comes first. */
    private final Semaphore free = new Semaphore(AT_ONCE, true);
    private final Map<String, byte[]> faces = new LinkedHashMap<>(16, .75f, true) {
        @Override
        protected boolean removeEldestEntry(@NotNull Map.Entry<String, byte[]> eldest) {
            return size() > IN_MEMORY;
        }
    };
    /** Faces on their way, and those that failed and may be tried again at a time. */
    private final Map<String, Instant> notBefore = new ConcurrentHashMap<>();
    private volatile boolean hasWarned;

    /**
     * @param skins    where skins come from; the id of a texture is added
     * @param patience how long one download may take in all
     */
    public FaceStore(@NotNull Path folder, @NotNull URI skins, @NotNull Duration patience, @NotNull Logger logger) {
        this.folder = folder;
        this.skins = skins;
        this.patience = patience;
        this.logger = logger;
        this.client = HttpClient.newBuilder().connectTimeout(patience).followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.threads.execute(this::forgetOld);
    }

    /** The id of a skin. Null when the address is not one of Mojang's, as a player's profile can say anything. */
    public static @Nullable String textureIn(@Nullable URL skin) {
        if (skin == null || !skin.getProtocol().equals("https") && !skin.getProtocol().equals("http")
                || !skin.getAuthority().equals(MOJANG.getHost())) {
            return null;
        }
        Matcher path = PATH.matcher(skin.getFile());
        return path.matches() ? path.group(1) : null;
    }

    /** The key of a face if it is here already. Otherwise null, and it is sent for. Never waits. */
    public @Nullable String keyOf(@NotNull String texture) {
        String key = texture.substring(0, Math.min(KEY_LENGTH, texture.length()));
        if (inMemory(key) != null) {
            return key;
        }
        Instant now = Instant.now();
        Instant until = this.notBefore.get(key);
        if (until == null || now.isAfter(until)) {
            this.notBefore.put(key, Instant.MAX);
            this.threads.execute(() -> fetchInTurn(texture, key));
        }
        return null;
    }

    /** The picture of a face, for a visitor. Never starts a download. */
    public byte @Nullable [] read(@NotNull String key) throws IOException {
        if (!KEY.matcher(key).matches()) {
            return null;
        }
        byte[] face = inMemory(key);
        return face != null || Files.notExists(file(key)) ? face : Files.readAllBytes(file(key));
    }

    private byte @Nullable [] inMemory(@NotNull String key) {
        synchronized (this.faces) {
            return this.faces.get(key);
        }
    }

    private @NotNull Path file(@NotNull String key) {
        return this.folder.resolve(key + ".png");
    }

    private void fetchInTurn(@NotNull String texture, @NotNull String key) {
        try {
            this.free.acquire();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return;
        }
        try {
            fetch(texture, key);
        } finally {
            this.free.release();
        }
    }

    private void fetch(@NotNull String texture, @NotNull String key) {
        try {
            Path file = file(key);
            byte[] face;
            if (Files.exists(file)) {
                face = Files.readAllBytes(file);
            } else {
                face = Face.from(download(texture));
                Files.createDirectories(this.folder);
                Path fresh = this.folder.resolve(key + ".new");
                Files.write(fresh, face);
                Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
            }
            synchronized (this.faces) {
                this.faces.put(key, face);
            }
            this.notBefore.remove(key);
        } catch (IOException ex) {
            this.notBefore.put(key, Instant.now().plus(RETRY));
            this.logger.log(this.hasWarned ? Level.FINE : Level.WARNING,
                    "Could not get a player's skin, so the map shows a plain head: " + ex.getMessage());
            this.hasWarned = true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private byte @NotNull [] download(@NotNull String texture) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(this.skins.resolve(texture)).build();
        CompletableFuture<HttpResponse<byte[]>> answer = this.client.sendAsync(request,
                HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), LARGEST_SKIN));
        try {
            // The client's own time limit ends when the first bytes arrive; this one covers all of them
            HttpResponse<byte[]> whole = answer.get(this.patience.toMillis(), TimeUnit.MILLISECONDS);
            if (whole.statusCode() != 200) {
                throw new IOException(this.skins.getHost() + " answered " + whole.statusCode());
            }
            return whole.body();
        } catch (ExecutionException ex) {
            throw new IOException(ex.getCause());
        } catch (TimeoutException ex) {
            throw new IOException(this.skins.getHost() + " took too long", ex);
        } finally {
            answer.cancel(true);
        }
    }

    private void forgetOld() {
        if (Files.notExists(this.folder)) {
            return;
        }
        Instant oldest = Instant.now().minus(KEEP);
        try (DirectoryStream<Path> files = Files.newDirectoryStream(this.folder, "*.{png,new}")) {
            for (Path file : files) {
                if (Files.getLastModifiedTime(file).toInstant().isBefore(oldest)) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not tidy the faces of players.", ex);
        }
    }

    @Override
    public void close() {
        this.threads.shutdownNow();
        this.client.shutdownNow();
    }
}
