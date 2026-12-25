package com.minecraftcitiesnetwork.livemap;

import com.minecraftcitiesnetwork.livemap.command.LiveMapCommand;
import com.minecraftcitiesnetwork.livemap.player.HiddenPlayers;
import com.minecraftcitiesnetwork.livemap.player.PlayerFaces;
import com.minecraftcitiesnetwork.livemap.player.PlayerWatch;
import com.minecraftcitiesnetwork.livemap.settings.LiveMapSettings;
import com.minecraftcitiesnetwork.livemap.settings.SettingsLoader;
import com.minecraftcitiesnetwork.livemap.shape.ClientJar;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

public final class LiveMapPlugin extends JavaPlugin {

    private static final long SECOND = 20;
    /** Above this many milliseconds per tick the server has better things to do; 50 is all it has. */
    private static final double BUSY = 45;

    private final AtomicReference<LiveMapSettings> settings = new AtomicReference<>();
    private volatile LiveMap map;
    private volatile boolean isBusy;
    private volatile boolean isStopped;
    private SettingsLoader loader;

    @Override
    public void onEnable() {
        this.loader = new SettingsLoader(getDataFolder().toPath(), getLogger());
        try {
            this.settings.set(this.loader.load());
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not read settings.yml; disabling.", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        LiveMapCommand command = new LiveMapCommand(() -> this.map, this::reload, new HiddenPlayers(this));
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS,
                event -> event.registrar().register(command.node(), "Looks after the web map"));
        LiveMapSettings now = this.settings.get();
        if (!now.acceptMojangDownload()) {
            getLogger().warning("The map needs Minecraft's textures. Set accept-mojang-download to true in"
                    + " plugins/LiveMap/settings.yml if your server may download them from Mojang, and restart.");
            return;
        }
        World world = getServer().getWorld(now.world());
        if (world == null) {
            getLogger().severe("There is no world named " + now.world() + ". Set world in settings.yml.");
            return;
        }
        getServer().getScheduler().runTaskTimer(this,
                () -> this.isBusy = getServer().getAverageTickTime() > BUSY, SECOND, SECOND);
        Path regions = regions(world);
        int seaLevel = world.getSeaLevel();
        String minecraft = getServer().getMinecraftVersion();
        // Downloading and reading thousands of models takes seconds, which the server must not wait for
        getServer().getScheduler().runTaskAsynchronously(this, () -> start(world, regions, seaLevel, minecraft));
    }

    private void start(@NotNull World world, @NotNull Path regions, int seaLevel, @NotNull String minecraft) {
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
            LiveMap started = new LiveMap(this.settings, folder.resolve("map"), new LiveMap.Surroundings(regions,
                    seaLevel, packs, LiveMapPlugin::defaults, () -> this.isBusy),
                    getLogger());
            synchronized (this) {
                if (this.isStopped) {
                    started.close();
                    return;
                }
                this.map = started;
            }
            getLogger().info("The map is open on port " + started.port() + ".");
            if (this.settings.get().showPlayers()) {
                PlayerFaces faces = this.settings.get().playerFaces() ? new PlayerFaces(started.faces()) : null;
                getServer().getScheduler().runTaskTimer(this,
                        new PlayerWatch(world, started.feed(), new HiddenPlayers(this), faces), SECOND, SECOND);
            }
        } catch (IOException | RuntimeException ex) {
            getLogger().log(Level.SEVERE, "The map could not start.", ex);
        }
    }

    /** Minecraft has kept its worlds in several ways. */
    private static @NotNull Path regions(@NotNull World world) {
        Path folder = world.getWorldFolder().toPath();
        String dimension = "dimensions/" + world.getKey().getNamespace() + "/" + world.getKey().getKey() + "/region";
        for (String place : new String[] {dimension, "region", "DIM-1/region", "DIM1/region"}) {
            if (Files.isDirectory(folder.resolve(place))) {
                return folder.resolve(place);
            }
        }
        return folder.resolve("region");
    }

    private static @NotNull Map<String, String> defaults(@NotNull String block) {
        Map<String, String> out = new HashMap<>();
        try {
            String all = Bukkit.createBlockData(block).getAsString(false);
            int from = all.indexOf('[');
            if (from >= 0) {
                for (String pair : all.substring(from + 1, all.length() - 1).split(",")) {
                    out.put(pair.substring(0, pair.indexOf('=')), pair.substring(pair.indexOf('=') + 1));
                }
            }
        } catch (IllegalArgumentException ex) {
            // A block this version of Minecraft does not know: it is drawn from the pack, or not at all
            return Map.of();
        }
        return out;
    }

    private @NotNull String reload() {
        try {
            this.settings.set(this.loader.load());
            return "Read the settings again. World, place, port and packs change with the next restart.";
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Could not read settings.yml; keeping the old settings.", ex);
            return "Could not read settings.yml, so the old settings stay. The server's log says why.";
        }
    }

    @Override
    public void onDisable() {
        LiveMap running;
        synchronized (this) {
            this.isStopped = true;
            running = this.map;
            this.map = null;
        }
        if (running != null) {
            running.close();
        }
    }
}
