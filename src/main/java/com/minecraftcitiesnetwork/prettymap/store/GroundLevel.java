package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;

/**
 * One height and one colour per spot of a square. Only the parts of the square where there is something take memory: a
 * small world lies somewhere in a square that is made for far larger ones.
 */
final class GroundLevel {

    private static final int BITS = 6;
    private static final int WIDE = 1 << BITS;
    private static final int FLOATING = Integer.BYTES + Long.BYTES;

    private final int size;
    private final int tiles;
    private final short[][] heights;
    private final int[][] colours;
    /** What floats above a spot, by row and column. Few spots have any. */
    private final Map<Integer, Long> floating = new TreeMap<>();

    /** @param size how many spots wide and long, a multiple of 64 */
    GroundLevel(int size) {
        this.size = size;
        this.tiles = size >> BITS;
        this.heights = new short[this.tiles * this.tiles][];
        this.colours = new int[this.tiles * this.tiles][];
    }

    int size() {
        return this.size;
    }

    /** 0 where there is nothing. */
    int height(int x, int z) {
        short[] tile = this.heights[tile(x, z)];
        return tile == null ? 0 : tile[spot(x, z)];
    }

    int colour(int x, int z) {
        int[] tile = this.colours[tile(x, z)];
        return tile == null ? 0 : tile[spot(x, z)];
    }

    /** As {@link com.minecraftcitiesnetwork.prettymap.city.Floating} packs it, or 0. */
    long floating(int x, int z) {
        return this.floating.isEmpty() ? 0 : this.floating.getOrDefault(z * this.size + x, 0L);
    }

    /** Returns whether something else floated there before. */
    boolean setFloating(int x, int z, long floating) {
        if (floating == 0) {
            return !this.floating.isEmpty() && this.floating.remove(z * this.size + x) != null;
        }
        Long before = this.floating.put(z * this.size + x, floating);
        return before == null || before != floating;
    }

    /** Returns whether the spot was different before. */
    boolean set(int x, int z, int height, int colour) {
        if (height(x, z) == height && colour(x, z) == colour) {
            return false;
        }
        int tile = tile(x, z);
        if (this.heights[tile] == null) {
            this.heights[tile] = new short[WIDE * WIDE];
            this.colours[tile] = new int[WIDE * WIDE];
        }
        this.heights[tile][spot(x, z)] = (short) height;
        this.colours[tile][spot(x, z)] = colour;
        return true;
    }

    /** Writes all heights, row by row, then all colours, and then what floats. */
    void writeTo(@NotNull OutputStream out) throws IOException {
        ByteBuffer row = ByteBuffer.allocate(this.size * Integer.BYTES);
        for (int z = 0; z < this.size; z++) {
            row.clear();
            for (int x = 0; x < this.size; x++) {
                row.putShort((short) height(x, z));
            }
            out.write(row.array(), 0, row.position());
        }
        for (int z = 0; z < this.size; z++) {
            row.clear();
            for (int x = 0; x < this.size; x++) {
                row.putInt(colour(x, z));
            }
            out.write(row.array(), 0, row.position());
        }
        writeFloating(out);
    }

    private void writeFloating(@NotNull OutputStream out) throws IOException {
        ByteBuffer all = ByteBuffer.allocate(Integer.BYTES + this.floating.size() * FLOATING);
        all.putInt(this.floating.size());
        this.floating.forEach((spot, floating) -> all.putInt(spot).putLong(floating));
        out.write(all.array());
    }

    /** Older files end before it. */
    private boolean readFloating(@NotNull InputStream in) throws IOException {
        byte[] count = in.readNBytes(Integer.BYTES);
        if (count.length < Integer.BYTES) {
            return count.length == 0;
        }
        int left = ByteBuffer.wrap(count).getInt();
        // Another number means that this is the file of a larger map
        if (left < 0 || left > this.size * this.size) {
            return false;
        }
        for (; left > 0; left--) {
            byte[] one = in.readNBytes(FLOATING);
            if (one.length < FLOATING) {
                return false;
            }
            this.floating.put(ByteBuffer.wrap(one).getInt(), ByteBuffer.wrap(one).getLong(Integer.BYTES));
        }
        return in.read() < 0;
    }

    /** Returns whether it was one of this size. Otherwise some spots may be filled in all the same. */
    boolean readFrom(@NotNull InputStream in) throws IOException {
        ByteBuffer row = ByteBuffer.allocate(this.size * Integer.BYTES);
        for (int z = 0; z < this.size; z++) {
            if (in.readNBytes(row.array(), 0, this.size * Short.BYTES) < this.size * Short.BYTES) {
                return false;
            }
            for (int x = 0; x < this.size; x++) {
                set(x, z, row.getShort(x * Short.BYTES), 0);
            }
        }
        for (int z = 0; z < this.size; z++) {
            if (in.readNBytes(row.array(), 0, this.size * Integer.BYTES) < this.size * Integer.BYTES) {
                return false;
            }
            for (int x = 0; x < this.size; x++) {
                set(x, z, height(x, z), row.getInt(x * Integer.BYTES));
            }
        }
        return readFloating(in);
    }

    private int tile(int x, int z) {
        return (z >> BITS) * this.tiles + (x >> BITS);
    }

    private static int spot(int x, int z) {
        return (z & WIDE - 1) << BITS | x & WIDE - 1;
    }
}
