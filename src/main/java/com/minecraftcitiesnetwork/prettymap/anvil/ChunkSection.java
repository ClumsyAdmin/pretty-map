package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** 16 x 16 x 16 blocks: the kinds of block in it, and which kind stands where (none when there is only one). */
public record ChunkSection(int y, @NotNull String @NotNull [] kinds, long @Nullable [] data) {

    private static final int BLOCKS = 4096;
    private static final long MIX = 0x9e3779b97f4a7c15L;
    /** Its power follows the daylight, but nobody sees that. Otherwise a city full of them is drawn again all day. */
    private static final String DAYLIGHT = "minecraft:daylight_detector[";

    public ChunkSection {
        for (int i = 0; i < kinds.length; i++) {
            if (kinds[i].startsWith(DAYLIGHT)) {
                kinds = kinds.clone();
                for (; i < kinds.length; i++) {
                    kinds[i] = withoutPower(kinds[i]);
                }
            }
        }
    }

    private static @NotNull String withoutPower(@NotNull String kind) {
        if (!kind.startsWith(DAYLIGHT)) {
            return kind;
        }
        return kind.contains("inverted=true") ? DAYLIGHT + "inverted=true,power=0]"
                : DAYLIGHT.substring(0, DAYLIGHT.length() - 1);
    }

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

    /**
     * Changes when a block in the section changes. {@link Arrays#hashCode(long[])} would not do: it adds both halves of
     * a number up, so a row of equal blocks can become another one without a trace.
     */
    public int fingerprint() {
        long sum = Arrays.hashCode(this.kinds) * 31L + this.y;
        if (this.data != null) {
            for (long packed : this.data) {
                sum = (sum ^ packed) * MIX;
                sum ^= sum >>> 32;
            }
        }
        // The upper half, which every bit has a say in. The lower one would miss changes at the very end
        return (int) (sum * MIX >>> 32);
    }
}
