package com.minecraftcitiesnetwork.prettymap.chestshop;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import io.paradaux.treasury.api.ShopQueryApi;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.api.market.ShopResult;
import io.paradaux.treasury.api.market.ShopSearchQuery;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

/** The shops on the map, from {@link #start} until {@link #close}. */
final class ShopMap implements AutoCloseable {

    /** Every sale changes what is in stock, so all shops are read again rather than each of them many times. */
    private static final long TICKS_BETWEEN = 1200;
    /** The search looks for a part of an item's code, and has no other way to ask for all. In SQL this fits any text. */
    private static final String ANY = "%";

    private final Plugin plugin;
    private final MarkerLayer layer;
    private final ShopQueryApi shops;
    private final ShopMarkers markers;
    private final BukkitTask rounds;
    private String lastProblem = "";
    /** Guarded by this. */
    private boolean isClosed;

    private ShopMap(@NotNull Plugin plugin, @NotNull PrettyMapApi map, @NotNull ShopQueryApi shops,
                    @NotNull TreasuryApi money) {
        this.plugin = plugin;
        this.shops = shops;
        this.markers = new ShopMarkers(money::formatAmount);
        this.layer = map.layer(plugin, "chestshop.shops", "Shops");
        // Thousands of them would cover the city for everybody who is not looking for one. The search finds them anyway
        this.layer.setShownAtFirst(false);
        this.rounds = plugin.getServer().getScheduler().runTaskTimer(plugin, this::lookAgain, 0, TICKS_BETWEEN);
    }

    static @NotNull ShopMap start(@NotNull Plugin plugin) {
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        ShopQueryApi shops = plugin.getServer().getServicesManager().load(ShopQueryApi.class);
        TreasuryApi money = plugin.getServer().getServicesManager().load(TreasuryApi.class);
        if (shops == null || money == null) {
            throw new IllegalStateException("Treasury runs, but does not let others ask for its shops");
        }
        return new ShopMap(plugin, map, shops, money);
    }

    /** Bukkit lists the worlds only on the main thread. Asking the database is not for that thread. */
    private void lookAgain() {
        List<World> worlds = List.copyOf(this.plugin.getServer().getWorlds());
        this.plugin.getServer().getScheduler().runTaskAsynchronously(this.plugin, () -> show(worlds));
    }

    private void show(@NotNull List<World> worlds) {
        Map<World, Map<String, Marker>> all = new HashMap<>();
        try {
            // Leaves out what is gone, and what its owner has hidden from /find
            for (ShopResult shop : this.shops.searchShops(ShopSearchQuery.builder().itemKey(ANY).fuzzy(true)
                    .allMatches(true).build())) {
                worlds.stream().filter(world -> isIn(world, shop)).findFirst().ifPresent(world ->
                        all.computeIfAbsent(world, key -> new HashMap<>())
                                .put(shop.signX() + "," + shop.signY() + "," + shop.signZ(), this.markers.of(shop)));
            }
        } catch (RuntimeException | LinkageError ex) {
            say(ex);
            return;
        }
        put(worlds, all);
    }

    private static boolean isIn(@NotNull World world, @NotNull ShopResult shop) {
        // Shops from before there were ids have only the name
        return shop.worldUuid() == null ? world.getName().equals(shop.world()) : world.getUID().equals(shop.worldUuid());
    }

    private synchronized void put(@NotNull List<World> worlds, @NotNull Map<World, Map<String, Marker>> all) {
        this.lastProblem = "";
        if (!this.isClosed) {
            worlds.forEach(world -> this.layer.replaceAll(world, all.getOrDefault(world, Map.of())));
        }
    }

    /** Once, not every minute. */
    private synchronized void say(@NotNull Throwable problem) {
        if (!this.isClosed && !this.lastProblem.equals(problem.toString())) {
            this.lastProblem = problem.toString();
            this.plugin.getLogger().log(Level.WARNING, "Could not read the shops. The map keeps those it has.", problem);
        }
    }

    @Override
    public synchronized void close() {
        this.isClosed = true;
        this.rounds.cancel();
        this.layer.delete();
    }
}
