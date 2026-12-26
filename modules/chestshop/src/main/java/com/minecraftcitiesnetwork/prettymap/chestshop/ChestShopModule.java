package com.minecraftcitiesnetwork.prettymap.chestshop;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import java.nio.file.Path;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the shops of ChestShop, the one of hibernia-economy, which keeps them with Treasury. Names nothing of Treasury
 * itself, as it is loaded also when that is not there; {@link ShopMap} does.
 */
public final class ChestShopModule extends SimplePluginModule<PrettyMapPlugin> {

    private ShopMap shown;

    public ChestShopModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        for (String needed : List.of("Treasury", "ChestShop")) {
            if (!plugin.getServer().getPluginManager().isPluginEnabled(needed)) {
                plugin.getLogger().warning(needed + " is not running, so the module chestshop has nothing to show.");
                return;
            }
        }
        try {
            this.shown = ShopMap.start(plugin);
        } catch (LinkageError error) {
            throw new IllegalStateException("This version of Treasury does not fit the module", error);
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
