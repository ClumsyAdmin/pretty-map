package com.minecraftcitiesnetwork.livemap.realty;

import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class OfferTest {

    private static String sale(String price, String auction) {
        return Objects.requireNonNull(Offer.sale(Map.of("price", price, "has_auction", auction, "titleholder", "Somebody")))
                .text();
    }

    @Test
    void aPlotWithAPriceIsForSale() {
        Assertions.assertEquals("**For sale:** $12,000", sale("12,000.00", "false"));
        Assertions.assertEquals("**For sale:** $99.50", sale("99.50", "false"));
    }

    @Test
    void anAuctionNeedsNoPrice() {
        Assertions.assertEquals("**Up for auction**", sale("", "true"));
    }

    @Test
    void aPlotWithoutAPriceIsNotForSale() {
        Assertions.assertNull(Offer.sale(Map.of("price", "", "has_auction", "false")));
        Assertions.assertNull(Offer.sale(Map.of()));
    }

    @Test
    void rentSaysForHowLong() {
        Assertions.assertEquals("**For rent:** $1,450 for 14 days", Offer.rent(1450, 14 * 86_400).text());
        Assertions.assertEquals("**For rent:** $5.25 for 1 day", Offer.rent(5.25, 86_400).text());
        Assertions.assertEquals("**For rent:** $5 for 36 hours", Offer.rent(5, 36 * 3_600).text());
        Assertions.assertEquals("**For rent:** $5 for 1 minute", Offer.rent(5, 10).text());
    }
}
