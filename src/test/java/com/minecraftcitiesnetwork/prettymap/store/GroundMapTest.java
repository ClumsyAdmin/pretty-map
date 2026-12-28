package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.api.Heights;
import com.minecraftcitiesnetwork.prettymap.city.Floating;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
        ground.save();
        byte[] tops = tops(ground);
        int size = ground.size();
        Assertions.assertEquals(size * size * 2, tops.length);
        int spot = size / 2 * size + size / 2 - Patch.Ground.SPOTS;
        Assertions.assertEquals(HIGH / 2, tops[spot]);
        Assertions.assertEquals(0, tops[spot - 1], "beside the land");
        Assertions.assertEquals(HIGH / 2, tops[size * size + spot + 8 * size + 8], "the ground around it");

        GroundMap again = open(2);
        Assertions.assertArrayEquals(tops, tops(again));
        again.touch(-1, 0);
        Assertions.assertTrue(again.draw(store).files().isEmpty(), "the same files");
    }

    @Test
    void theSmallFilesSayTheSameAsTheLargeOne() throws IOException {
        GroundMap ground = open(2);
        ground.put(-1, 0, land());
        ground.draw(new PieceStore(this.folder));
        byte[] tops = tops(ground);
        byte[] rough = Pack.unzip(ground.rough());
        int size = ground.size();
        int wide = size / 8;
        Assertions.assertEquals(wide * wide * 2, rough.length);
        byte[] expected = new byte[rough.length];
        Arrays.fill(expected, wide * wide, expected.length, (byte) 255);
        for (int i = 0; i < tops.length; i++) {
            int plane = i / (size * size);
            int at = (plane * wide + i / size % size / 8) * wide + i % size / 8;
            expected[at] = (byte) (plane == 0 ? Math.max(expected[at] & 255, tops[i] & 255)
                    : Math.min(expected[at] & 255, tops[i] & 255));
        }
        Assertions.assertArrayEquals(expected, rough);

        byte[] both = Pack.unzip(ground.topsAt(List.of(new GroundMap.Place(size / 128, 0), new GroundMap.Place(-1, 0))));
        Assertions.assertEquals(2 * 2 * 64 * 64, both.length);
        int corner = size / 2 * size + size / 2 - 64;
        for (int i = 0; i < 64 * 64; i++) {
            int spot = corner + i / 64 * size + i % 64;
            Assertions.assertEquals(0, both[i], "beside the map");
            Assertions.assertEquals(tops[spot], both[2 * 64 * 64 + i]);
            Assertions.assertEquals(tops[size * size + spot], both[3 * 64 * 64 + i]);
        }
    }

    @Test
    void whatFloatsIsThereAgainAfterAStart() throws IOException {
        GroundMap ground = open(2);
        Patch.Ground land = land();
        land.floating()[0] = Floating.of(200, 190, 0xffffff);
        land.floating()[1] = Floating.of(210, 180, 0xffffff);
        ground.put(0, 0, land);
        PieceStore store = new PieceStore(this.folder);
        ground.draw(store);
        ground.save();
        GroundMap again = open(2);
        byte[] tops = tops(again);
        int spot = again.size() / 2 * again.size() + again.size() / 2;
        Assertions.assertEquals(200 / 2, tops[spot]);
        Assertions.assertEquals(210 / 2, tops[spot + 1] & 255);
        Assertions.assertEquals(HIGH / 2, tops[spot + 2]);
        Assertions.assertArrayEquals(tops(ground), tops);
        again.touch(0, 0);
        Assertions.assertTrue(again.draw(store).files().isEmpty(), "the same files");
        again.put(0, 0, land());
        Assertions.assertFalse(again.draw(store).files().isEmpty(), "it is gone");
    }

    @Test
    void aHeightIsWhatTheMapShowsThere() throws IOException {
        GroundMap ground = open(2);
        Assertions.assertNull(ground.heightsAt(8, 8), "nothing is drawn yet");
        Patch.Ground land = land();
        land.heights()[0] = 91;
        land.heights()[10 * Patch.Ground.SPOTS + 10] = 141;
        land.floating()[1] = Floating.of(200, 190, 0xffffff);
        ground.put(0, 0, land);
        ground.draw(new PieceStore(this.folder));
        ground.save();
        for (GroundMap each : List.of(ground, open(2))) {
            Assertions.assertEquals(new Heights(HIGH - 64, 140 - 64), each.heightsAt(80, 87), "a house");
            Assertions.assertEquals(new Heights(HIGH - 64, HIGH - 64), each.heightsAt(88, 87), "beside it");
            // Most of what is around these is not drawn
            Assertions.assertEquals(new Heights(90 - 64, 90 - 64), each.heightsAt(7, 0), "a pit at the edge");
            Assertions.assertEquals(new Heights(HIGH - 64, 200 - 64), each.heightsAt(8, 0), "under a plane at the edge");
            Assertions.assertNull(each.heightsAt(-1, 0), "beside the land");
            for (int far : new int[] {Integer.MIN_VALUE, Integer.MAX_VALUE, -GroundMap.STEP - 1, GroundMap.STEP}) {
                Assertions.assertNull(each.heightsAt(far, 0));
                Assertions.assertNull(each.heightsAt(0, far));
            }
        }
    }

    @Test
    void theFileOfAnotherAreaIsLeftAlone() throws IOException {
        GroundMap ground = open(2);
        ground.put(0, 0, land());
        ground.save();
        for (byte top : tops(open(4))) {
            Assertions.assertEquals(0, top);
        }
    }

    @Test
    void newLandNamesThePlacesInWhichItLies() throws IOException {
        GroundMap ground = open(2);
        ground.put(-1, 0, land());
        List<GroundMap.Place> places = ground.placesOf(ground.draw(new PieceStore(this.folder)).tops());
        // A patch is as wide as a place, and what lies around it is ground for the heights close to it
        Assertions.assertTrue(places.contains(new GroundMap.Place(-1, 0)), places.toString());
        for (int z = -2; z <= 2; z++) {
            for (int x = -3; x <= 2; x++) {
                GroundMap.Place place = new GroundMap.Place(x, z);
                boolean isOther = !Arrays.equals(new byte[2 * 64 * 64], Pack.unzip(ground.topsAt(List.of(place))));
                Assertions.assertEquals(isOther, places.contains(place), place.toString());
            }
        }
        Assertions.assertEquals(places.size(), Set.copyOf(places).size(), "each once");
    }

    @Test
    void manyWhoAskForRoughHeightsAtOnceGetTheSame() throws Exception {
        GroundMap ground = open(2);
        ground.put(0, 0, land());
        ground.draw(new PieceStore(this.folder));
        try (ExecutorService threads = Executors.newFixedThreadPool(8)) {
            List<Callable<byte[]>> all = Collections.nCopies(50, ground::rough);
            Set<byte[]> different = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Future<byte[]> one : threads.invokeAll(all)) {
                different.add(one.get());
            }
            Assertions.assertEquals(1, different.size(), "packed once");
        }
    }

    /** The exact heights of all places, row by row: first the roofs, then the ground. */
    private static byte[] tops(GroundMap ground) throws IOException {
        int size = ground.size();
        int wide = size / 64;
        byte[] all = new byte[size * size * 2];
        for (int i = 0; i < wide * wide; i++) {
            GroundMap.Place place = new GroundMap.Place(i % wide - wide / 2, i / wide - wide / 2);
            byte[] tile = Pack.unzip(ground.topsAt(List.of(place)));
            for (int row = 0; row < 128; row++) {
                System.arraycopy(tile, row * 64, all, (row / 64 * size + i / wide * 64 + row % 64) * size + i % wide * 64, 64);
            }
        }
        return all;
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
        return new Patch.Ground(0, 0, Patch.Ground.SPOTS, heights, colours, new long[heights.length]);
    }
}
