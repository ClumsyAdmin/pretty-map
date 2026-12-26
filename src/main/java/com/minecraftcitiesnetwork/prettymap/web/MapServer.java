package com.minecraftcitiesnetwork.prettymap.web;

import com.minecraftcitiesnetwork.prettymap.skin.FaceStore;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Serves the page, the drawn map and the live news. Gives out nothing but files whose names it knows. */
public final class MapServer implements AutoCloseable {

    private static final Pattern PAGE = Pattern.compile("/[a-z0-9-]+(\\.[a-z0-9-]+)*\\.(js|css|html|woff2|png|webp|svg)");
    private static final Pattern DATA =
            Pattern.compile("/data/(shapes\\.json\\.gz|textures\\.gz|(worlds/[a-z0-9_][a-z0-9_.-]*/)?"
                    + "(list\\.gz|tops\\.gz|[0-6]/-?\\d{1,7}_-?\\d{1,7}\\.gz))");
    private static final Pattern FACE = Pattern.compile("/faces/([0-9a-f]+)\\.png");
    private static final Pattern ICON = Pattern.compile("/icons/([a-z0-9_.-]{1,130})\\.png");
    private static final Pattern VERSION = Pattern.compile("v=(\\d{1,18})(?:&from=(\\d{1,18}))?");
    private static final Pattern WORLD = Pattern.compile("world=([a-z0-9_.-]*)");
    private static final Map<String, String> TYPES = Map.of("js", "text/javascript", "css", "text/css", "html",
            "text/html; charset=utf-8", "woff2", "font/woff2", "png", "image/png", "webp", "image/webp", "svg",
            "image/svg+xml", "json", "application/json", "gz", "application/octet-stream");
    private static final String KEEP = "public, max-age=31536000, immutable";
    private static final String ASK = "no-cache";
    private static final String NEVER = "no-store";
    /** Long enough that the workers of one page share its files, too short to outlive an update. */
    private static final String SHARE = "max-age=10";
    private static final int BEAT_SECONDS = 20;

    private final HttpServer server;
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final MapFiles files;
    private final Supplier<String> about;
    private final Function<String, LiveFeed> feeds;
    private final FaceStore faces;
    private final Logger logger;
    private final Extras extras;
    /** The files of the page, packed once. */
    private final Map<String, byte[]> pageFiles = new ConcurrentHashMap<>();

    /** What comes from the memory of the plugin and not from files. */
    public interface Extras {

        /** All markers of a world, as packed JSON. */
        byte @NotNull [] markers(@NotNull String worldId) throws IOException;

        /** The PNG file with this name, or null. */
        byte @Nullable [] icon(@NotNull String name);
    }

    /**
     * @param files   the drawn map
     * @param about   what the page has to know before anything else, as JSON
     * @param feeds   finds the news of a world by its name, which is empty when the page did not name one
     */
    public MapServer(@NotNull InetSocketAddress address, @NotNull MapFiles files, @NotNull Supplier<String> about,
                     @NotNull Function<String, LiveFeed> feeds, @NotNull FaceStore faces, @NotNull Extras extras,
                     @NotNull Logger logger) throws IOException {
        this.files = files;
        this.about = about;
        this.feeds = feeds;
        this.faces = faces;
        this.extras = extras;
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
            } else if (path.equals("/markers.json")) {
                send(exchange, this.extras.markers(world(exchange)), "gz", ASK);
            } else if (ICON.matcher(path).matches()) {
                icon(exchange, path.substring("/icons/".length(), path.length() - ".png".length()));
            } else if (DATA.matcher(path).matches()) {
                data(exchange, path.substring("/data/".length()));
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

    private void icon(@NotNull HttpExchange exchange, @NotNull String name) throws IOException {
        byte[] picture = this.extras.icon(name);
        if (picture == null) {
            empty(exchange, 404);
        } else if (!isKnown(exchange, '"' + Integer.toHexString(Arrays.hashCode(picture)) + '"')) {
            send(exchange, picture, "png", ASK);
        }
    }

    /** The world a page asks about, or an empty text for the first one. */
    private static @NotNull String world(@NotNull HttpExchange exchange) {
        String query = exchange.getRequestURI().getQuery();
        Matcher named = WORLD.matcher(query == null ? "" : query);
        return named.matches() ? named.group(1) : "";
    }

    private void data(@NotNull HttpExchange exchange, @NotNull String path) throws IOException {
        String query = exchange.getRequestURI().getQuery();
        Matcher version = VERSION.matcher(query == null ? "" : query);
        boolean isNamed = version.matches();
        MapFile file = this.files.read(path, isNamed ? Long.parseLong(version.group(1)) : -1,
                isNamed && version.group(2) != null ? Long.parseLong(version.group(2)) : -1);
        if (file == null) {
            empty(exchange, 404);
        } else if (isNamed) {
            // A file asked for by its version never changes. If it just did, nobody may keep it under this address
            send(exchange, file.packed(), "gz", file.isFixed() ? KEEP : NEVER);
        } else if (!isKnown(exchange, '"' + Integer.toHexString(Arrays.hashCode(file.packed())) + '"')) {
            send(exchange, file.packed(), "gz", ASK);
        }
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
        LiveFeed feed = this.feeds.apply(world(exchange));
        if (feed == null) {
            empty(exchange, 404);
            return;
        }
        BlockingQueue<String> news = feed.open();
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
            feed.close(news);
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
        this.server.stop(0);
        this.threads.shutdownNow();
    }
}
