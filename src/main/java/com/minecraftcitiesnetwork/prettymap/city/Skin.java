package com.minecraftcitiesnetwork.prettymap.city;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The colour of the highest block of every column of a patch, and how high it is. Whatever is not made of real blocks wears
 * it on top, so that streets and roofs look as sharp from afar as if it were.
 */
final class Skin {

    /** Beside the patch so many more columns to the east and south, which tell how light it is at the edge. */
    private static final int MORE = 2;
    private static final int ALL = Patch.SIZE + MORE;
    /** How much lighter it is where the ground falls off to the south, and to the east. Darker where it rises. */
    private static final float SOUTH = .2f;
    private static final float EAST = .12f;
    /** A step of so many blocks makes all of that difference. */
    private static final float STEP = 3;

    /** Column by column, west to east and then north to south, as in a {@link Picture}. */
    private final char[] colours = new char[Patch.SIZE * Patch.SIZE];
    private final char[] heights = new char[ALL * ALL];
    private final char[] part = new char[Picture.SIZE];
    private Bounds changed = new Bounds();

    /**
     * @param x      and z count from the first column of the patch. Whatever lies too far outside is left out
     * @param height one more than the layer of that block, or 0 when there is none
     */
    void put(int x, int z, int colour, int height) {
        if (x < 0 || z < 0 || x >= ALL || z >= ALL) {
            return;
        }
        if (this.heights[z * ALL + x] != height) {
            this.heights[z * ALL + x] = (char) height;
            for (int i = 0; i < 4; i++) {
                change(x - (i & 1) * MORE, z - (i >> 1) * MORE);
            }
        }
        if (x < Patch.SIZE && z < Patch.SIZE && this.colours[z * Patch.SIZE + x] != colour) {
            this.colours[z * Patch.SIZE + x] = (char) colour;
            change(x, z);
        }
    }

    private void change(int x, int z) {
        if (x >= 0 && z >= 0 && x < Patch.SIZE && z < Patch.SIZE) {
            this.changed.add(x, z);
        }
    }

    /** The box around all columns that look different than when this was asked before. Null: there are none. */
    @Nullable Box takeChanged() {
        Bounds last = this.changed;
        this.changed = new Bounds();
        return last.isEmpty() ? null : last.box();
    }

    /**
     * What a piece of level 1 wears: a colour for every block. Only good until the next call.
     *
     * @param x and z say which piece of the patch it is
     */
    char @NotNull [] of(int x, int z) {
        for (int row = 0; row < Picture.WIDE; row++) {
            System.arraycopy(this.colours, (z * Picture.WIDE + row) * Patch.SIZE + x * Picture.WIDE, this.part,
                    row * Picture.WIDE, Picture.WIDE);
        }
        return this.part;
    }

    /** The whole patch from afar, with a colour for every 2 x 2 blocks, or null when it is empty. Only good until the next call. */
    char @Nullable [] fromAfar() {
        int[] four = new int[4];
        boolean isEmpty = true;
        for (int i = 0; i < Picture.SIZE; i++) {
            int x = i % Picture.WIDE * 2;
            int z = i / Picture.WIDE * 2;
            for (int k = 0; k < 4; k++) {
                four[k] = this.colours[(z + (k >> 1)) * Patch.SIZE + x + (k & 1)];
            }
            this.part[i] = Picture.mix(four, light(x, z));
            isEmpty &= this.part[i] == 0;
        }
        return isEmpty ? null : this.part;
    }

    /** From afar nothing but this tells hills from plains, as there are no walls and no shade. */
    private float light(int x, int z) {
        int height = height(x, z);
        return 1 + SOUTH * slope(height, height(x, z + MORE)) + EAST * slope(height, height(x + MORE, z));
    }

    /** From -1 to 1. Where nothing is beside it, it counts as flat. */
    private static float slope(int height, int beside) {
        return beside == 0 ? 0 : Math.clamp((height - beside) / STEP, -1, 1);
    }

    private int height(int x, int z) {
        int at = z * ALL + x;
        return Math.max(Math.max(this.heights[at], this.heights[at + 1]),
                Math.max(this.heights[at + ALL], this.heights[at + ALL + 1]));
    }

    static int bytes() {
        return (Patch.SIZE * Patch.SIZE + ALL * ALL + Picture.SIZE) * 2;
    }
}
