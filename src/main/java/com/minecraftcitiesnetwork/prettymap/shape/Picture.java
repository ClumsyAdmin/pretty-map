package com.minecraftcitiesnetwork.prettymap.shape;

import org.jetbrains.annotations.NotNull;

/**
 * A texture as large as it is in the resource pack.
 *
 * @param dots red, green, blue and alpha of each dot, from 0 to 255 in one list each
 */
record Picture(int wide, int high, float @NotNull [][] dots) {
}
