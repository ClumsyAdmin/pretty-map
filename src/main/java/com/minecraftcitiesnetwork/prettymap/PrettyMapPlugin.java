package com.minecraftcitiesnetwork.prettymap;

import com.minecraftcitiesnetwork.prettymap.build.LiveChunks;
import com.minecraftcitiesnetwork.prettymap.build.Land;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.build.Props;
import com.minecraftcitiesnetwork.prettymap.command.PrettyMapCommand;
import com.minecraftcitiesnetwork.prettymap.marker.bukkit.MarkerService;
import com.minecraftcitiesnetwork.prettymap.memory.BlockDefaults;
import com.minecraftcitiesnetwork.prettymap.memory.ServerBiomes;
import com.minecraftcitiesnetwork.prettymap.memory.WorldWatch;
import com.minecraftcitiesnetwork.prettymap.settings.PrettyMapSettings;
import com.minecraftcitiesnetwork.prettymap.settings.SettingsLoader;
import com.minecraftcitiesnetwork.prettymap.settings.WorldSettings;
import com.minecraftcitiesnetwork.prettymap.shape.ClientJar;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import com.minecraftcitiesnetwork.prettymap.web.PagePart;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.apache.logging.log4j.core.config.Configurator;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.eclipse.jetty.util.Jetty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class PrettyMapPlugin extends JavaPlugin implements Listener {

    /** All its packages begin like this one, wherever the jar has put them. */
    private static final String JETTY = Jetty.class.getPackageName().replaceFirst("\\.util$", "");
    private static final long SECOND = 20;
    /** Above this many milliseconds per tick the server has better things to do; 50 is all it has. */
    private static final double BUSY = 45;
    /** So many markers that were left out are named in the chat. */
    private static final int MOST_PROBLEMS = 5;

    private final AtomicReference<PrettyMapSettings> settings = new AtomicReference<>();
    private volatile PrettyMap map;
    private volatile boolean isBusy;
    private volatile boolean isStopped;
    /** Main thread only. */
    private boolean hasBegun;
    private SettingsLoader loader;
    private BlockDefaults defaults;
    private MarkerService markers;
    /** Null while there is no map for them to show anything on. */
    private Modules modules;
    /** The worlds of the settings that are not on the map, by their place in the list. Main thread only. */
    private final Map<Integer, WorldSettings> missing = new TreeMap<>();
    private final Set<String> shown = new HashSet<>();
    /** What modules want drawn, by the ids of worlds. Main thread only. */
    private final Map<String, Land> lands = new HashMap<>();
    private final Map<String, Props> props = new HashMap<>();
    /** What modules added to the page, by its name, and who of them hears of each world. Main thread only. */
    private final Map<String, PagePart> parts = new TreeMap<>();
    private final Map<String, BiConsumer<World, LiveFeed>> partWorlds = new TreeMap<>();
    /** The worlds that are on the map. Main thread only. */
    private final Map<World, LiveFeed> feeds = new LinkedHashMap<>();
    /** Resource packs of modules, by the names of those. Main thread only. */
    private final Map<String, Path> packs = new TreeMap<>();

    @Override
    public void onEnable() {
        this.loader = new SettingsLoader(getDataFolder().toPath(), getLogger());
        try {
            World first = getServer().getWorlds().getFirst();
            int[] area = Worlds.firstArea(first);
            this.loader.writeFirst(first.getName(), area[0], area[1], area[2]);
            this.settings.set(this.loader.load());
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not read settings.yml; disabling.", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        // Jetty tells about every address it opens, and so does the map
        Configurator.setLevel(JETTY, org.apache.logging.log4j.Level.WARN);
        this.markers = new MarkerService(this, (world, x, z) -> {
            PrettyMap running = this.map;
            return running == null ? null : running.heightsAt(world, x, z);
        });
        this.markers.start();
        PrettyMapCommand command = new PrettyMapCommand(() -> this.map, () -> this.settings.get().link(), this::reload);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS,
                event -> register(event.registrar(), command.root()));
        if (this.settings.get().acceptMojangDownload()) {
            begin();
        } else {
            getLogger().warning("The map needs Minecraft's textures. If your server may download them from Mojang, set"
                    + " accept-mojang-download to true in plugins/PrettyMap/settings.yml, and use /prettymap reload.");
        }
    }

    /** Starts the map, once the owner has agreed to the download. Main thread only. */
    private void begin() {
        this.hasBegun = true;
        PrettyMapSettings now = this.settings.get();
        for (int i = 0; i < now.worlds().size(); i++) {
            this.missing.put(i, now.worlds().get(i));
        }
        getServer().getScheduler().runTaskTimer(this,
                () -> this.isBusy = getServer().getAverageTickTime() > BUSY, SECOND, SECOND);
        getServer().getPluginManager().registerEvents(this, this);
        this.defaults = BlockDefaults.ofServer();
        String minecraft = getServer().getMinecraftVersion();
        // Before the map, so that it knows from the beginning what modules want
        this.modules = new Modules(this);
        this.modules.load();
        // Downloading takes seconds, which the server must not wait for
        getServer().getScheduler().runTaskAsynchronously(this, () -> start(minecraft));
    }

    private void register(@NotNull Commands registrar, @NotNull LiteralArgumentBuilder<CommandSourceStack> root) {
        if (this.modules != null) {
            this.modules.addCommands(registrar, root);
        }
        registrar.register(root.build(), "Looks after the web map", this.settings.get().aliases());
    }

    /**
     * Adds scripts, styles and pictures of a module to the page. Main thread only.
     *
     * @param onWorld gets each world that is on the map or comes later, and where to tell pages of it something
     */
    public void addPart(@NotNull PagePart part, @NotNull BiConsumer<World, LiveFeed> onWorld) throws IOException {
        if (this.parts.putIfAbsent(part.name(), part) != null) {
            throw new IllegalStateException("The page has a part named " + part.name() + " already");
        }
        this.partWorlds.put(part.name(), onWorld);
        this.feeds.forEach(onWorld);
        showParts();
    }

    /** Main thread only. */
    public void removePart(@NotNull String name) {
        // Modules take back what they did when the server stops. Pages shall keep it until the server is back
        if (this.isStopped || this.parts.remove(name) == null) {
            return;
        }
        this.partWorlds.remove(name);
        this.feeds.values().forEach(feed -> feed.forget(name));
        try {
            showParts();
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "The page still has the part " + name + ".", ex);
        }
    }

    private void showParts() throws IOException {
        PrettyMap running = this.map;
        if (running != null) {
            running.showParts(this.parts.values());
        }
    }

    /**
     * Draws only a part of a world from now on, for a module that knows where it should end. What lies beyond goes from
     * the map, and comes back with null. Main thread only.
     */
    public void showLand(@NotNull World world, @Nullable Land land) {
        if (this.isStopped) {
            // Modules take back what they did when the server stops, but the map has to stay as it is
            return;
        }
        String id = Worlds.idOf(world);
        if (land == null ? this.lands.remove(id) == null : land.equals(this.lands.put(id, land))) {
            return;
        }
        PrettyMap running = this.map;
        if (running != null) {
            running.worker().showOnly(id, land);
        }
    }

    /**
     * Shows what stands in a world without being a block, for a module that knows of it. Nothing of that world is drawn
     * until {@link Props#isReady}. Main thread only.
     *
     * @param props null for nothing
     */
    public void showProps(@NotNull World world, @Nullable Props props) {
        if (this.isStopped) {
            return;
        }
        String id = Worlds.idOf(world);
        if (props == null) {
            this.props.remove(id);
        } else {
            this.props.put(id, props);
        }
        PrettyMap running = this.map;
        if (running != null) {
            running.worker().showProps(id, props);
        }
    }

    /**
     * The PNG file of a texture as players see it, for a module that shows it on the page. Null when there is none, or not yet,
     * as after a start. From any thread.
     *
     * @param id such as {@code entity/equipment/wings/elytra}
     */
    public byte @Nullable [] texture(@NotNull String id) throws IOException {
        PrettyMap running = this.map;
        return running == null ? null : running.texture(id);
    }

    /**
     * Lays the resource pack of a module before those of the settings. When its content is another one, it has to be
     * named again. The file must not change after that, so that calls for a new file. Main thread only.
     *
     * @param pack null for none
     */
    public void usePack(@NotNull String module, @Nullable Path pack) {
        if (this.isStopped) {
            return;
        }
        if (pack == null) {
            this.packs.remove(module);
        } else {
            this.packs.put(module, pack);
        }
        PrettyMap running = this.map;
        if (running != null) {
            running.usePacks(List.copyOf(this.packs.values()));
        }
    }

    private void start(@NotNull String minecraft) {
        try {
            Path folder = getDataFolder().toPath();
            List<Path> packs = new ArrayList<>();
            for (String pack : this.settings.get().resourcePacks()) {
                if (Files.exists(Path.of(pack))) {
                    packs.add(Path.of(pack));
                } else {
                    getLogger().warning("There is no resource pack at " + pack + ". Drawing without it.");
                }
            }
            packs.add(ClientJar.get(folder.resolve("cache"), minecraft));
            PrettyMap started = new PrettyMap(this.settings, folder.resolve("map"),
                    new PrettyMap.Surroundings(packs, this.defaults, ServerBiomes.read(getLogger()), () -> this.isBusy),
                    this.markers, getLogger());
            synchronized (this) {
                if (this.isStopped) {
                    started.close();
                    return;
                }
                this.map = started;
            }
            if (started.port() >= 0) {
                getLogger().info(this.settings.get().webAddress().toOpen());
            }
            // The server runs this after all plugins have started, so the worlds they make are there by then
            getServer().getScheduler().runTask(this, () -> {
                this.lands.forEach(started.worker()::showOnly);
                this.props.forEach(started.worker()::showProps);
                started.start(List.copyOf(this.packs.values()));
                try {
                    showParts();
                } catch (IOException ex) {
                    getLogger().log(Level.SEVERE, "The page lacks what modules add to it.", ex);
                }
                addWorlds();
                this.markers.readFiles(problems -> { });
                this.missing.forEach((place, wanted) -> getLogger().severe("There is no world named " + wanted.world()
                        + " yet. If that stays so, change it in settings.yml."));
            });
        } catch (IOException | RuntimeException ex) {
            getLogger().log(Level.SEVERE, "The map could not start.", ex);
        }
    }

    /** Some plugins make their worlds late. */
    @EventHandler
    public void onWorldLoad(@NotNull WorldLoadEvent event) {
        addWorlds();
        this.markers.readFiles(problems -> { });
    }

    /** Puts the worlds of the settings on the map that are there now and are not on it yet. */
    private void addWorlds() {
        PrettyMap running = this.map;
        if (running == null) {
            return;
        }
        for (Integer place : List.copyOf(this.missing.keySet())) {
            WorldSettings wanted = this.missing.get(place);
            World world = Worlds.find(getServer(), wanted.world());
            if (world == null) {
                continue;
            }
            this.missing.remove(place);
            MapWorld shown = Worlds.describe(world, wanted);
            if (!this.shown.add(shown.id())) {
                getLogger().warning(wanted.world() + " stands in settings.yml more than once. Only the first counts.");
                continue;
            }
            LiveChunks live = WorldWatch.start(this, world, shown, this.defaults);
            getServer().getScheduler().runTaskAsynchronously(this, () -> add(running, world, shown, place, live));
        }
    }

    private void add(@NotNull PrettyMap running, @NotNull World world, @NotNull MapWorld shown, int place,
                     @NotNull LiveChunks live) {
        try {
            LiveFeed feed = running.add(shown, place, live);
            this.markers.open(shown.id(), feed);
            if (isEnabled()) {
                getServer().getScheduler().runTask(this, () -> {
                    this.feeds.put(world, feed);
                    this.partWorlds.values().forEach(part -> part.accept(world, feed));
                });
            }
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not put " + shown.id() + " on the map.", ex);
        }
    }

    /** @param answer hears of the settings and the address first, and of the markers when they are read */
    private void reload(@NotNull Consumer<String> answer) {
        // Reading files and opening a port may take long, which the server must not wait for
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            List<String> said = new ArrayList<>();
            boolean isRead = readSettings(said);
            boolean isAgreed = this.settings.get().acceptMojangDownload();
            if (!isEnabled()) {
                return;
            }
            getServer().getScheduler().runTask(this, () -> {
                said.forEach(answer);
                if (!this.hasBegun) {
                    answer.accept(isAgreed ? "The map starts now. The server's log says where it can be opened."
                            : "The map is not running, as accept-mojang-download is not true in settings.yml.");
                    if (isAgreed) {
                        begin();
                    }
                    return;
                }
                if (isRead) {
                    this.markers.readFiles(problems -> answer.accept(aboutMarkers(problems)));
                    if (this.modules != null) {
                        this.modules.reload(answer);
                    }
                }
            });
        });
    }

    /** One at a time, or an older address could win. */
    private synchronized boolean readSettings(@NotNull List<String> said) {
        try {
            this.settings.set(this.loader.load());
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Could not read settings.yml; keeping the old settings.", ex);
            said.add("Could not read settings.yml, so the old settings and markers stay. The server's log says why.");
            return false;
        }
        PrettyMap running = this.map;
        if (running == null) {
            said.add("Read the settings again.");
            return true;
        }
        said.add("Read the settings again. Worlds, packs and aliases change with the next restart.");
        try {
            if (running.moveToSettings()) {
                said.add(this.settings.get().webAddress().toOpen());
            }
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Could not open the map at its new address.", ex);
            said.add("Could not open the map at " + this.settings.get().webAddress() + ": " + ex.getMessage() + ". "
                    + (running.port() < 0 ? "Nobody can open it now." : "It stays on port " + running.port() + "."));
        }
        return true;
    }

    private static @NotNull String aboutMarkers(@Nullable List<String> problems) {
        if (problems == null) {
            return "Could not read markers.yml or the icons, so the old ones stay. The server's log says why.";
        }
        if (problems.isEmpty()) {
            return "Read the markers and icons again.";
        }
        return "Read the markers and icons again, but left out " + problems.size() + ":\n"
                + String.join("\n", problems.subList(0, Math.min(problems.size(), MOST_PROBLEMS)))
                + (problems.size() > MOST_PROBLEMS ? "\nThe server's log names the others." : "");
    }

    @Override
    public void onDisable() {
        PrettyMap running;
        synchronized (this) {
            this.isStopped = true;
        }
        if (this.modules != null) {
            this.modules.stop();
        }
        synchronized (this) {
            running = this.map;
            this.map = null;
        }
        if (this.markers != null) {
            this.markers.close();
        }
        if (running != null) {
            running.close();
        }
    }
}
