package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.LitSection;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LampLightTest {

    private static final String AIR = "minecraft:air";
    private static final String STONE = "minecraft:stone";
    private static final String GLASS = "minecraft:glass";

    private final LampLight light = new LampLight(new RandomWorld.KnownLooks());

    /** The lowest layer is of one kind, and all above it of another. */
    private static @NotNull ChunkSection floor(int y, @NotNull String floor, @NotNull String above) {
        long[] data = new long[256];
        for (int i = 16; i < 256; i++) {
            data[i] = 0x1111111111111111L;
        }
        return new ChunkSection(y, new String[] {floor, above}, data);
    }

    private static byte @NotNull [] lit(int block, int light) {
        byte[] all = new byte[2048];
        all[block >> 1] = (byte) (light << (block & 1) * 4);
        return all;
    }

    private char @NotNull [] cells(@NotNull LitSection... sections) {
        return this.light.cells(List.of(sections), (x, z) -> true);
    }

    @Test
    void theAirAboveTheGroundIsLit() {
        // Column 5, 2 in the layer above the floor
        char[] cells = cells(new LitSection(floor(4, STONE, AIR), lit(256 + 2 * 16 + 5, 13)));
        Assertions.assertEquals((64 + 64) / 2 << 4 | 13, cells[8 + 2]);
        Assertions.assertEquals(0, cells[0]);
    }

    @Test
    void lightGoesThroughGlass() {
        char[] cells = cells(new LitSection(floor(4, STONE, GLASS), lit(256, 9)));
        Assertions.assertEquals(9, cells[0] & 15);
    }

    @Test
    void theAirMayLieInTheNextSection() {
        ChunkSection full = new ChunkSection(4, new String[] {STONE}, null);
        ChunkSection air = new ChunkSection(5, new String[] {AIR}, null);
        Assertions.assertEquals((79 + 64) / 2 << 4 | 7, cells(new LitSection(air, lit(0, 7)), new LitSection(full, null))[0]);
        // Not in one that is farther up
        ChunkSection higher = new ChunkSection(6, new String[] {AIR}, null);
        Assertions.assertEquals(0, cells(new LitSection(full, null), new LitSection(higher, lit(0, 7)))[0]);
    }

    @Test
    void whatLiesUnderARoofStaysDark() {
        ChunkSection roof = new ChunkSection(6, new String[] {STONE}, null);
        Assertions.assertArrayEquals(new char[64], cells(new LitSection(floor(4, STONE, AIR), lit(256, 15)), new LitSection(roof, null)));
    }

    @Test
    void columnsBesideTheMapStayDark() {
        LitSection section = new LitSection(floor(4, STONE, AIR), lit(256 + 1, 15));
        Assertions.assertEquals(0, this.light.cells(List.of(section), (x, z) -> x != 1)[0]);
        Assertions.assertEquals(15, this.light.cells(List.of(section), (x, z) -> x == 1)[0] & 15);
    }
}
