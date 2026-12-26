package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.sk89q.worldguard.WorldGuard;
import io.github.md5sha256.realty.api.RealtyBackend;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.bukkit.plugin.java.JavaPlugin;

/** Shows the plots that Realty has for sale and for rent on PrettyMap. */
public final class RealtyMap extends JavaPlugin {

    /** Realty tells of nearly every change at once. This is for the few it does not tell of. */
    private static final long TICKS_BETWEEN_ALL = 60 * 60 * 20;

    private ExecutorService worker;

    @Override
    public void onEnable() {
        // Realty stops itself when it has no database, and then its classes are gone as well
        for (String needed : List.of("PrettyMap", "Realty")) {
            if (!getServer().getPluginManager().isPluginEnabled(needed)) {
                getLogger().severe(needed + " is not running, so there is nothing to show.");
                getServer().getPluginManager().disablePlugin(this);
                return;
            }
        }
        PrettyMapApi map = Objects.requireNonNull(getServer().getServicesManager().load(PrettyMapApi.class));
        RealtyBackend realty = Objects.requireNonNull(getServer().getServicesManager().load(RealtyBackend.class));
        saveDefaultConfig();
        // One thread, so that an older answer of the database never overwrites a newer one
        this.worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("PrettyMapRealty").factory());
        Plots plots = new Plots(realty, WorldGuard.getInstance().getPlatform().getRegionContainer(),
                map.layer(this, "for-sale", "Plots for sale"), map.layer(this, "for-rent", "Plots for rent"),
                new Listing(getConfig().getString("listing", "")), getLogger());
        RealtyChanges.follow(this, this.worker, plots);
        getServer().getScheduler().runTaskTimer(this,
                new Round<>(getServer()::getWorlds, this.worker, plots::showAll, getLogger()), 0, TICKS_BETWEEN_ALL);
    }

    @Override
    public void onDisable() {
        ExecutorService running = this.worker;
        if (running != null) {
            running.shutdownNow();
        }
    }
}
