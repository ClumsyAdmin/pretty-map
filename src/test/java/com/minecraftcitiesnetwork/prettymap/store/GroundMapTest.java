package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Patch;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GroundMapTest {

    private static final int HIGH = 100;

    @TempDir
    private Path folder;

    @Test
    void aSmallWorldInALargeSquareIsTheSameAfterAStart() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        GroundMap ground = open(2);
        ground.put(-1, 0, land());
        Assertions.assertFalse(ground.draw(store).files().isEmpty());
        ground.save(this.folder.resolve("tops.gz"));
        byte[] tops = Pack.unzip(ground.tops());
        int size = ground.size();
        Assertions.assertEquals(size * size * 2, tops.length);
        int spot = size / 2 * size + size / 2 - Patch.Ground.SPOTS;
        Assertions.assertEquals(HIGH / 2, tops[spot]);
        Assertions.assertEquals(0, tops[spot - 1], "beside the land");
        Assertions.assertEquals(HIGH / 2, tops[size * size + spot + 8 * size + 8], "the ground around it");

        GroundMap again = open(2);
        Assertions.assertArrayEquals(tops, Pack.unzip(again.tops()));
        again.touch(-1, 0);
        Assertions.assertTrue(again.draw(store).files().isEmpty(), "the same files");
    }

    @Test
    void theFileOfAnotherAreaIsLeftAlone() throws IOException {
        GroundMap ground = open(2);
        ground.put(0, 0, land());
        ground.save(this.folder.resolve("tops.gz"));
        for (byte top : Pack.unzip(open(4).tops())) {
            Assertions.assertEquals(0, top);
        }
    }

    private GroundMap open(int steps) throws IOException {
        return new GroundMap(this.folder.resolve("ground.gz"), -steps / 2 * GroundMap.STEP,
                -steps / 2 * GroundMap.STEP, steps);
    }

    private static Patch.Ground land() {
        short[] heights = new short[Patch.Ground.SPOTS * Patch.Ground.SPOTS];
        int[] colours = new int[heights.length];
        Arrays.fill(heights, (short) HIGH);
        Arrays.fill(colours, 0x336699);
        return new Patch.Ground(0, 0, Patch.Ground.SPOTS, heights, colours);
    }
}
