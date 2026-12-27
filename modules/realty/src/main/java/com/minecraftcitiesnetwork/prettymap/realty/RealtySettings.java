package com.minecraftcitiesnetwork.prettymap.realty;

import org.jetbrains.annotations.NotNull;

/**
 * What stands in the module's config.yml.
 *
 * @param showsOthers whether plots that nobody can have right now are on the map as well
 */
record RealtySettings(@NotNull Listing listing, boolean showsOthers) {
}
