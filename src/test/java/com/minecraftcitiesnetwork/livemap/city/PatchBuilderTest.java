package com.minecraftcitiesnetwork.livemap.city;

import com.minecraftcitiesnetwork.livemap.anvil.ChunkSection;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PatchBuilderTest {

    /** Stone from the bottom up to 16 layers, with a closed cave in every chunk. */
    private static final int HIGH = 16;

    private static @NotNull List<ChunkSection> chunk(int x, int z) {
        long[] data = new long[256];
        // Kind 1, air, at 8, 8, 8
        int at = 8 << 8 | 8 << 4 | 8;
        data[at / 16] = 1L << at % 16 * 4;
        return List.of(new ChunkSection(-4, new String[] {"stone", "air"}, data));
    }

    @Test
    void onlyWhatDaylightReachesIsKept() {
        Patch patch = new PatchBuilder(new TwoKinds()).build(0, 0, PatchBuilderTest::chunk);
        PieceReader piece = new PieceReader(patch.pieces().getFirst().content());
        Assertions.assertEquals(1, piece.cell(8, HIGH - 1, 8));
        Assertions.assertEquals(Looks.AIR, piece.cell(8, HIGH, 8));
        Assertions.assertEquals(HIGH - 2, piece.lowest(), "the hidden layers below are left out");
        Assertions.assertEquals(Looks.HIDDEN, piece.cell(8, HIGH - 2, 8));
    }

    @Test
    void aPatchHasAllItsPiecesAndTheGround() {
        Patch patch = new PatchBuilder(new TwoKinds()).build(-1, 2, PatchBuilderTest::chunk);
        Assertions.assertEquals(21, patch.pieces().size());
        Assertions.assertEquals(-4, patch.pieces().getFirst().x());
        Assertions.assertEquals(8, patch.pieces().getFirst().z());
        Assertions.assertEquals(HIGH, patch.ground().heights()[0]);
        Assertions.assertEquals(0x646464, patch.ground().colours()[5]);
    }

    @Test
    void emptyLandHasNoPieces() {
        Patch patch = new PatchBuilder(new TwoKinds()).build(0, 0, (x, z) -> List.of());
        Assertions.assertTrue(patch.pieces().isEmpty());
        Assertions.assertEquals(0, patch.ground().heights()[0]);
    }

    /** Air, and grey stone. */
    private static final class TwoKinds implements Looks {

        private final List<String> names = new ArrayList<>(List.of("air", "stone"));

        @Override
        public int numberOf(@NotNull String state) {
            if (!this.names.contains(state)) {
                this.names.add(state);
            }
            return this.names.indexOf(state);
        }

        @Override
        public boolean isSolid(int state) {
            return state == 1;
        }

        @Override
        public boolean isGlass(int state) {
            return false;
        }

        @Override
        public boolean isWater(int state) {
            return false;
        }

        @Override
        public int colour(int state) {
            return state == 1 ? 0x646464 : 0;
        }

        @Override
        public float fill(int state) {
            return state == 1 ? 1 : 0;
        }
    }
}
