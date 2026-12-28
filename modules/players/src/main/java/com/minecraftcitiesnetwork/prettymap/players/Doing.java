package com.minecraftcitiesnetwork.prettymap.players;

import org.jetbrains.annotations.NotNull;

/** How a player gets about. Pages hear the number of it, so poses.js has the same in the same order. */
enum Doing {
    ON_FOOT, FLYING, GLIDING, RIDING,
    /** They want to be only a pin, so pages must not hear what they do. */
    UNTOLD;

    /** What the game would show of all that is true. */
    static @NotNull Doing of(boolean isSeated, boolean isGliding, boolean isFlying) {
        if (isSeated) {
            return RIDING;
        }
        if (isGliding) {
            return GLIDING;
        }
        return isFlying ? FLYING : ON_FOOT;
    }
}
