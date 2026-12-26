package com.minecraftcitiesnetwork.prettymap.web;

import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(20)
class MapServerTest {

    @TempDir
    private Path folder;
    private final LiveFeed feed = new LiveFeed();
    private final HttpClient client = HttpClient.newHttpClient();
    private MapServer server;

    @BeforeEach
    void start() throws IOException {
        Files.createDirectories(this.folder.resolve("map/0"));
        Files.writeString(this.folder.resolve("map/0/-1_2.gz"), "piece");
        Files.writeString(this.folder.resolve("map/chunks.gz"), "private");
        Files.createDirectories(this.folder.resolve("map/worlds/the_end/0"));
        Files.writeString(this.folder.resolve("map/worlds/the_end/0/1_1.gz"), "end");
        Files.writeString(this.folder.resolve("map/worlds/the_end/chunks.gz"), "private");
        Files.writeString(this.folder.resolve("secret.gz"), "private");
        this.server = new MapServer(this::read, () -> "{}", () -> "{\"about\":\"</script>\"}",
                world -> world.isEmpty() || world.equals("the_end") ? this.feed : null, new OneFace(), new NoExtras(),
                Logger.getLogger("test"));
        this.server.moveTo(new WebAddress("127.0.0.1", 0, null));
    }

    private @Nullable MapFile read(@NotNull String path, long wanted, long has, boolean takesBrotli)
            throws IOException {
        if (takesBrotli && has < 0) {
            return new MapFile("small".getBytes(StandardCharsets.UTF_8), true, true);
        }
        Path file = this.folder.resolve("map").resolve(path);
        return Files.exists(file) ? new MapFile(Files.readAllBytes(file), wanted == 5) : null;
    }

    private static final class OneFace implements People {

        @Override
        public boolean areShown() {
            return true;
        }

        @Override
        public byte @Nullable [] face(@NotNull String key) {
            return key.equals("0a1b") ? "face".getBytes(StandardCharsets.UTF_8) : null;
        }
    }

    private static final class NoExtras implements MapServer.Extras {

        @Override
        public byte @NotNull [] markers(@NotNull String worldId) {
            return worldId.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public byte @Nullable [] icon(@NotNull String name) {
            return name.equals("shop") ? new byte[] {1} : null;
        }
    }

    @AfterEach
    void stop() {
        this.server.close();
        this.client.close();
    }

    private @NotNull HttpResponse<String> get(@NotNull String path, @NotNull String... headers)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + this.server.port() + path));
        if (headers.length > 0) {
            request.headers(headers);
        }
        return this.client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void piecesWithAVersionAreKeptForGood() throws IOException, InterruptedException {
        HttpResponse<String> answer = get("/data/0/-1_2.gz?v=5");
        Assertions.assertEquals("piece", answer.body());
        Assertions.assertTrue(answer.headers().firstValue("Cache-Control").orElse("").contains("immutable"));
    }

    @Test
    void onlyThoseWhoTakeBrotliGetIt() throws IOException, InterruptedException {
        for (String accepted : List.of("br", "gzip, deflate, br, zstd", "gzip,br;q=0.5", "br; q=1.0")) {
            HttpResponse<String> answer = get("/data/0/-1_2.gz?v=5", "Accept-Encoding", accepted);
            Assertions.assertEquals("small", answer.body(), accepted);
            Assertions.assertEquals("br", answer.headers().firstValue("Content-Encoding").orElse(""));
            Assertions.assertEquals("Accept-Encoding", answer.headers().firstValue("Vary").orElse(""));
        }
        for (String accepted : List.of("gzip, deflate", "gzip, br;q=0", "br;q=0.000", "brown", "zstd")) {
            HttpResponse<String> answer = get("/data/0/-1_2.gz?v=5", "Accept-Encoding", accepted);
            Assertions.assertEquals("piece", answer.body(), accepted);
            Assertions.assertTrue(answer.headers().firstValue("Content-Encoding").isEmpty());
            Assertions.assertEquals("Accept-Encoding", answer.headers().firstValue("Vary").orElse(""));
        }
        Assertions.assertEquals("piece", get("/data/0/-1_2.gz", "Accept-Encoding", "br").body(), "no version");
    }

    @Test
    void facesAreKeptForGood() throws IOException, InterruptedException {
        HttpResponse<String> answer = get("/faces/0a1b.png");
        Assertions.assertEquals("face", answer.body());
        Assertions.assertEquals("image/png", answer.headers().firstValue("Content-Type").orElse(""));
        Assertions.assertTrue(answer.headers().firstValue("Cache-Control").orElse("").contains("immutable"));
        Assertions.assertTrue(get("/faces/0a1c.png").headers().firstValue("Cache-Control").isEmpty());
    }

    @Test
    void everyWorldHasItsOwnFiles() throws IOException, InterruptedException {
        Assertions.assertEquals("end", get("/data/worlds/the_end/0/1_1.gz?v=1").body());
    }

    @Test
    void markersAndIconsAreThere() throws IOException, InterruptedException {
        Assertions.assertEquals("the_end", get("/markers.json?world=the_end").body());
        Assertions.assertEquals("image/png", get("/icons/shop.png").headers().firstValue("Content-Type").orElse(""));
        Assertions.assertEquals(404, get("/icons/other.png").statusCode());
    }

    @Test
    void thePageIsSentPackedToThoseWhoTakeIt() throws IOException, InterruptedException {
        HttpResponse<String> plain = get("/view.js");
        Assertions.assertTrue(plain.body().contains("import"));
        HttpResponse<String> packed = get("/view.js", "Accept-Encoding", "gzip, br");
        Assertions.assertEquals("gzip", packed.headers().firstValue("Content-Encoding").orElse(""));
        Assertions.assertFalse(packed.body().contains("import"));
    }

    @Test
    void scriptsAreKeptForGoodUnderTheirVersion() throws IOException, InterruptedException {
        Matcher script = Pattern.compile("\"(page/[0-9a-f]+)/city\\.js\"").matcher(get("/").body());
        Assertions.assertTrue(script.find());
        HttpResponse<String> answer = get("/" + script.group(1) + "/city.js");
        Assertions.assertEquals(get("/city.js").body(), answer.body());
        Assertions.assertTrue(keeping(answer).contains("immutable"));
        Assertions.assertFalse(keeping(get("/city.js")).contains("immutable"));
        Assertions.assertFalse(keeping(get("/page/0/city.js")).contains("immutable"));
        Assertions.assertEquals("no-cache", keeping(get("/")));
        Assertions.assertEquals(404, get("/" + script.group(1) + "/none.js").statusCode());
    }

    private static String keeping(HttpResponse<String> answer) {
        return answer.headers().firstValue("Cache-Control").orElse("");
    }

    @Test
    void nothingElseIsGivenOut() throws IOException, InterruptedException {
        for (String path : new String[] {"/data/chunks.gz", "/data/../secret.gz", "/data/%2e%2e/secret.gz",
                "/../settings.yml", "/settings.yml", "/paper-plugin.yml", "/data/0/", "/web",
                "/data/worlds/the_end/chunks.gz", "/data/worlds/the_end/0/../chunks.gz",
                "/data/worlds/%2e%2e/0/-1_2.gz", "/live?world=other", "/data/0/9_9.gz",
                "/faces/", "/faces/0a1c.png", "/faces/0A1B.png", "/faces/0a1b.new", "/faces/../secret.png",
                "/faces/%2e%2e/secret.png"}) {
            // The web server itself turns down addresses that try to climb out of a folder
            int status = get(path).statusCode();
            Assertions.assertTrue(status == 404 || status == 400, path + " " + status);
        }
    }

    @Test
    void theHeadersCanBeAskedForAlone() throws IOException, InterruptedException {
        HttpResponse<String> answer = this.client.send(HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + this.server.port() + "/data/0/-1_2.gz?v=5")).HEAD().build(),
                HttpResponse.BodyHandlers.ofString());
        Assertions.assertEquals(200, answer.statusCode());
        Assertions.assertEquals("5", answer.headers().firstValue("Content-Length").orElse(""));
        Assertions.assertEquals("", answer.body());
    }

    @Test
    void nothingCanBeSent() throws IOException, InterruptedException {
        HttpRequest post = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.server.port() + "/"))
                .POST(HttpRequest.BodyPublishers.ofString("text")).build();
        Assertions.assertEquals(405, this.client.send(post, HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    void pagesThatLeaveAreForgotten() throws IOException, InterruptedException {
        HttpResponse<InputStream> live = this.client.send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + this.server.port() + "/live")).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        Assertions.assertEquals(1, this.feed.pages());
        live.body().close();
        while (this.feed.pages() > 0) {
            this.feed.sendPlayers("[]");
            Thread.sleep(20);
        }
    }

    @Test
    void aBrowserThatHasThePageAlreadyGetsNothing() throws IOException, InterruptedException {
        HttpResponse<String> first = get("/");
        Assertions.assertEquals(200, first.statusCode());
        String tag = first.headers().firstValue("ETag").orElseThrow();
        Assertions.assertEquals(304, get("/", "If-None-Match", tag).statusCode());
    }

    @Test
    void openPagesHearTheNews() throws IOException, InterruptedException {
        HttpResponse<InputStream> live = this.client.send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + this.server.port() + "/live?world=the_end")).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        try (BufferedReader lines = new BufferedReader(
                new InputStreamReader(live.body(), StandardCharsets.UTF_8))) {
            Assertions.assertEquals("retry: 5000", lines.readLine());
            this.feed.sendChange(() -> "{\"a\":1}", 7);
            Assertions.assertEquals("", lines.readLine());
            // Who is there comes first, also when that is nobody
            Assertions.assertEquals("event: players", lines.readLine());
            Assertions.assertEquals("data: []", lines.readLine());
            Assertions.assertEquals("", lines.readLine());
            // Which version there was, so that the page finds out whether it missed something
            Assertions.assertEquals("event: version", lines.readLine());
            Assertions.assertEquals("data: 0", lines.readLine());
            Assertions.assertEquals("", lines.readLine());
            Assertions.assertEquals("event: change", lines.readLine());
            Assertions.assertEquals("data: {\"a\":1}", lines.readLine());
        }
    }
}
