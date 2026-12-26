package com.minecraftcitiesnetwork.prettymap.chestshop;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import io.paradaux.treasury.api.market.ShopResult;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ShopMarkersTest {

    private final ShopMarkers markers = new ShopMarkers(
            new DecimalFormat("$#,##0.00", DecimalFormatSymbols.getInstance(Locale.ROOT))::format);

    private @NotNull Marker shop(@Nullable String buy, @Nullable String sell, int batch, @Nullable Integer stock,
                                 @Nullable Integer room, @Nullable String owner) {
        return this.markers.of(new ShopResult("world", null, 10, 64, -3, owner == null, null, null, null, null, owner,
                "DIAMOND", "Diamond", "Diamond", false, null, buy == null ? null : new BigDecimal(buy),
                sell == null ? null : new BigDecimal(sell), batch, stock, room, true, false));
    }

    @Test
    void theNameHasThePriceOfOne() {
        Assertions.assertEquals("Diamond $2.50", shop("160", null, 64, 640, 0, "Ann").label());
        Assertions.assertEquals("Diamond $1200.00", shop("1200", null, 1, 5, 0, "Ann").label());
        Assertions.assertEquals("Diamond $0.01", shop("0.10", null, 64, 640, 0, "Ann").label());
        Assertions.assertEquals("Diamond $0.00", shop("0", null, 64, 640, 0, "Ann").label());
        Assertions.assertEquals("Diamond (buys for $2.00)", shop(null, "2", 1, 0, 64, "Ann").label());
    }

    @Test
    void aClickTellsTheDeals() {
        Assertions.assertEquals("**Buy** 64 for $1,600.00 (640 in stock)\n**Sell** 64 for $100.00\nA\\*nn",
                shop("1600", "100", 64, 640, 640, "A*nn").detail());
        Assertions.assertEquals("**Buy** 1 for $5.00\nServer shop", shop("5", null, 1, null, null, null).detail());
    }

    @Test
    void whatCannotBeHadComesLast() {
        Marker soldOut = shop("5", null, 16, 15, 100, "Ann");
        Assertions.assertTrue(soldOut.detail().contains("(sold out)"));
        Marker full = shop(null, "5", 16, 640, 3, "Ann");
        Assertions.assertTrue(full.detail().contains("(full)"));
        Marker buys = shop("5", "3", 16, 0, 640, "Ann");
        Marker good = shop("5", null, 16, 16, 0, "Ann");
        Assertions.assertTrue(good.importance() > buys.importance() && buys.importance() > soldOut.importance());
        Assertions.assertEquals(full.importance(), soldOut.importance());
        Assertions.assertNotEquals(good.colour(), soldOut.colour());
    }
}
