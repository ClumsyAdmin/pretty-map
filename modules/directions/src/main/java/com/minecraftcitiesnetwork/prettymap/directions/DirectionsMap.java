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
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Shows the stops and train lines of Directions on PrettyMap. */
public final class DirectionsMap extends JavaPlugin {

    /** Directions does not tell when its files are read again, so they are looked at once a minute. */
    private static final long TICKS_BETWEEN = 1200;

    private Stops stops;
    private Path folder;
    private String lastProblem = "";

    @Override
    public void onEnable() {
        PrettyMapApi map = getServer().getServicesManager().load(PrettyMapApi.class);
        if (map == null) {
            getLogger().severe("PrettyMap is not running, so there is nothing to show.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        this.folder = getDataFolder().toPath().resolveSibling("Directions");
        this.stops = new Stops((id, name) -> map.layer(this, id, name), kind -> icon(map, kind));
        getServer().getScheduler().runTaskTimerAsynchronously(this, this::show, 0, TICKS_BETWEEN);
    }

    private void show() {
        try {
            this.stops.show(Network.read(this.folder), this::place, getServer().getWorlds());
            this.lastProblem = "";
        } catch (IOException | InvalidConfigurationException ex) {
            // Said once, not every minute
            if (!this.lastProblem.equals(ex.toString())) {
                this.lastProblem = ex.toString();
                getLogger().log(Level.WARNING, "Could not read the lines of Directions. The map keeps those it has.", ex);
            }
        }
    }

    /** Where the region of a stop is. Null when there is none of that name. */
    private @Nullable Place place(@NotNull String regionId) {
        for (World world : getServer().getWorlds()) {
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
    private @NotNull String icon(@NotNull PrettyMapApi map, @NotNull String kind) {
        if (!List.of("bus", "train").contains(kind)) {
            return "dot";
        }
        try (InputStream picture = Objects.requireNonNull(getResource(kind + ".png"))) {
            return map.addIcon(this, kind, picture.readAllBytes());
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Could not read the picture " + kind + ".png", ex);
            return "dot";
        }
    }

    record Place(@NotNull World world, double x, double y, double z) {
    }
}
