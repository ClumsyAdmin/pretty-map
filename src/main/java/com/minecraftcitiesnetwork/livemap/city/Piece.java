package com.minecraftcitiesnetwork.livemap.city;

import org.jetbrains.annotations.NotNull;

/**
 * One square of the map, 64 x 64 cells. A cell is 2^level blocks wide.
 *
 * @param content the blocks or cells as the page reads them
 */
public record Piece(int level, int x, int z, byte @NotNull [] content) {

    public static final int CELLS = 64;
    /** With one more cell on each side, so that the page sees what lies next to it. */
    static final int WIDE = CELLS + 2;
}
