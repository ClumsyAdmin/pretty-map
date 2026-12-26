package com.minecraftcitiesnetwork.prettymap.chunkyborder;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import java.nio.file.Path;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the borders of ChunkyBorder. Names nothing of that plugin itself, as it is loaded also when that is not there;
 * {@link BorderMap} does.
 */
public final class ChunkyBorderModule extends SimplePluginModule<PrettyMapPlugin> {

    private BorderMap shown;

    public ChunkyBorderModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        for (String needed : List.of("Chunky", "ChunkyBorder")) {
            if (!plugin.getServer().getPluginManager().isPluginEnabled(needed)) {
                plugin.getLogger().warning(needed + " is not running, so the module chunkyborder has nothing to show.");
                return;
            }
        }
        try {
            this.shown = BorderMap.start(plugin);
        } catch (LinkageError error) {
            throw new IllegalStateException("This version of ChunkyBorder does not fit the module", error);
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
