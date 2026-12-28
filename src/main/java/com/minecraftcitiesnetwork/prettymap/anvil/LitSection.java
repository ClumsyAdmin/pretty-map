package com.minecraftcitiesnetwork.prettymap.anvil;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Blocks, and how much light of lamps the server has worked out for each of them.
 *
 * @param light four bits for each block, in the order x, z, y and the lower half of a byte first. Null: none anywhere
 * @param sky   the same for daylight. Null: none, or all of it where nothing lies above
 */
public record LitSection(@NotNull ChunkSection blocks, byte @Nullable [] light, byte @Nullable [] sky) {

    private static final int BLOCKS = 4096;

    public LitSection {
        // Whatever else that is, it is no light of a section
        light = light == null || light.length != BLOCKS / 2 ? null : light;
        sky = sky == null || sky.length != BLOCKS / 2 ? null : sky;
    }

    public LitSection(@NotNull ChunkSection blocks, byte @Nullable [] light) {
        this(blocks, light, null);
    }

    /** From 0 to 15. */
    public int lightAt(int block) {
        return this.light == null ? 0 : this.light[block >> 1] >> (block & 1) * 4 & 15;
    }

    /** From 0 to 15, of the sun. */
    public int daylightAt(int block) {
        return this.sky == null ? 0 : this.sky[block >> 1] >> (block & 1) * 4 & 15;
    }
}
