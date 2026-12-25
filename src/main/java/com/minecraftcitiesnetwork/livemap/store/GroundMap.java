package com.minecraftcitiesnetwork.livemap.store;

import com.minecraftcitiesnetwork.livemap.city.Patch;
import com.minecraftcitiesnetwork.livemap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The whole land from far away: one height and one colour per 8 x 8 blocks, and coarser and coarser from there. It is
 * so small that it is kept in memory and drawn anew as a whole.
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
    private final short[] heights;
    private final int[] colours;

    /** The square from west and north, both multiples of {@link #STEP}, {@code steps} steps wide and long. */
    public GroundMap(@NotNull Path file, int west, int north, int steps) throws IOException {
        this.file = file;
        this.spotX = west / Patch.Ground.SPOT;
        this.spotZ = north / Patch.Ground.SPOT;
        this.size = steps * STEP / Patch.Ground.SPOT;
        this.heights = new short[this.size * this.size];
        this.colours = new int[this.size * this.size];
        if (Files.exists(file)) {
            ByteBuffer saved = ByteBuffer.wrap(Pack.unzip(Files.readAllBytes(file)));
            if (saved.remaining() == this.heights.length * 6) {
                saved.asShortBuffer().get(this.heights);
                saved.position(this.heights.length * 2).slice().asIntBuffer().get(this.colours);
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
        for (int z = 0; z * wide < ground.heights().length; z++) {
            int to = (north + z) * this.size + west;
            System.arraycopy(ground.heights(), z * wide, this.heights, to, wide);
            System.arraycopy(ground.colours(), z * wide, this.colours, to, wide);
        }
    }

    /** Draws everything anew, and returns the files that are different now. */
    public @NotNull List<PieceStore.Key> draw(@NotNull PieceStore store, @NotNull Path tops) throws IOException {
        List<PieceStore.Key> changed = new ArrayList<>();
        short[] height = this.heights;
        int[] colour = this.colours;
        int wide = this.size;
        for (int level = FIRST; level <= LAST; level++) {
            int across = wide / Piece.CELLS / 2;
            int fromX = this.spotX >> level - FIRST;
            int fromZ = this.spotZ >> level - FIRST;
            for (int i = 0; i < across * across; i++) {
                byte[][] parts = new byte[4][];
                for (int k = 0; k < 4; k++) {
                    parts[k] = piece(height, colour, wide, (i % across * 2 + (k & 1)) * Piece.CELLS,
                            (i / across * 2 + (k >> 1)) * Piece.CELLS);
                }
                PieceStore.Key key = new PieceStore.Key(level, fromX / Piece.CELLS / 2 + i % across,
                        fromZ / Piece.CELLS / 2 + i / across);
                if (store.put(key, parts)) {
                    changed.add(key);
                }
            }
            int[] smaller = halfColours(height, colour, wide);
            height = halfHeights(height, wide);
            colour = smaller;
            wide /= 2;
        }
        Pack.write(tops, Pack.zip(tops()));
        ByteBuffer all = ByteBuffer.allocate(this.heights.length * 6);
        all.asShortBuffer().put(this.heights);
        all.position(this.heights.length * 2).slice().asIntBuffer().put(this.colours);
        Pack.write(this.file, Pack.zip(all.array()));
        return changed;
    }

    private static byte @Nullable [] piece(short @NotNull [] heights, int @NotNull [] colours, int wide, int fromX, int fromZ) {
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
            int colour = colours[z * wide + x];
            out[i] = (byte) height;
            out[i + cells] = (byte) (height >> 8);
            out[i + 2 * cells] = (byte) (colour >> 16);
            out[i + 3 * cells] = (byte) (colour >> 8);
            out[i + 4 * cells] = (byte) colour;
            any |= i % WIDE > 0 && i % WIDE <= Piece.CELLS && i / WIDE > 0 && i / WIDE <= Piece.CELLS;
        }
        return any ? out : null;
    }

    private static short @NotNull [] halfHeights(short @NotNull [] heights, int wide) {
        int half = wide / 2;
        short[] out = new short[half * half];
        short[] four = new short[4];
        for (int i = 0; i < out.length; i++) {
            int at = i / half * 2 * wide + i % half * 2;
            four[0] = heights[at];
            four[1] = heights[at + 1];
            four[2] = heights[at + wide];
            four[3] = heights[at + wide + 1];
            Arrays.sort(four);
            out[i] = four[2];
        }
        return out;
    }

    private static int @NotNull [] halfColours(short @NotNull [] heights, int @NotNull [] colours, int wide) {
        int half = wide / 2;
        int[] out = new int[half * half];
        for (int i = 0; i < out.length; i++) {
            int at = i / half * 2 * wide + i % half * 2;
            int count = 0;
            int red = 0;
            int green = 0;
            int blue = 0;
            for (int k = 0; k < 4; k++) {
                int from = at + (k & 1) + (k >> 1) * wide;
                if (heights[from] != 0) {
                    count++;
                    red += colours[from] >> 16 & 255;
                    green += colours[from] >> 8 & 255;
                    blue += colours[from] & 255;
                }
            }
            out[i] = count == 0 ? 0 : red / count << 16 | green / count << 8 | blue / count;
        }
        return out;
    }

    /** How high everything reaches, and then how high the ground around it is. Both halved to fit into a byte. */
    private byte @NotNull [] tops() {
        int cells = this.size * this.size;
        byte[] out = new byte[cells * 2];
        int[] near = new int[TALLEST];
        for (int z = 0; z < this.size; z++) {
            Arrays.fill(near, 0);
            for (int x = -NEAR; x <= NEAR; x++) {
                count(near, x, z, 1);
            }
            for (int x = 0; x < this.size; x++) {
                int left = LOW;
                int height = 0;
                while (left - near[height] >= 0) {
                    left -= near[height++];
                }
                out[z * this.size + x] = (byte) (this.heights[z * this.size + x] / 2);
                out[cells + z * this.size + x] = (byte) (height / 2);
                count(near, x - NEAR, z, -1);
                count(near, x + NEAR + 1, z, 1);
            }
        }
        return out;
    }

    private void count(int @NotNull [] near, int x, int z, int by) {
        int column = Math.min(this.size - 1, Math.max(0, x));
        for (int k = z - NEAR; k <= z + NEAR; k++) {
            near[this.heights[Math.min(this.size - 1, Math.max(0, k)) * this.size + column]] += by;
        }
    }
}
