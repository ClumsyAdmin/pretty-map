package com.minecraftcitiesnetwork.livemap.anvil;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** 16 x 16 x 16 blocks: the kinds of block in it, and which kind stands where (none when there is only one). */
public record ChunkSection(int y, @NotNull String @NotNull [] kinds, long @Nullable [] data) {

    private static final int BLOCKS = 4096;

    /** Writes the number of each block's kind, in the order x, z, y. */
    public void unpack(int @NotNull [] into) {
        if (this.data == null) {
            Arrays.fill(into, 0, BLOCKS, 0);
            return;
        }
        int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(this.kinds.length - 1));
        int perLong = 64 / bits;
        int mask = (1 << bits) - 1;
        int at = 0;
        for (long packed : this.data) {
            for (int i = 0; i < perLong && at < BLOCKS; i++, at++) {
                into[at] = (int) (packed >>> i * bits) & mask;
            }
        }
    }

    /** Changes when a block in the section changes. */
    public int fingerprint() {
        return (Arrays.hashCode(this.kinds) * 31 + Arrays.hashCode(this.data)) * 31 + this.y;
    }
}
