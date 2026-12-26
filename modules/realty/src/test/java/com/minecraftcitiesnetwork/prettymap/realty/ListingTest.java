package com.minecraftcitiesnetwork.prettymap.realty;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ListingTest {

    @Test
    void namesAreMadeSafeForAnAddress() {
        Assertions.assertEquals("\n[See the listing](https://example.com/my%20world/a%2Fb%28c%29)",
                new Listing("https://example.com/{world}/{plot}").text("my world", "a/b(c)"));
    }

    @Test
    void thereIsNoLinkWithoutAWebsite() {
        Assertions.assertEquals("", new Listing("").text("world", "c-104"));
    }
}
