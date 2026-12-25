package com.minecraftcitiesnetwork.livemap.realty;

import com.minecraftcitiesnetwork.livemap.api.LiveMapApi;
import com.sk89q.worldguard.WorldGuard;
import io.github.md5sha256.realty.api.RealtyBackend;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.bukkit.plugin.java.JavaPlugin;

/** Shows the plots that Realty has for sale and for rent on LiveMap. */
public final class RealtyMap extends JavaPlugin {

    /** Realty tells of nearly every change at once. This is for the few it does not tell of. */
    private static final long MINUTES_BETWEEN_ALL = 60;

    private ScheduledExecutorService worker;

    @Override
    public void onEnable() {
        LiveMapApi map = getServer().getServicesManager().load(LiveMapApi.class);
        RealtyBackend realty = getServer().getServicesManager().load(RealtyBackend.class);
        if (map == null || realty == null) {
            getLogger().severe((map == null ? "LiveMap" : "Realty") + " is not running, so there is nothing to show.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        // One thread, so that an older answer of the database never overwrites a newer one
        this.worker = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("LiveMapRealty").factory());
        Plots plots = new Plots(realty, WorldGuard.getInstance().getPlatform().getRegionContainer(), getServer(),
                map.layer(this, "for-sale", "Plots for sale"), map.layer(this, "for-rent", "Plots for rent"), getLogger());
        RealtyChanges.follow(this, this.worker, plots);
        this.worker.scheduleWithFixedDelay(plots::showAll, 0, MINUTES_BETWEEN_ALL, TimeUnit.MINUTES);
    }

    @Override
    public void onDisable() {
        ExecutorService running = this.worker;
        if (running != null) {
            running.shutdownNow();
        }
    }
}
