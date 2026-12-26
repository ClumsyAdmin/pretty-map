package com.minecraftcitiesnetwork.prettymap.directions;

import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import org.bukkit.World;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The stops and train lines of Directions on the map, from {@link #start} until {@link #close}. */
final class DirectionsMap implements AutoCloseable {

    /** Directions does not tell when its files are read again, so they are looked at once a minute. */
    private static final long TICKS_BETWEEN = 1200;

    private final Plugin plugin;
    private final PrettyMapApi map;
    private final Stops stops;
    private final Path folder;
    private final BukkitTask rounds;
    private String lastProblem = "";
    /** Guarded by this. */
    private boolean isClosed;

    private DirectionsMap(@NotNull Plugin plugin, @NotNull PrettyMapApi map) {
        this.plugin = plugin;
        this.map = map;
        this.folder = plugin.getDataFolder().toPath().resolveSibling("Directions");
        this.stops = new Stops((id, name) -> map.layer(plugin, "directions." + id, name), this::icon);
        this.rounds = plugin.getServer().getScheduler().runTaskTimer(plugin, this::lookAgain, 0, TICKS_BETWEEN);
    }

    static @NotNull DirectionsMap start(@NotNull Plugin plugin) {
        return new DirectionsMap(plugin,
                Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class)));
    }

    /** Bukkit lists the worlds only on the main thread. Reading files and looking up regions is not for that thread. */
    private void lookAgain() {
        List<World> worlds = List.copyOf(this.plugin.getServer().getWorlds());
        this.plugin.getServer().getScheduler().runTaskAsynchronously(this.plugin, () -> show(worlds));
    }

    private synchronized void show(@NotNull List<World> worlds) {
        if (this.isClosed) {
            return;
        }
        try {
            this.stops.show(Network.read(this.folder), regionId -> place(worlds, regionId), worlds);
            this.lastProblem = "";
        } catch (IOException | InvalidConfigurationException ex) {
            // Said once, not every minute
            if (!this.lastProblem.equals(ex.toString())) {
                this.lastProblem = ex.toString();
                this.plugin.getLogger().log(Level.WARNING, "Could not read the lines of Directions. The map keeps those it has.", ex);
            }
        }
    }

    /** Where the region of a stop is. Null when there is none of that name. */
    private static @Nullable Place place(@NotNull List<World> worlds, @NotNull String regionId) {
        for (World world : worlds) {
            RegionManager regions = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
            ProtectedRegion region = regions == null ? null : regions.getRegion(regionId);
            if (region != null) {
                var low = region.getMinimumPoint();
                var high = region.getMaximumPoint();
                return new Place(world, (low.x() + high.x() + 1) / 2.0, low.y() + 2.0, (low.z() + high.z() + 1) / 2.0);
            }
        }
        return null;
    }

    /** The picture for a kind of transport, or a dot where there is none. */
    private @NotNull String icon(@NotNull String kind) {
        if (!List.of("bus", "train").contains(kind)) {
            return "dot";
        }
        try (InputStream picture = Objects.requireNonNull(
                DirectionsMap.class.getResourceAsStream("/" + kind + ".png"))) {
            return this.map.addIcon(this.plugin, "directions-" + kind, picture.readAllBytes());
        } catch (IOException ex) {
            this.plugin.getLogger().log(Level.WARNING, "Could not read the picture " + kind + ".png", ex);
            return "dot";
        }
    }

    @Override
    public synchronized void close() {
        this.isClosed = true;
        this.rounds.cancel();
        this.stops.close();
    }

    record Place(@NotNull World world, double x, double y, double z) {
    }
}
