package com.minecraftcitiesnetwork.prettymap.realty;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.jetbrains.annotations.NotNull;

/**
 * The page about a plot on another website.
 *
 * @param address with {@code {world}} and {@code {plot}} where their names belong; empty when there is no such website
 */
record Listing(@NotNull String address) {

    /** What to put below the price: a link, or nothing. */
    @NotNull String text(@NotNull String world, @NotNull String plot) {
        return this.address.isBlank() ? "" : "\n[See the listing]("
                + this.address.replace("{world}", encode(world)).replace("{plot}", encode(plot)) + ")";
    }

    private static @NotNull String encode(@NotNull String name) {
        return URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
