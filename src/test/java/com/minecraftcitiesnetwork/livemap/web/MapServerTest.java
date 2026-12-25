package com.minecraftcitiesnetwork.livemap.web;

import com.minecraftcitiesnetwork.livemap.skin.FaceStore;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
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
    private FaceStore faces;
    private MapServer server;

    @BeforeEach
    void start() throws IOException {
        Files.createDirectories(this.folder.resolve("map/0"));
        Files.writeString(this.folder.resolve("map/0/-1_2.gz"), "piece");
        Files.writeString(this.folder.resolve("map/chunks.gz"), "private");
        Files.writeString(this.folder.resolve("secret.gz"), "private");
        Files.createDirectories(this.folder.resolve("faces"));
        Files.writeString(this.folder.resolve("faces/0a1b.png"), "face");
        Files.writeString(this.folder.resolve("faces/0a1b.new"), "half");
        this.faces = new FaceStore(this.folder.resolve("faces"), URI.create("http://127.0.0.1:1/"),
                Duration.ofSeconds(1), Logger.getLogger("test"));
        this.server = new MapServer(new InetSocketAddress("127.0.0.1", 0), this.folder.resolve("map"), () -> "{}",
                this.feed, this.faces, Logger.getLogger("test"));
    }

    @AfterEach
    void stop() {
        this.server.close();
        this.faces.close();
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
        HttpResponse<String> answer = get("/data/0/-1_2.gz?v=3");
        Assertions.assertEquals("piece", answer.body());
        Assertions.assertTrue(answer.headers().firstValue("Cache-Control").orElse("").contains("immutable"));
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
    void thePageIsSentPackedToThoseWhoTakeIt() throws IOException, InterruptedException {
        HttpResponse<String> plain = get("/view.js");
        Assertions.assertTrue(plain.body().contains("import"));
        HttpResponse<String> packed = get("/view.js", "Accept-Encoding", "gzip, br");
        Assertions.assertEquals("gzip", packed.headers().firstValue("Content-Encoding").orElse(""));
        Assertions.assertFalse(packed.body().contains("import"));
    }

    @Test
    void nothingElseIsGivenOut() throws IOException, InterruptedException {
        for (String path : new String[] {"/data/chunks.gz", "/data/../secret.gz", "/data/%2e%2e/secret.gz",
                "/../settings.yml", "/settings.yml", "/paper-plugin.yml", "/data/0/", "/web", "/data/0/9_9.gz",
                "/faces/", "/faces/0a1c.png", "/faces/0A1B.png", "/faces/0a1b.new", "/faces/../secret.png",
                "/faces/%2e%2e/secret.png"}) {
            Assertions.assertEquals(404, get(path).statusCode(), path);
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
                        URI.create("http://127.0.0.1:" + this.server.port() + "/live")).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        try (BufferedReader lines = new BufferedReader(
                new InputStreamReader(live.body(), StandardCharsets.UTF_8))) {
            Assertions.assertEquals("retry: 5000", lines.readLine());
            this.feed.sendChange("{\"a\":1}");
            Assertions.assertEquals("", lines.readLine());
            // Who is there comes first, also when that is nobody
            Assertions.assertEquals("event: players", lines.readLine());
            Assertions.assertEquals("data: []", lines.readLine());
            Assertions.assertEquals("", lines.readLine());
            Assertions.assertEquals("event: change", lines.readLine());
            Assertions.assertEquals("data: {\"a\":1}", lines.readLine());
        }
    }
}
