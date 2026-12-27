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
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Puts plots on the map, each in the layer of what is offered. A kind without a layer is not shown. It asks the database, so it is not for the main thread. */
final class Plots {

    private static final int GREEN = 0x2B8A3E;
    private static final int BLUE = 0x1971C2;
    private static final int GREY = 0x868E96;
    /** Most plots are rooms and houses. From farther away they would only cover the city. */
    private static final double FARTHEST = 600;

    private final RealtyBackend realty;
    private final RegionContainer regions;
    private final Map<Offer.Kind, MarkerLayer> layers;
    private final Listing listing;
    private final Logger logger;

    Plots(@NotNull RealtyBackend realty, @NotNull RegionContainer regions, @NotNull Map<Offer.Kind, MarkerLayer> layers,
          @NotNull Listing listing, @NotNull Logger logger) {
        this.realty = realty;
        this.regions = regions;
        this.layers = layers;
        this.listing = listing;
        this.logger = logger;
        // Thousands of plots would cover the city for everybody who is not looking for one
        layers.values().forEach(layer -> layer.setShownAtFirst(false));
    }

    void showAll(@NotNull List<World> worlds) {
        for (World world : worlds) {
            try {
                showAll(world);
            } catch (RuntimeException ex) {
                // The other worlds are still to come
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
        Map<Offer.Kind, Map<String, Marker>> found = new EnumMap<>(Offer.Kind.class);
        this.layers.keySet().forEach(kind -> found.put(kind, new HashMap<>()));
        for (ProtectedRegion region : List.copyOf(manager.getRegions().values())) {
            Offer offer = offerOf(world, region.getId());
            Marker marker = offer == null ? null : marker(world, region, offer);
            if (marker != null) {
                found.get(offer.kind()).put(region.getId(), marker);
            }
        }
        this.layers.forEach((kind, layer) -> layer.replaceAll(world, found.get(kind)));
    }

    void show(@NotNull World world, @NotNull String id) {
        try {
            RegionManager manager = this.regions.get(BukkitAdapter.adapt(world));
            ProtectedRegion region = manager == null ? null : manager.getRegion(id);
            Offer offer = region == null ? null : offerOf(world, id);
            Marker marker = offer == null ? null : marker(world, region, offer);
            this.layers.forEach((kind, layer) -> put(layer, world, id, offer != null && offer.kind() == kind ? marker : null));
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

    /**
     * Null when the plot is nothing for the map. Asks for the contracts alone: Realty's own lists look up the names of all
     * owners, which takes many times longer.
     */
    private @Nullable Offer offerOf(@NotNull World world, @NotNull String id) {
        RegionInfo plot = this.realty.getRegionInfo(id, world.getUID());
        LeaseholdContractEntity lease = plot.leasehold();
        if (plot.freehold() == null && lease == null) {
            // WorldGuard has many regions that are no plots
            return null;
        }
        Offer offer = null;
        if (plot.freehold() != null) {
            // An owner can sell a plot on, so one that is sold may be for sale as well
            offer = Offer.sale(plot.freehold().price(), plot.auction() != null);
        } else if (lease.tenantId() == null && lease.acceptingTenants()) {
            offer = Offer.rent(lease.price(), lease.durationSeconds());
        }
        return offer == null && this.layers.containsKey(Offer.Kind.NONE) ? Offer.NONE : offer;
    }

    private @Nullable Marker marker(@NotNull World world, @NotNull ProtectedRegion region, @NotNull Offer offer) {
        Marker.Builder marker = PlotShape.of(region);
        return marker == null ? null : marker.label(region.getId())
                .detail(offer.text() + this.listing.text(world.getName(), region.getId()))
                .colour(switch (offer.kind()) {
                    case SALE -> GREEN;
                    case RENT -> BLUE;
                    case NONE -> GREY;
                }).distance(0, FARTHEST).build();
    }
}
