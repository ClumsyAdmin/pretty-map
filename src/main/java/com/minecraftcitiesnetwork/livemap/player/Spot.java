package com.minecraftcitiesnetwork.livemap.player;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Where a player is, in tenths of a block, and which way they look, from 0 to 359 degrees. */
record Spot(@NotNull UUID id, @NotNull String name, int x, int y, int z, int turn) {

    private static final int TENTHS = 10;
    private static final int CIRCLE = 360;

    static @NotNull Spot of(@NotNull UUID id, @NotNull String name, double x, double y, double z, float turn) {
        return new Spot(id, name, tenths(x), tenths(y), tenths(z), Math.floorMod(Math.round(turn), CIRCLE));
    }

    private static int tenths(double blocks) {
        return (int) Math.round(blocks * TENTHS);
    }

    boolean isSamePlayer(@NotNull Spot other) {
        return this.id.equals(other.id) && this.name.equals(other.name);
    }
}
