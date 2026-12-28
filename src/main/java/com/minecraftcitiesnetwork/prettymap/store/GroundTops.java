package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import org.jetbrains.annotations.NotNull;

/**
 * What tops.gz holds, and rough.gz and the files in tops/ parts of: how high everything reaches at each spot, and then
 * how high the ground around it is. Both are
 * halved to fit into a byte. As in {@link GroundLevel}, empty parts take no memory.
 */
final class GroundTops {

    private static final int BITS = 6;
    static final int WIDE = 1 << BITS;
    private static final int ROUGH = 8;

    private final int size;
    private final int tiles;
    private final byte[][] highest;
    private final byte[][] ground;

    GroundTops(int size) {
        this.size = size;
        this.tiles = size >> BITS;
        this.highest = new byte[this.tiles * this.tiles][];
        this.ground = new byte[this.tiles * this.tiles][];
    }

    /** Returns whether it was another one before. */
    boolean setHighest(int x, int z, int height) {
        return set(this.highest, x, z, (byte) (height / 2));
    }

    /** Returns whether it was another one before. */
    boolean setGround(int x, int z, int height) {
        return set(this.ground, x, z, (byte) (height / 2));
    }

    private boolean set(byte @NotNull [][] layer, int x, int z, byte height) {
        int at = (z >> BITS) * this.tiles + (x >> BITS);
        int spot = (z & WIDE - 1) << BITS | x & WIDE - 1;
        if ((layer[at] == null ? 0 : layer[at][spot]) == height) {
            return false;
        }
        if (layer[at] == null) {
            layer[at] = new byte[WIDE * WIDE];
        }
        layer[at][spot] = height;
        return true;
    }

    /** For each 8 x 8 spots the highest of all, and then the lowest ground. */
    void writeRoughTo(@NotNull OutputStream out) throws IOException {
        int wide = this.size / ROUGH;
        byte[] rough = new byte[wide * wide * 2];
        for (int i = 0; i < wide * wide; i++) {
            int x = i % wide * ROUGH;
            int z = i / wide * ROUGH;
            int highest = 0;
            int lowest = 255;
            for (int k = 0; k < ROUGH * ROUGH; k++) {
                highest = Math.max(highest, get(this.highest, x + k % ROUGH, z + k / ROUGH));
                lowest = Math.min(lowest, get(this.ground, x + k % ROUGH, z + k / ROUGH));
            }
            rough[i] = (byte) highest;
            rough[wide * wide + i] = (byte) lowest;
        }
        out.write(rough);
    }

    /** Half of how high everything reaches at a spot, and 0 where there is nothing or no map. */
    int highestAt(int x, int z) {
        return x >= 0 && z >= 0 && x < this.size && z < this.size ? get(this.highest, x, z) : 0;
    }

    /** Half of how high the ground around a spot of the map is. */
    int groundAt(int x, int z) {
        return get(this.ground, x, z);
    }

    private int get(byte @NotNull [][] layer, int x, int z) {
        byte[] tile = layer[(z >> BITS) * this.tiles + (x >> BITS)];
        return tile == null ? 0 : tile[(z & WIDE - 1) << BITS | x & WIDE - 1] & 255;
    }

    /** Appends both heights of 64 x 64 spots. Where there is no map, all of them are 0. */
    void writeTile(int x, int z, @NotNull ByteBuffer out) {
        boolean isOnMap = x >= 0 && z >= 0 && x < this.tiles && z < this.tiles;
        for (byte[][] layer : new byte[][][] {this.highest, this.ground}) {
            byte[] tile = isOnMap ? layer[z * this.tiles + x] : null;
            out.put(tile == null ? new byte[WIDE * WIDE] : tile);
        }
    }

    void writeTo(@NotNull OutputStream out) throws IOException {
        byte[] nothing = new byte[WIDE];
        for (byte[][] layer : new byte[][][] {this.highest, this.ground}) {
            for (int z = 0; z < this.size; z++) {
                for (int i = 0; i < this.tiles; i++) {
                    byte[] tile = layer[(z >> BITS) * this.tiles + i];
                    out.write(tile == null ? nothing : tile, tile == null ? 0 : (z & WIDE - 1) << BITS, WIDE);
                }
            }
        }
    }
}
