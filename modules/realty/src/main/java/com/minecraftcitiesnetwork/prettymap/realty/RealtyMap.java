package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import io.github.md5sha256.realty.api.RealtyBackend;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

/** Realty's plots on the map, from {@link #start} until {@link #close}. Main thread only. */
final class RealtyMap implements AutoCloseable {

    /** Realty tells of nearly every change at once. This is for the few it does not tell of. */
    private static final long TICKS_BETWEEN_ALL = 60 * 60 * 20;

    private final ExecutorService worker;
    private final List<MarkerLayer> layers;
    private final Listener changes;
    private final BukkitTask rounds;

    private RealtyMap(@NotNull Plugin plugin, @NotNull PrettyMapApi map, @NotNull RealtyBackend realty,
                      @NotNull RegionContainer regions, @NotNull RealtySettings settings) {
        // One thread, so that an older answer of the database never overwrites a newer one
        this.worker = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().daemon().name("PrettyMap realty").factory());
        Map<Offer.Kind, MarkerLayer> layers = new EnumMap<>(Offer.Kind.class);
        layers.put(Offer.Kind.SALE, map.layer(plugin, "realty.for-sale", "Plots for sale"));
        layers.put(Offer.Kind.RENT, map.layer(plugin, "realty.for-rent", "Plots for rent"));
        if (settings.showsOthers()) {
            layers.put(Offer.Kind.NONE, map.layer(plugin, "realty.others", "Other plots"));
        }
        this.layers = List.copyOf(layers.values());
        Plots plots = new Plots(realty, regions, layers, settings.listing(), plugin.getLogger());
        this.changes = RealtyChanges.follow(plugin, this.worker, plots);
        Runnable round = new Round<>(plugin.getServer()::getWorlds, this.worker, plots::showAll, plugin.getLogger());
        this.rounds = plugin.getServer().getScheduler().runTaskTimer(plugin, round, 0, TICKS_BETWEEN_ALL);
    }

    static @NotNull RealtyMap start(@NotNull Plugin plugin, @NotNull RealtySettings settings) {
        // All that may fail comes first, as nobody would clean up after it
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        RealtyBackend realty = plugin.getServer().getServicesManager().load(RealtyBackend.class);
        if (realty == null) {
            throw new IllegalStateException("Realty runs, but does not let others ask for its plots");
        }
        return new RealtyMap(plugin, map, realty, WorldGuard.getInstance().getPlatform().getRegionContainer(), settings);
    }

    @Override
    public void close() {
        this.rounds.cancel();
        HandlerList.unregisterAll(this.changes);
        this.worker.shutdownNow();
        this.layers.forEach(MarkerLayer::delete);
    }
}
