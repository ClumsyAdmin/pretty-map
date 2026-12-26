package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.RegionInfo;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private static final double FARTHEST = 600;

    private final RealtyBackend realty;
    private final RegionContainer regions;
    private final Server server;
    private final MarkerLayer forSale;
    private final MarkerLayer forRent;
    private final Listing listing;
    private final Logger logger;

    Plots(@NotNull RealtyBackend realty, @NotNull RegionContainer regions, @NotNull Server server,
          @NotNull MarkerLayer forSale, @NotNull MarkerLayer forRent, @NotNull Listing listing,
          @NotNull Logger logger) {
        this.realty = realty;
        this.regions = regions;
        this.server = server;
        this.forSale = forSale;
        this.forRent = forRent;
        this.listing = listing;
        this.logger = logger;
        // Thousands of plots would cover the city for everybody who is not looking for one
        this.forSale.setShownAtFirst(false);
        this.forRent.setShownAtFirst(false);
    }

    void showAll() {
        for (World world : this.server.getWorlds()) {
            try {
                showAll(world);
            } catch (RuntimeException ex) {
                // Thrown on, it would end the repeating task
                this.logger.log(Level.WARNING, "Could not read the plots of " + world.getName()
                        + " from Realty. The map keeps those it has.", ex);
            }
        }
    }

    private void showAll(@NotNull World world) {
        RegionManager manager = this.regions.get(BukkitAdapter.adapt(world));
        if (manager == null) {
            return;
        }
        Map<String, Marker> sale = new HashMap<>();
        Map<String, Marker> rent = new HashMap<>();
        for (ProtectedRegion region : List.copyOf(manager.getRegions().values())) {
            Offer offer = offerOf(world, region.getId());
            Marker marker = offer == null ? null : marker(world, region, offer);
            if (marker != null) {
                (offer.isRent() ? rent : sale).put(region.getId(), marker);
            }
        }
        this.forSale.replaceAll(world, sale);
        this.forRent.replaceAll(world, rent);
    }

    void show(@NotNull World world, @NotNull String id) {
        try {
            RegionManager manager = this.regions.get(BukkitAdapter.adapt(world));
            ProtectedRegion region = manager == null ? null : manager.getRegion(id);
            Offer offer = region == null ? null : offerOf(world, id);
            Marker marker = offer == null ? null : marker(world, region, offer);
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

    /** Asks for the contracts alone. Realty's own lists look up the names of all owners, which takes many times longer. */
    private @Nullable Offer offerOf(@NotNull World world, @NotNull String id) {
        RegionInfo plot = this.realty.getRegionInfo(id, world.getUID());
        if (plot.freehold() != null) {
            // An owner can sell a plot on, so one that is sold may be for sale as well
            return Offer.sale(plot.freehold().price(), plot.auction() != null);
        }
        LeaseholdContractEntity lease = plot.leasehold();
        return lease != null && lease.tenantId() == null && lease.acceptingTenants()
                ? Offer.rent(lease.price(), lease.durationSeconds()) : null;
    }

    private @Nullable Marker marker(@NotNull World world, @NotNull ProtectedRegion region, @NotNull Offer offer) {
        Marker.Builder marker = PlotShape.of(region);
        return marker == null ? null : marker.label(region.getId())
                .detail(offer.text() + this.listing.text(world.getName(), region.getId()))
                .colour(offer.isRent() ? BLUE : GREEN).distance(0, FARTHEST).build();
    }
}
