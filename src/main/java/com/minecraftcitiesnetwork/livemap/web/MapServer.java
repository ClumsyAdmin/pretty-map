package com.minecraftcitiesnetwork.livemap.web;

import com.minecraftcitiesnetwork.livemap.skin.FaceStore;
import com.minecraftcitiesnetwork.livemap.store.Pack;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/** Serves the page, the drawn map and the live news. Gives out nothing but files whose names it knows. */
public final class MapServer implements AutoCloseable {

    private static final Pattern PAGE = Pattern.compile("/[a-z0-9-]+(\\.[a-z0-9-]+)*\\.(js|css|html|woff2|png|webp|svg)");
    private static final Pattern DATA =
            Pattern.compile("/data/(list\\.gz|shapes\\.json\\.gz|textures\\.gz|tops\\.gz|[0-6]/-?\\d{1,7}_-?\\d{1,7}\\.gz)");
    private static final Pattern FACE = Pattern.compile("/faces/([0-9a-f]+)\\.png");
    private static final Map<String, String> TYPES = Map.of("js", "text/javascript", "css", "text/css", "html",
            "text/html; charset=utf-8", "woff2", "font/woff2", "png", "image/png", "webp", "image/webp", "svg",
            "image/svg+xml", "json", "application/json", "gz", "application/octet-stream");
    private static final String KEEP = "public, max-age=31536000, immutable";
    private static final String ASK = "no-cache";
    /** Long enough that the workers of one page share its files, too short to outlive an update. */
    private static final String SHARE = "max-age=10";
    private static final int BEAT_SECONDS = 20;

    private final HttpServer server;
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final Path folder;
    private final Supplier<String> about;
    private final LiveFeed feed;
    private final FaceStore faces;
    private final Logger logger;
    /** The files of the page, packed once. */
    private final Map<String, byte[]> pageFiles = new ConcurrentHashMap<>();

    /**
     * @param folder  where the drawn map lies
     * @param about   what the page has to know before anything else, as JSON
     */
    public MapServer(@NotNull InetSocketAddress address, @NotNull Path folder, @NotNull Supplier<String> about,
                     @NotNull LiveFeed feed, @NotNull FaceStore faces, @NotNull Logger logger) throws IOException {
        this.folder = folder;
        this.about = about;
        this.feed = feed;
        this.faces = faces;
        this.logger = logger;
        this.server = HttpServer.create(address, 256);
        this.server.setExecutor(this.threads);
        this.server.createContext("/", this::answer);
        this.server.start();
    }

    public int port() {
        return this.server.getAddress().getPort();
    }

    private void answer(@NotNull HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            if (!exchange.getRequestMethod().equals("GET")) {
                empty(exchange, 405);
            } else if (path.equals("/live")) {
                live(exchange);
            } else if (path.equals("/map.json")) {
                send(exchange, this.about.get().getBytes(StandardCharsets.UTF_8), "json", ASK);
            } else if (DATA.matcher(path).matches()) {
                data(exchange, this.folder.resolve(path.substring("/data/".length())));
            } else if (path.startsWith("/faces/")) {
                face(exchange, FACE.matcher(path));
            } else {
                page(exchange, path.equals("/") ? "/index.html" : path);
            }
        } catch (IOException ex) {
            // The visitor left in the middle, which happens all the time
            this.logger.log(Level.FINEST, "A page went away", ex);
        } catch (RuntimeException ex) {
            this.logger.log(Level.WARNING, "The map could not answer a request.", ex);
        }
    }

    private void page(@NotNull HttpExchange exchange, @NotNull String path) throws IOException {
        if (!PAGE.matcher(path).matches()) {
            empty(exchange, 404);
            return;
        }
        byte[] content = this.pageFiles.get(path);
        if (content == null) {
            try (InputStream in = MapServer.class.getResourceAsStream("/web" + path)) {
                if (in == null) {
                    empty(exchange, 404);
                    return;
                }
                content = Pack.zip(in.readAllBytes());
                this.pageFiles.put(path, content);
            }
        }
        if (isKnown(exchange, '"' + Integer.toHexString(Arrays.hashCode(content)) + '"')) {
            return;
        }
        exchange.getResponseHeaders().set("Vary", "Accept-Encoding");
        String accepted = exchange.getRequestHeaders().getFirst("Accept-Encoding");
        if (accepted != null && accepted.contains("gzip")) {
            exchange.getResponseHeaders().set("Content-Encoding", "gzip");
        } else {
            content = Pack.unzip(content);
        }
        send(exchange, content, ending(path), path.equals("/index.html") ? ASK : SHARE);
    }

    private void data(@NotNull HttpExchange exchange, @NotNull Path file) throws IOException {
        if (Files.notExists(file)) {
            empty(exchange, 404);
            return;
        }
        // A file asked for by its version never changes. Without one the browser has to ask each time
        boolean isNamed = exchange.getRequestURI().getQuery() != null;
        String tag = '"' + Long.toHexString(Files.getLastModifiedTime(file).toMillis()) + '-' + Files.size(file) + '"';
        if (isKnown(exchange, tag)) {
            return;
        }
        send(exchange, Files.readAllBytes(file), "gz", isNamed ? KEEP : ASK);
    }

    private void face(@NotNull HttpExchange exchange, @NotNull Matcher path) throws IOException {
        byte[] face = path.matches() ? this.faces.read(path.group(1)) : null;
        if (face == null) {
            empty(exchange, 404);
        } else {
            // Another skin has another address
            send(exchange, face, "png", KEEP);
        }
    }

    private static boolean isKnown(@NotNull HttpExchange exchange, @NotNull String tag) throws IOException {
        exchange.getResponseHeaders().set("ETag", tag);
        if (!tag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
            return false;
        }
        exchange.getResponseHeaders().set("Cache-Control", ASK);
        empty(exchange, 304);
        return true;
    }

    private void live(@NotNull HttpExchange exchange) throws IOException {
        BlockingQueue<String> news = this.feed.open();
        if (news == null) {
            empty(exchange, 503);
            return;
        }
        try {
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.getResponseHeaders().set("X-Accel-Buffering", "no");
            exchange.sendResponseHeaders(200, 0);
            OutputStream out = exchange.getResponseBody();
            String next = "retry: 5000\n\n";
            while (next == null || !next.equals(LiveFeed.END)) {
                // A beat now and then shows whether the page is still there
                out.write((next == null ? ":\n\n" : next).getBytes(StandardCharsets.UTF_8));
                out.flush();
                next = news.poll(BEAT_SECONDS, TimeUnit.SECONDS);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } finally {
            this.feed.close(news);
        }
    }

    private static @NotNull String ending(@NotNull String path) {
        return path.substring(path.lastIndexOf('.') + 1);
    }

    private static void send(@NotNull HttpExchange exchange, byte @NotNull [] content, @NotNull String ending,
                             @NotNull String keep) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", TYPES.get(ending));
        exchange.getResponseHeaders().set("Cache-Control", keep);
        exchange.sendResponseHeaders(200, content.length == 0 ? -1 : content.length);
        exchange.getResponseBody().write(content);
    }

    private static void empty(@NotNull HttpExchange exchange, int status) throws IOException {
        exchange.sendResponseHeaders(status, -1);
    }

    @Override
    public void close() {
        this.feed.closeAll();
        this.server.stop(0);
        this.threads.shutdownNow();
    }
}
