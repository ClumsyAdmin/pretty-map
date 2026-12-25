package com.minecraftcitiesnetwork.livemap;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.minecraftcitiesnetwork.livemap.build.MapArea;
import com.minecraftcitiesnetwork.livemap.build.MapWorker;
import com.minecraftcitiesnetwork.livemap.build.ShapeFiles;
import com.minecraftcitiesnetwork.livemap.settings.LiveMapSettings;
import com.minecraftcitiesnetwork.livemap.shape.Assets;
import com.minecraftcitiesnetwork.livemap.shape.BlockShapes;
import com.minecraftcitiesnetwork.livemap.skin.FaceStore;
import com.minecraftcitiesnetwork.livemap.store.PieceStore;
import com.minecraftcitiesnetwork.livemap.web.LiveFeed;
import com.minecraftcitiesnetwork.livemap.web.MapServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/** The map while it runs: the thread that draws it, and the server that shows it. Needs no Minecraft server. */
public final class LiveMap implements AutoCloseable {

    private static final long STOP_WITHIN = 20_000;
    private static final Duration SKIN_WITHIN = Duration.ofSeconds(10);

    private final Assets assets;
    private final MapWorker worker;
    private final Thread thread;
    private final MapServer server;
    private final LiveFeed feed = new LiveFeed();
    private final FaceStore faces;
    private final Logger logger;

    /**
     * What the map needs from the world around it.
     *
     * @param regions  the folder with the world's region files
     * @param packs    where textures come from, the winning pack first
     * @param defaults the properties of a block when nothing else is said
     */
    public record Surroundings(@NotNull Path regions, int seaLevel, @NotNull List<Path> packs,
                               @NotNull Function<String, Map<String, String>> defaults,
                               @NotNull BooleanSupplier isServerBusy) {
    }

    public LiveMap(@NotNull AtomicReference<LiveMapSettings> settings, @NotNull Path folder,
                   @NotNull Surroundings around, @NotNull Logger logger) throws IOException {
        this.logger = logger;
        LiveMapSettings now = settings.get();
        MapArea area = new MapArea(now.middleX(), now.middleZ(), now.radius(), around.seaLevel());
        Files.createDirectories(folder);
        this.assets = new Assets(around.packs(), logger);
        BlockShapes shapes = new BlockShapes(this.assets, around.defaults(), ShapeFiles.known(folder));
        ShapeFiles shapeFiles = new ShapeFiles(folder);
        PieceStore store = new PieceStore(folder);
        this.worker = new MapWorker(area, around.regions(), folder, shapes, shapeFiles, store, around.isServerBusy(),
                () -> settings.get().corePercent(),
                change -> this.feed.sendChange(json(change, store, shapeFiles)), logger);
        this.faces = new FaceStore(folder.resolveSibling("faces"), FaceStore.MOJANG, SKIN_WITHIN, logger);
        this.server = new MapServer(new InetSocketAddress(now.address(), now.port()), folder,
                () -> about(settings.get().title(), now.showPlayers(), area, shapeFiles), this.feed, this.faces, logger);
        this.thread = Thread.ofPlatform().name("LiveMap").priority(Thread.MIN_PRIORITY).daemon()
                .unstarted(this.worker);
        this.thread.start();
    }

    private static @NotNull String about(@NotNull String title, boolean hasPlayers, @NotNull MapArea area,
                                         @NotNull ShapeFiles shapes) {
        JsonObject json = new JsonObject();
        json.addProperty("title", title);
        json.addProperty("players", hasPlayers);
        json.add("middle", new Gson().toJsonTree(new int[] {area.middleX(), area.middleZ()}));
        json.addProperty("radius", area.radius());
        json.addProperty("sea", area.seaLevel());
        json.addProperty("west", area.west());
        json.addProperty("north", area.north());
        json.addProperty("size", area.size());
        json.addProperty("shapes", shapes.version());
        return json.toString();
    }

    private static @NotNull String json(@NotNull MapWorker.Change change, @NotNull PieceStore store,
                                        @NotNull ShapeFiles shapes) {
        JsonArray files = new JsonArray();
        for (PieceStore.Key key : change.files()) {
            files.add(new Gson().toJsonTree(new int[] {key.level(), key.x(), key.z(), store.piecesIn(key),
                    store.versionOf(key)}));
        }
        JsonObject json = new JsonObject();
        json.addProperty("shapes", shapes.version());
        json.add("files", files);
        return json.toString();
    }

    public @NotNull MapWorker worker() {
        return this.worker;
    }

    public @NotNull LiveFeed feed() {
        return this.feed;
    }

    public @NotNull FaceStore faces() {
        return this.faces;
    }

    public int port() {
        return this.server.port();
    }

    @Override
    public void close() {
        this.server.close();
        this.faces.close();
        this.thread.interrupt();
        try {
            this.thread.join(STOP_WITHIN);
            if (this.thread.isAlive()) {
                this.logger.severe("The map did not stop drawing in time.");
            }
            this.assets.close();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (IOException ex) {
            this.logger.warning("Could not close a resource pack: " + ex.getMessage());
        }
    }
}
