package com.minecraftcitiesnetwork.prettymap.chunkyborder;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.SettingsFile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the borders of ChunkyBorder, and lets the map end there. Names nothing of that plugin itself, as it is loaded also when that is not there;
 * {@link BorderMap} does.
 */
public final class ChunkyBorderModule extends SimplePluginModule<PrettyMapPlugin> {

    private BorderMap shown;

    public ChunkyBorderModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        boolean isBeyondShown = isBeyondShown(plugin, dataFolder);
        for (String needed : List.of("Chunky", "ChunkyBorder")) {
            if (!plugin.getServer().getPluginManager().isPluginEnabled(needed)) {
                plugin.getLogger().warning(needed + " is not running, so the module chunkyborder has nothing to show.");
                return;
            }
        }
        try {
            this.shown = BorderMap.start(plugin, isBeyondShown);
        } catch (LinkageError error) {
            throw new IllegalStateException("This version of ChunkyBorder does not fit the module", error);
        }
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull PrettyMapPlugin plugin) {
        Path folder = dataFolder();
        BukkitScheduler scheduler = plugin.getServer().getScheduler();
        return CompletableFuture.supplyAsync(() -> isBeyondShown(plugin, folder),
                        work -> scheduler.runTaskAsynchronously(plugin, work))
                .thenAcceptAsync(isShown -> {
                    if (this.shown != null) {
                        this.shown.showBeyond(isShown);
                    }
                }, scheduler.getMainThreadExecutor(plugin));
    }

    private static boolean isBeyondShown(@NotNull PrettyMapPlugin plugin, @NotNull Path folder) {
        try {
            return new SettingsFile(folder, "config.yml",
                    () -> ChunkyBorderModule.class.getResourceAsStream("/config.yml"), plugin.getLogger())
                    .read().node("show-beyond").getBoolean(false);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the module's config.yml", ex);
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
