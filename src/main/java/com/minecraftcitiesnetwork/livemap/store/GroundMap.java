package com.minecraftcitiesnetwork.livemap.store;

import com.minecraftcitiesnetwork.livemap.city.Bounds;
import com.minecraftcitiesnetwork.livemap.city.Box;
import com.minecraftcitiesnetwork.livemap.city.Patch;
import com.minecraftcitiesnetwork.livemap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The whole land from far away: one height and one colour per 8 x 8 blocks, and coarser and coarser from there. It is
 * so small that it is kept in memory. Only the files around a change are written again.
 */
public final class GroundMap {

    private static final int FIRST = 3;
    private static final int LAST = 6;
    /** Files of the coarsest level are this wide, so the map starts and ends on multiples of it. */
    public static final int STEP = Piece.CELLS * 2 << LAST;
    private static final int WIDE = Piece.CELLS + 2;
    private static final int NEAR = 4;
    private static final int LOW = 8;
    private static final int TALLEST = 512;

    private final Path file;
    private final int spotX;
    private final int spotZ;
    private final int size;
    /** Heights and colours by level, the first of which has one spot per 8 x 8 blocks. */
    private final short[][] heights = new short[LAST - FIRST + 1][];
    private final int[][] colours = new int[LAST - FIRST + 1][];
    /** How high everything reaches, and then how high the ground around it is. Both halved to fit into a byte. */
    private final byte[] tops;
    /** Where the first level is different since the files were drawn. */
    private final List<Box> changed = new ArrayList<>();
    private boolean isSaved;
    /** Counts how often the heights became others. */
    private volatile int topsVersion;
    private volatile Packed packedTops;

    private record Packed(int version, byte @NotNull [] content) {
    }

    /**
     * What is different now.
     *
     * @param files the files to load again
     * @param tops  the place in tops.gz and the new number for each height that is another one now
     */
    public record Drawn(@NotNull List<PieceStore.Key> files, @NotNull List<int[]> tops) {
    }

    /** The square from west and north, both multiples of {@link #STEP}, {@code steps} steps wide and long. */
    public GroundMap(@NotNull Path file, int west, int north, int steps) throws IOException {
        this.file = file;
        this.spotX = west / Patch.Ground.SPOT;
        this.spotZ = north / Patch.Ground.SPOT;
        this.size = steps * STEP / Patch.Ground.SPOT;
        for (int i = 0, wide = this.size; i < this.heights.length; i++, wide /= 2) {
            this.heights[i] = new short[wide * wide];
            this.colours[i] = new int[wide * wide];
        }
        this.tops = new byte[this.size * this.size * 2];
        if (Files.exists(file)) {
            ByteBuffer saved = ByteBuffer.wrap(Pack.unzip(Files.readAllBytes(file)));
            if (saved.remaining() == this.heights[0].length * 6) {
                saved.asShortBuffer().get(this.heights[0]);
                saved.position(this.heights[0].length * 2).slice().asIntBuffer().get(this.colours[0]);
                Box all = new Box(0, 0, this.size, this.size);
                Box place = all;
                for (int i = 1; i < this.heights.length; i++) {
                    place = place.dividedBy(2);
                    halve(i, place);
                }
                findTops(all, new ArrayList<>());
                this.isSaved = true;
            }
        }
    }

    public int size() {
        return this.size;
    }

    public void put(int patchX, int patchZ, @NotNull Patch.Ground ground) {
        int wide = ground.wide();
        int west = patchX * Patch.Ground.SPOTS + ground.x() - this.spotX;
        int north = patchZ * Patch.Ground.SPOTS + ground.z() - this.spotZ;
        Bounds different = new Bounds();
        for (int i = 0; i < ground.heights().length; i++) {
            int x = west + i % wide;
            int z = north + i / wide;
            int to = z * this.size + x;
            if (this.heights[0][to] != ground.heights()[i] || this.colours[0][to] != ground.colours()[i]) {
                this.heights[0][to] = ground.heights()[i];
                this.colours[0][to] = ground.colours()[i];
                different.add(x, z);
            }
        }
        if (!different.isEmpty()) {
            this.changed.add(different.box());
            this.isSaved = false;
        }
    }

    /** Draws a patch again even if it did not change, as nobody knows what is in the files. */
    public void touch(int patchX, int patchZ) {
        this.changed.add(new Box(patchX * Patch.Ground.SPOTS - this.spotX, patchZ * Patch.Ground.SPOTS - this.spotZ,
                Patch.Ground.SPOTS, Patch.Ground.SPOTS));
    }

    public boolean isChanged() {
        return !this.changed.isEmpty();
    }

    /** Draws the files again that show something new. */
    public @NotNull Drawn draw(@NotNull PieceStore store) throws IOException {
        Drawn drawn = new Drawn(new ArrayList<>(), new ArrayList<>());
        List<Box> places = List.copyOf(this.changed);
        for (Box place : places) {
            findTops(place, drawn.tops);
        }
        for (int i = 0; i < this.heights.length; i++) {
            if (i > 0) {
                places = places.stream().map(place -> place.onMultiplesOf(2).dividedBy(2)).toList();
                for (Box place : places) {
                    halve(i, place);
                }
            }
            for (PieceStore.Key key : filesAround(i, places)) {
                ByteBuffer[] parts = new ByteBuffer[4];
                for (int k = 0; k < 4; k++) {
                    parts[k] = piece(i, (key.x() * 2 + (k & 1)) * Piece.CELLS - (this.spotX >> i),
                            (key.z() * 2 + (k >> 1)) * Piece.CELLS - (this.spotZ >> i));
                }
                if (store.put(key, parts)) {
                    drawn.files.add(key);
                }
            }
        }
        this.changed.clear();
        return drawn;
    }

    /** All files of a level that hold any of the places. Pieces have one more cell around them. */
    private @NotNull Set<PieceStore.Key> filesAround(int level, @NotNull List<Box> places) {
        Set<PieceStore.Key> keys = new LinkedHashSet<>();
        Box all = new Box(0, 0, this.size >> level, this.size >> level);
        for (Box place : places) {
            Box files = place.grow(1).in(all).onMultiplesOf(Piece.CELLS * 2).dividedBy(Piece.CELLS * 2);
            for (int i = 0; i < files.columns(); i++) {
                keys.add(new PieceStore.Key(FIRST + level,
                        (this.spotX >> level) / Piece.CELLS / 2 + files.x() + i % files.wide(),
                        (this.spotZ >> level) / Piece.CELLS / 2 + files.z() + i / files.wide()));
            }
        }
        return keys;
    }

    private @Nullable ByteBuffer piece(int level, int fromX, int fromZ) {
        short[] heights = this.heights[level];
        int wide = this.size >> level;
        int cells = WIDE * WIDE;
        byte[] out = new byte[cells * 5];
        boolean any = false;
        for (int i = 0; i < cells; i++) {
            int x = fromX + i % WIDE - 1;
            int z = fromZ + i / WIDE - 1;
            if (x < 0 || z < 0 || x >= wide || z >= wide || heights[z * wide + x] == 0) {
                continue;
            }
            int height = heights[z * wide + x];
            int colour = this.colours[level][z * wide + x];
            out[i] = (byte) height;
            out[i + cells] = (byte) (height >> 8);
            out[i + 2 * cells] = (byte) (colour >> 16);
            out[i + 3 * cells] = (byte) (colour >> 8);
            out[i + 4 * cells] = (byte) colour;
            any |= i % WIDE > 0 && i % WIDE <= Piece.CELLS && i / WIDE > 0 && i / WIDE <= Piece.CELLS;
        }
        return any ? ByteBuffer.wrap(out) : null;
    }

    /** Works out a place of a level from the one before, which has twice as many spots to a side. */
    private void halve(int level, @NotNull Box place) {
        short[] heights = this.heights[level - 1];
        int[] colours = this.colours[level - 1];
        int wide = this.size >> level - 1;
        short[] four = new short[4];
        for (int i = 0; i < place.columns(); i++) {
            int x = place.x() + i % place.wide();
            int z = place.z() + i / place.wide();
            int at = z * 2 * wide + x * 2;
            int count = 0;
            int red = 0;
            int green = 0;
            int blue = 0;
            for (int k = 0; k < 4; k++) {
                int from = at + (k & 1) + (k >> 1) * wide;
                four[k] = heights[from];
                if (heights[from] != 0) {
                    count++;
                    red += colours[from] >> 16 & 255;
                    green += colours[from] >> 8 & 255;
                    blue += colours[from] & 255;
                }
            }
            Arrays.sort(four);
            this.heights[level][z * wide / 2 + x] = four[2];
            this.colours[level][z * wide / 2 + x] = count == 0 ? 0 : red / count << 16 | green / count << 8 | blue / count;
        }
    }

    /** Looks at the heights around a place again, and notes where they are others. */
    private void findTops(@NotNull Box changed, @NotNull List<int[]> different) {
        Box place = changed.grow(NEAR).in(new Box(0, 0, this.size, this.size));
        int cells = this.size * this.size;
        int[] near = new int[TALLEST];
        boolean isOther = false;
        for (int z = place.z(); z < place.endZ(); z++) {
            Arrays.fill(near, 0);
            for (int x = -NEAR; x <= NEAR; x++) {
                count(near, place.x() + x, z, 1);
            }
            for (int x = place.x(); x < place.endX(); x++) {
                int left = LOW;
                int height = 0;
                while (left - near[height] >= 0) {
                    left -= near[height++];
                }
                int at = z * this.size + x;
                isOther |= setTop(at, (byte) (this.heights[0][at] / 2), different);
                isOther |= setTop(cells + at, (byte) (height / 2), different);
                count(near, x - NEAR, z, -1);
                count(near, x + NEAR + 1, z, 1);
            }
        }
        if (isOther) {
            this.topsVersion++;
        }
    }

    private boolean setTop(int at, byte height, @NotNull List<int[]> different) {
        if (this.tops[at] == height) {
            return false;
        }
        this.tops[at] = height;
        different.add(new int[] {at, height & 255});
        return true;
    }

    private void count(int @NotNull [] near, int x, int z, int by) {
        int column = Math.min(this.size - 1, Math.max(0, x));
        for (int k = z - NEAR; k <= z + NEAR; k++) {
            near[this.heights[0][Math.min(this.size - 1, Math.max(0, k)) * this.size + column]] += by;
        }
    }

    /** The file tops.gz as it is now. Any thread may ask. */
    public byte @NotNull [] tops() throws IOException {
        int version = this.topsVersion;
        Packed packed = this.packedTops;
        if (packed == null || packed.version != version) {
            packed = new Packed(version, Pack.zip(this.tops));
            this.packedTops = packed;
        }
        return packed.content;
    }

    /** Writes everything down for the next start. */
    public void save(@NotNull Path topsFile) throws IOException {
        if (this.isSaved) {
            return;
        }
        Pack.write(topsFile, tops());
        ByteBuffer all = ByteBuffer.allocate(this.heights[0].length * 6);
        all.asShortBuffer().put(this.heights[0]);
        all.position(this.heights[0].length * 2).slice().asIntBuffer().put(this.colours[0]);
        Pack.write(this.file, Pack.zip(all.array()));
        this.isSaved = true;
    }
}
