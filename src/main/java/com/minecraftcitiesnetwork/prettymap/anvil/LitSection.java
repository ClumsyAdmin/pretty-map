package com.minecraftcitiesnetwork.prettymap.anvil;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Blocks, and how much light of lamps the server has worked out for each of them.
 *
 * @param light four bits for each block, in the order x, z, y and the lower half of a byte first. Null: none anywhere
 */
public record LitSection(@NotNull ChunkSection blocks, byte @Nullable [] light) {

    private static final int BLOCKS = 4096;

    public LitSection {
        // Whatever else that is, it is no light of a section
        light = light == null || light.length != BLOCKS / 2 ? null : light;
    }

    /** From 0 to 15. */
    public int lightAt(int block) {
        return this.light == null ? 0 : this.light[block >> 1] >> (block & 1) * 4 & 15;
    }
}
