package com.minecraftcitiesnetwork.livemap.realty;

import com.minecraftcitiesnetwork.livemap.api.Marker;
import com.minecraftcitiesnetwork.livemap.api.MarkerLayer;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.RegionWithState;
import io.github.md5sha256.realty.api.RegionState;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Puts plots on the map while they can be had. It asks the database, so it is not for the main thread. */
final class Plots {

    private static final int GREEN = 0x2B8A3E;
    private static final int BLUE = 0x1971C2;
    /** Most plots are rooms and houses. From farther away they would only cover the city. */
    private static final double FARTHEST = 1500;

    private final RealtyBackend realty;
    private final RegionContainer regions;
    private final Server server;
    private final MarkerLayer forSale;
    private final MarkerLayer forRent;
    private final Logger logger;

    Plots(@NotNull RealtyBackend realty, @NotNull RegionContainer regions, @NotNull Server server,
          @NotNull MarkerLayer forSale, @NotNull MarkerLayer forRent, @NotNull Logger logger) {
        this.realty = realty;
        this.regions = regions;
        this.server = server;
        this.forSale = forSale;
        this.forRent = forRent;
        this.logger = logger;
    }

    void showAll() {
        try {
            Map<UUID, Map<String, Marker>> sale = new HashMap<>();
            Map<UUID, Map<String, Marker>> rent = new HashMap<>();
            for (RegionWithState plot : this.realty.getAllRegionsWithState()) {
                World world = this.server.getWorld(plot.region().worldId());
                Offer offer = offerOf(plot);
                Marker marker = world == null || offer == null ? null
                        : marker(world, plot.region().worldGuardRegionId(), offer);
                if (marker != null) {
                    (offer.isRent() ? rent : sale).computeIfAbsent(world.getUID(), key -> new HashMap<>())
                            .put(plot.region().worldGuardRegionId(), marker);
                }
            }
            for (World world : this.server.getWorlds()) {
                this.forSale.replaceAll(world, sale.getOrDefault(world.getUID(), Map.of()));
                this.forRent.replaceAll(world, rent.getOrDefault(world.getUID(), Map.of()));
            }
        } catch (RuntimeException ex) {
            // Thrown on, it would end the repeating task
            this.logger.log(Level.WARNING, "Could not read the plots from Realty. The map keeps those it has.", ex);
        }
    }

    void show(@NotNull World world, @NotNull String id) {
        try {
            RegionWithState plot = this.realty.getRegionWithState(id, world.getUID());
            Offer offer = plot == null ? null : offerOf(plot);
            Marker marker = offer == null ? null : marker(world, id, offer);
            put(this.forSale, world, id, offer != null && !offer.isRent() ? marker : null);
            put(this.forRent, world, id, offer != null && offer.isRent() ? marker : null);
        } catch (RuntimeException ex) {
            this.logger.log(Level.WARNING, "Could not read the plot " + id + " from Realty.", ex);
        }
    }

    private static void put(@NotNull MarkerLayer layer, @NotNull World world, @NotNull String id, @Nullable Marker marker) {
        if (marker == null) {
            layer.remove(world, id);
        } else {
            layer.put(world, id, marker);
        }
    }

    private @Nullable Offer offerOf(@NotNull RegionWithState plot) {
        if (plot.state() == RegionState.LEASED) {
            return null;
        }
        if (plot.state() != RegionState.FOR_LEASE) {
            // An owner can sell a plot on, so one that is sold may be for sale as well
            return Offer.sale(plot.placeholders());
        }
        LeaseholdContractEntity lease = this.realty.getLeaseholdContract(plot.region().worldGuardRegionId(),
                plot.region().worldId());
        return lease != null && lease.acceptingTenants() ? Offer.rent(lease.price(), lease.durationSeconds()) : null;
    }

    private @Nullable Marker marker(@NotNull World world, @NotNull String id, @NotNull Offer offer) {
        RegionManager manager = this.regions.get(BukkitAdapter.adapt(world));
        ProtectedRegion region = manager == null ? null : manager.getRegion(id);
        Marker.Builder marker = region == null ? null : PlotShape.of(region);
        return marker == null ? null : marker.label(id).detail(offer.text()).colour(offer.isRent() ? BLUE : GREEN)
                .distance(0, FARTHEST).build();
    }
}
