package com.minecraftcitiesnetwork.prettymap.city;

import org.jetbrains.annotations.NotNull;

/** What the map has to know about each kind of block. Kinds are numbered in the order they were first met. */
public interface Looks {

    int AIR = 0;
    /** Never seen from outside: caves, cellars, and the inside of hills and walls. */
    int HIDDEN = 65535;
    /** The air of rooms behind glass, which the page draws only from close by. */
    int ROOM = 65534;

    int numberOf(@NotNull String state);

    /** Fills its whole place and lets no light through. */
    boolean isSolid(int state);

    boolean isGlass(int state);

    boolean isWater(int state);

    /** Red, green and blue from 0 to 255. */
    int colour(int state);

    /** How much of its place a block fills, from 0 to 1. */
    float fill(int state);

    /** How much of what lies behind it a block hides that is half clear, such as ice, from 0 to 1. Water has its own rule. */
    default float dense(int state) {
        return 1;
    }

    /** How much of the block below it a block without a place of its own hides, such as grass or snow, from 0 to 1. */
    default float cover(int state) {
        return .65f;
    }
}
