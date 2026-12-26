package com.minecraftcitiesnetwork.prettymap.shape;

/**
 * One face of a block.
 *
 * @param quad  the number of its shape
 * @param side  0 west, 1 east, 2 down, 3 up, 4 north, 5 south
 * @param flush lies against the next block
 * @param cube  covers that whole side
 */
record Face(int quad, int side, boolean flush, boolean cube, int texture, int tint) {
}
