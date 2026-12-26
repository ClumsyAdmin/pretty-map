package com.minecraftcitiesnetwork.prettymap.directions;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import java.nio.file.Path;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the stops and train lines of Directions. Names nothing of WorldGuard itself, as it is loaded also when that is
 * not there; {@link DirectionsMap} does.
 */
public final class DirectionsModule extends SimplePluginModule<PrettyMapPlugin> {

    private DirectionsMap shown;

    public DirectionsModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        for (String needed : List.of("WorldGuard", "Directions")) {
            if (!plugin.getServer().getPluginManager().isPluginEnabled(needed)) {
                plugin.getLogger().warning(needed + " is not running, so the module directions has nothing to show.");
                return;
            }
        }
        try {
            this.shown = DirectionsMap.start(plugin);
        } catch (LinkageError error) {
            throw new IllegalStateException("This version of WorldGuard does not fit the module", error);
        }
    }

    @Override
    public void shutdown(@NotNull PrettyMapPlugin plugin) {
        if (this.shown != null) {
            this.shown.close();
            this.shown = null;
        }
        super.shutdown(plugin);
    }
}
