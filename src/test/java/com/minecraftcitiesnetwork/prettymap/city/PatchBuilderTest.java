package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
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
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), PatchBuilderTest::chunk);
        PieceReader piece = new PieceReader(PieceReader.bytes(patch.pieces().getFirst().content()));
        Assertions.assertEquals(1, piece.cell(8, HIGH - 1, 8));
        Assertions.assertEquals(Looks.AIR, piece.cell(8, HIGH, 8));
        Assertions.assertEquals(HIGH - 2, piece.lowest(), "the hidden layers below are left out");
        Assertions.assertEquals(Looks.HIDDEN, piece.cell(8, HIGH - 2, 8));
    }

    @Test
    void aPatchHasAllItsPiecesAndTheGround() {
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(-1, 2, WorldKind.LAND), PatchBuilderTest::chunk);
        Assertions.assertEquals(21, patch.pieces().size());
        Assertions.assertEquals(-4, patch.pieces().getFirst().x());
        Assertions.assertEquals(8, patch.pieces().getFirst().z());
        Assertions.assertEquals(HIGH, patch.ground().getFirst().heights()[0]);
        Assertions.assertEquals(0x646464, patch.ground().getFirst().colours()[5]);
    }

    @Test
    void emptyLandHasNoPieces() {
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), (x, z) -> List.of());
        Assertions.assertTrue(patch.pieces().stream().allMatch(piece -> piece.content() == null));
        Assertions.assertEquals(0, patch.ground().getFirst().heights()[0]);
    }

    /** 16 layers of floor, 16 of air, and rock from there up to the 192nd layer. */
    private static @NotNull List<ChunkSection> hall(int x, int z) {
        List<ChunkSection> sections = new ArrayList<>();
        for (int y = -4; y < 8; y++) {
            sections.add(new ChunkSection(y, new String[] {y == -3 ? "air" : "stone"}, null));
        }
        return sections;
    }

    @Test
    void aRoofIsLiftedOff() {
        Patch closed = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), PatchBuilderTest::hall);
        Assertions.assertEquals(192, closed.ground().getFirst().heights()[0]);
        Patch open = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.ROOFED), PatchBuilderTest::hall);
        Assertions.assertEquals(16, open.ground().getFirst().heights()[0], "the floor of the hall");
    }

    @Test
    void rockWithoutAHallIsCutFlat() {
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.ROOFED), (x, z) -> hall(x, z).stream()
                .map(section -> new ChunkSection(section.y(), new String[] {"stone"}, null)).toList());
        Assertions.assertEquals(164, patch.ground().getFirst().heights()[0]);
    }

    @Test
    void belowAnIslandIsNothingButAir() {
        // 16 layers of stone, 80 blocks up, over the whole patch and far beyond
        PatchBuilder.Chunks island = (x, z) -> List.of(new ChunkSection(1, new String[] {"stone"}, null));
        Patch land = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), island);
        Assertions.assertEquals(94, new PieceReader(PieceReader.bytes(land.pieces().getFirst().content())).lowest());
        Patch floating = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.FLOATING), island);
        PieceReader piece = new PieceReader(PieceReader.bytes(floating.pieces().getFirst().content()));
        Assertions.assertEquals(79, piece.lowest(), "air right below it, and nothing further down");
        Assertions.assertEquals(1, piece.cell(8, 80, 8));
        Assertions.assertEquals(1, piece.cell(8, 95, 8));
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
