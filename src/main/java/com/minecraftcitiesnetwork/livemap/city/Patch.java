package com.minecraftcitiesnetwork.livemap.city;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/** All that is drawn of one patch of land. */
public record Patch(@NotNull List<Piece> pieces, @NotNull Ground ground) {

    /** Blocks along each side of a patch. */
    public static final int SIZE = 256;

    /** The highest thing on every 8 x 8 blocks: its height above the bottom of the world (0: nothing) and colour. */
    public record Ground(short @NotNull [] heights, int @NotNull [] colours) {

        public static final int SPOT = 8;
        public static final int SPOTS = SIZE / SPOT;
    }
}
