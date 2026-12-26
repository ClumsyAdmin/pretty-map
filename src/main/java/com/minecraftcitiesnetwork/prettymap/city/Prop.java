package com.minecraftcitiesnetwork.prettymap.city;

import org.jetbrains.annotations.NotNull;

/**
 * Something that stands in the world without being a block, such as a chair.
 *
 * @param model the number of its model
 * @param x     where its middle is, in blocks, as the next two
 * @param turn  where its own directions go, and how far: three numbers for its east, three for up and three for south
 */
public record Prop(int model, double x, double y, double z, float @NotNull [] turn) {

    public static final int TURN = 9;
}
