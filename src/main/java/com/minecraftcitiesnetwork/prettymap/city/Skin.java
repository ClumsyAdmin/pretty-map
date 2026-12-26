package com.minecraftcitiesnetwork.prettymap.city;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The colour of the highest block of every column of a patch. Cells of 2 and 4 blocks wear it on top, so that streets and
 * roofs look as sharp from afar as if they were made of blocks.
 */
final class Skin {

    /** So many colours lie along each side of what one piece wears. */
    static final int WIDE = 128;

    /** Column by column, west to east and then north to south: five bits each of red, green and blue, plus 1. 0: nothing. */
    private final char[] colours = new char[Patch.SIZE * Patch.SIZE];
    private final char[] part = new char[WIDE * WIDE];
    private Bounds changed = new Bounds();

    /** @param x and z count from the first column of the patch. Whatever lies outside it is left out */
    void put(int x, int z, int colour) {
        if (x < 0 || z < 0 || x >= Patch.SIZE || z >= Patch.SIZE || this.colours[z * Patch.SIZE + x] == colour) {
            return;
        }
        this.colours[z * Patch.SIZE + x] = (char) colour;
        this.changed.add(x, z);
    }

    /** The box around all columns that have another colour than when this was asked before. Null: there are none. */
    @Nullable Box takeChanged() {
        Bounds last = this.changed;
        this.changed = new Bounds();
        return last.isEmpty() ? null : last.box();
    }

    /**
     * What a piece wears. Only good until the next call.
     *
     * @param level 1: every colour counts for one block. 2: for 2 x 2 blocks
     * @param x     and z say which piece of the patch it is
     */
    char @NotNull [] of(int level, int x, int z) {
        for (int i = 0; i < this.part.length; i++) {
            int column = i % WIDE;
            int row = i / WIDE;
            this.part[i] = level == 1 ? this.colours[(z * WIDE + row) * Patch.SIZE + x * WIDE + column]
                    : mean((row * Patch.SIZE + column) * 2);
        }
        return this.part;
    }

    private char mean(int at) {
        int red = 0;
        int green = 0;
        int blue = 0;
        int count = 0;
        for (int i = 0; i < 4; i++) {
            int colour = this.colours[at + (i >> 1) * Patch.SIZE + (i & 1)] - 1;
            if (colour >= 0) {
                red += square(colour >> 10);
                green += square(colour >> 5 & 31);
                blue += square(colour & 31);
                count++;
            }
        }
        return count == 0 ? 0 : (char) (1 + (root(red, count) << 10 | root(green, count) << 5 | root(blue, count)));
    }

    private static int square(int part) {
        return part * part;
    }

    private static int root(int sum, int count) {
        return (int) Math.round(Math.sqrt((double) sum / count));
    }

    static int bytes() {
        return (Patch.SIZE * Patch.SIZE + WIDE * WIDE) * 2;
    }
}
