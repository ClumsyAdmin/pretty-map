package com.minecraftcitiesnetwork.livemap;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.minecraftcitiesnetwork.livemap.build.MapArea;
import com.minecraftcitiesnetwork.livemap.build.MapWorker;
import com.minecraftcitiesnetwork.livemap.build.MapWorld;
import com.minecraftcitiesnetwork.livemap.build.ShapeFiles;
import com.minecraftcitiesnetwork.livemap.settings.LiveMapSettings;
import com.minecraftcitiesnetwork.livemap.shape.Assets;
import com.minecraftcitiesnetwork.livemap.shape.BlockShapes;
import com.minecraftcitiesnetwork.livemap.skin.FaceStore;
import com.minecraftcitiesnetwork.livemap.store.MapFolders;
import com.minecraftcitiesnetwork.livemap.store.PieceStore;
import com.minecraftcitiesnetwork.livemap.web.LiveFeed;
import com.minecraftcitiesnetwork.livemap.web.MapServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The map while it runs: the thread that draws it, and the server that shows it. Needs no Minecraft server. */
public final class LiveMap implements AutoCloseable {

    private static final long STOP_WITHIN = 20_000;
    private static final Duration SKIN_WITHIN = Duration.ofSeconds(10);

    /**
     * @param path   where its map lies in the folder
     * @param feed   where its news go
     */
    private record Shown(@NotNull MapWorld world, @NotNull String path, @NotNull LiveFeed feed) {
    }

    private final AtomicReference<LiveMapSettings> settings;
    private final Path folder;
    private final MapFolders folders;
    private final Assets assets;
    private final ShapeFiles shapes;
    private final MapWorker worker;
    private final Thread thread;
    private final MapServer server;
    private final FaceStore faces;
    private final boolean hasPlayers;
    /** By their place in the settings, whenever they were added. */
    private final Map<Integer, Shown> worlds = new ConcurrentSkipListMap<>();
    private final Logger logger;

    /**
     * What the map needs from the server around it.
     *
     * @param packs    where textures come from, the winning pack first
     * @param defaults the properties of a block when nothing else is said
     */
    public record Surroundings(@NotNull List<Path> packs, @NotNull Function<String, Map<String, String>> defaults,
                               @NotNull BooleanSupplier isServerBusy) {
    }

    /** Starts without any world. {@link #add} brings them in. */
    public LiveMap(@NotNull AtomicReference<LiveMapSettings> settings, @NotNull Path folder,
                   @NotNull Surroundings around, @NotNull MapServer.Extras extras, @NotNull Logger logger) throws IOException {
        this.settings = settings;
        this.folder = folder;
        this.logger = logger;
        Files.createDirectories(folder);
        this.folders = new MapFolders(folder);
        this.assets = new Assets(around.packs(), logger);
        this.shapes = new ShapeFiles(folder);
        this.worker = new MapWorker(
                new BlockShapes(this.assets, around.defaults(), ShapeFiles.known(folder)), this.shapes,
                around.isServerBusy(), () -> settings.get().corePercent(), this::tell, logger);
        this.faces = new FaceStore(folder.resolveSibling("faces"), FaceStore.MOJANG, SKIN_WITHIN, logger);
        LiveMapSettings now = settings.get();
        this.hasPlayers = now.showPlayers();
        this.server = new MapServer(new InetSocketAddress(now.address(), now.port()), folder, this::about,
                this::feedFor, this.faces, extras, logger);
        this.thread = Thread.ofPlatform().name("LiveMap").priority(Thread.MIN_PRIORITY).daemon()
                .unstarted(this.worker);
        this.thread.start();
    }

    /**
     * Puts a world on the map.
     *
     * @param place its place in the settings, from 0
     * @return where its news go
     */
    public @NotNull LiveFeed add(@NotNull MapWorld world, int place) throws IOException {
        String path = this.folders.of(world.id(), place == 0);
        Shown shown = new Shown(world, path, new LiveFeed());
        this.worlds.put(place, shown);
        this.worker.add(world, this.folder.resolve(path));
        return shown.feed;
    }

    /** Null when there is no such world. No name stands for the first one. */
    private @Nullable LiveFeed feedFor(@NotNull String worldId) {
        return this.worlds.values().stream().filter(shown -> worldId.isEmpty() || shown.world.id().equals(worldId))
                .map(Shown::feed).findFirst().orElse(null);
    }

    private void tell(@NotNull MapWorker.Change change) {
        LiveFeed feed = feedFor(change.world());
        if (feed != null) {
            feed.sendChange(json(change));
        }
    }

    /** What the page has to know before anything else. */
    private @NotNull String about() {
        JsonObject json = new JsonObject();
        json.addProperty("title", this.settings.get().title());
        json.addProperty("players", this.hasPlayers);
        json.addProperty("shapes", this.shapes.version());
        JsonArray list = new JsonArray();
        this.worlds.values().forEach(shown -> list.add(about(shown)));
        json.add("worlds", list);
        return json.toString();
    }

    private static @NotNull JsonObject about(@NotNull Shown shown) {
        MapWorld world = shown.world;
        MapArea area = world.area();
        JsonObject json = new JsonObject();
        json.addProperty("id", world.id());
        json.addProperty("name", world.title());
        json.addProperty("kind", world.kind().name().toLowerCase(Locale.ROOT));
        json.addProperty("folder", shown.path);
        json.add("middle", new Gson().toJsonTree(new int[] {area.middleX(), area.middleZ()}));
        json.addProperty("radius", area.radius());
        json.addProperty("sea", area.seaLevel());
        json.addProperty("west", area.west());
        json.addProperty("north", area.north());
        json.addProperty("size", area.size());
        return json;
    }

    private @NotNull String json(@NotNull MapWorker.Change change) {
        JsonArray files = new JsonArray();
        for (PieceStore.State file : change.files()) {
            files.add(new Gson().toJsonTree(new int[] {file.key().level(), file.key().x(), file.key().z(),
                    file.pieces(), file.version()}));
        }
        JsonObject json = new JsonObject();
        json.addProperty("shapes", this.shapes.version());
        json.add("files", files);
        return json.toString();
    }

    public @NotNull MapWorker worker() {
        return this.worker;
    }

    /** How many pages are open. */
    public int pages() {
        return this.worlds.values().stream().mapToInt(shown -> shown.feed.pages()).sum();
    }

    public @NotNull FaceStore faces() {
        return this.faces;
    }

    public int port() {
        return this.server.port();
    }

    @Override
    public void close() {
        this.worlds.values().forEach(shown -> shown.feed.closeAll());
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
