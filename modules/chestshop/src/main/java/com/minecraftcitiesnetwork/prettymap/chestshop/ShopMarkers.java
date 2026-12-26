package com.minecraftcitiesnetwork.prettymap.chestshop;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import io.paradaux.treasury.api.market.ShopResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;

/**
 * Turns shops into points. The name has the item first, so that the search finds it, and then the price of one: the
 * search lists equal items by that, so the cheapest comes first.
 *
 * @param money writes an amount as the server does everywhere
 */
record ShopMarkers(@NotNull Function<BigDecimal, String> money) {

    private static final int ORANGE = 0xD9730D;
    private static final int GREY = 0x868E96;
    /** Shops stand wall to wall. From farther away nobody could tell them apart. */
    private static final double FARTHEST = 250;
    private static final BigDecimal LEAST = new BigDecimal("0.01");

    @NotNull Marker of(@NotNull ShopResult shop) {
        boolean isEmpty = shop.currentStock() != null && shop.currentStock() < shop.batchQty();
        boolean isFull = shop.estimatedCapacity() != null && shop.estimatedCapacity() < shop.batchQty();
        boolean canBuy = shop.buyPrice() != null && !isEmpty;
        boolean canSell = shop.sellPrice() != null && !isFull;
        List<String> lines = new ArrayList<>();
        if (shop.buyPrice() != null) {
            lines.add("**Buy** " + deal(shop, shop.buyPrice()) + (isEmpty ? " (sold out)"
                    : shop.currentStock() == null ? "" : " (" + shop.currentStock() + " in stock)"));
        }
        if (shop.sellPrice() != null) {
            lines.add("**Sell** " + deal(shop, shop.sellPrice()) + (isFull ? " (full)" : ""));
        }
        String owner = shop.adminShop() ? "Server shop" : shop.ownerName();
        if (owner != null && !owner.isBlank()) {
            lines.add(Marker.plain(owner));
        }
        return Marker.point(shop.signX() + .5, shop.signY() + .5, shop.signZ() + .5)
                .label(name(shop)).detail(String.join("\n", lines)).colour(canBuy || canSell ? ORANGE : GREY)
                // Where there is no room for all, and in the search: after places and plots, and first what can be bought
                .importance(canBuy ? -1 : canSell ? -2 : -3).distance(0, FARTHEST).build();
    }

    private @NotNull String name(@NotNull ShopResult shop) {
        String item = shop.itemName() == null || shop.itemName().isBlank() ? shop.itemKey() : shop.itemName();
        return shop.buyPrice() != null ? item + " " + each(shop, shop.buyPrice())
                : shop.sellPrice() != null ? item + " (buys for " + each(shop, shop.sellPrice()) + ")" : item;
    }

    private @NotNull String deal(@NotNull ShopResult shop, @NotNull BigDecimal price) {
        return Marker.plain(shop.batchQty() + " for " + this.money.apply(price));
    }

    private @NotNull String each(@NotNull ShopResult shop, @NotNull BigDecimal price) {
        BigDecimal one = price.divide(BigDecimal.valueOf(Math.max(1, shop.batchQty())), 2, RoundingMode.HALF_UP);
        // Without what stands between thousands, or 1,200 would be listed before 900
        return this.money.apply(price.signum() > 0 ? one.max(LEAST) : one).replaceAll("(?<=\\d)[,' ](?=\\d{3})", "");
    }
}
