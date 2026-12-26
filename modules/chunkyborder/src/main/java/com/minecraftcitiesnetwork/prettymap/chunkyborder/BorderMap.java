package com.minecraftcitiesnetwork.prettymap.chunkyborder;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.popcraft.chunkyborder.BorderData;
import org.popcraft.chunkyborder.ChunkyBorder;
import org.popcraft.chunkyborder.api.event.border.BorderChangeEvent;
import org.popcraft.chunkyborder.platform.Config;

/**
 * The border of each world on the map, from {@link #start} until {@link #close}. Its name, colour and width are those
 * that ChunkyBorder's own settings have for maps. Main thread only.
 */
final class BorderMap implements Listener, AutoCloseable {

    private static final String ID = "border";

    private final Plugin plugin;
    private final ChunkyBorder borders;
    private final MarkerLayer layer;
    private final BorderStyle style;
    /** ChunkyBorder tells of one border while it still works on others, so this waits for the next tick. */
    private final Consumer<BorderChangeEvent> changes = change -> lookSoon();

    private BorderMap(@NotNull Plugin plugin, @NotNull PrettyMapApi map, @NotNull ChunkyBorder borders) {
        this.plugin = plugin;
        this.borders = borders;
        Config config = borders.getConfig();
        this.style = BorderStyle.of(config.label(), config.color(), config.weight());
        this.layer = map.layer(plugin, "chunkyborder.border", this.style.label());
        this.layer.setShownAtFirst(!config.hideByDefault());
        borders.getApi().onBorderChange(this.changes);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        look();
    }

    static @NotNull BorderMap start(@NotNull Plugin plugin) {
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        ChunkyBorder borders = plugin.getServer().getServicesManager().load(ChunkyBorder.class);
        if (borders == null) {
            throw new IllegalStateException("ChunkyBorder runs, but does not let others ask for its borders");
        }
        return new BorderMap(plugin, map, borders);
    }

    @EventHandler
    public void onWorldLoad(@NotNull WorldLoadEvent event) {
        lookSoon();
    }

    private void lookSoon() {
        if (this.plugin.isEnabled()) {
            this.plugin.getServer().getScheduler().runTask(this.plugin, this::look);
        }
    }

    /** Looks at all worlds, as there are few, and borders that stayed the same cost nothing. */
    private void look() {
        for (World world : this.plugin.getServer().getWorlds()) {
            // On Paper it knows worlds by their key, elsewhere by their name
            Map<String, Marker> shown = this.borders.getBorder(world.key().asString())
                    .or(() -> this.borders.getBorder(world.getName()))
                    .map(BorderData::getBorder).flatMap(this.style::marker)
                    .map(marker -> Map.of(ID, marker)).orElse(Map.of());
            this.layer.replaceAll(world, shown);
        }
    }

    @Override
    public void close() {
        this.borders.getApi().removeListener(this.changes);
        HandlerList.unregisterAll(this);
        this.layer.delete();
    }
}
