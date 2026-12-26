package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.io.OutputStream;
import org.jetbrains.annotations.NotNull;

/**
 * What tops.gz holds: how high everything reaches at each spot, and then how high the ground around it is. Both are
 * halved to fit into a byte. As in {@link GroundLevel}, empty parts take no memory.
 */
final class GroundTops {

    private static final int BITS = 6;
    private static final int WIDE = 1 << BITS;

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
