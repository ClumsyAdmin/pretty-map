package com.minecraftcitiesnetwork.prettymap.nexo;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;

/**
 * Draws with Nexo's resource pack, and shows its furniture. Names nothing of that plugin itself, as it is loaded also when
 * that is not there; {@link FurnitureMap} and {@link FurnitureLooks} do.
 */
public final class NexoModule extends SimplePluginModule<PrettyMapPlugin> {

    private FurnitureMap shown;

    public NexoModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("Nexo")) {
            plugin.getLogger().warning("Nexo is not running, so the module nexo has nothing to show.");
            return;
        }
        try {
            this.shown = FurnitureMap.start(plugin, dataFolder);
        } catch (LinkageError error) {
            throw new IllegalStateException("This version of Nexo does not fit the module", error);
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
