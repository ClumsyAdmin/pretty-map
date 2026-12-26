package com.minecraftcitiesnetwork.prettymap.city;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** Lets a mark spread from cell to cell, a number of steps far, but not into cells that stop it. */
final class Spread {

    private int[] now = new int[1 << 16];
    private int[] next = new int[1 << 16];
    private int count;

    /**
     * Cells lie column by column, each from the bottom up, in a box.
     *
     * @param from the lowest cell of each column that has the mark already, as all cells above it do. Right below it
     *             must be a cell that stops the mark
     * @param below all cells lower than this have the mark already as well
     */
    void run(byte @NotNull [] cells, @NotNull Box box, int height, int @NotNull [] from, int @NotNull [] below, int mark,
             int stop, int steps) {
        this.count = 0;
        start(cells, box, height, from, below, mark, mark | stop);
        for (int step = 1; step < steps && this.count > 0; step++) {
            int left = this.count;
            int[] old = this.now;
            this.now = this.next;
            this.next = old;
            this.count = 0;
            for (int i = 0; i < left; i++) {
                around(cells, this.now[i], box, height, mark, mark | stop);
            }
        }
    }

    /** Only cells beside a marked part of the next column can pass the mark on. */
    private void start(byte @NotNull [] cells, @NotNull Box box, int height, int @NotNull [] from, int @NotNull [] below,
                       int mark, int block) {
        int size = box.wide();
        for (int z = 0; z < box.deep(); z++) {
            for (int x = 0; x < size; x++) {
                int column = z * size + x;
                if (x > 0) {
                    sideways(cells, height, from, below, column, column - 1, mark, block);
                }
                if (x < size - 1) {
                    sideways(cells, height, from, below, column, column + 1, mark, block);
                }
                if (z > 0) {
                    sideways(cells, height, from, below, column, column - size, mark, block);
                }
                if (z < box.deep() - 1) {
                    sideways(cells, height, from, below, column, column + size, mark, block);
                }
            }
        }
    }

    private void sideways(byte @NotNull [] cells, int height, int @NotNull [] from, int @NotNull [] below, int column,
                          int other, int mark, int block) {
        for (int y = below[other]; y < below[column]; y++) {
            visit(cells, other * height + y, mark, block);
        }
        for (int y = from[column]; y < from[other]; y++) {
            visit(cells, other * height + y, mark, block);
        }
    }

    private void around(byte @NotNull [] cells, int i, @NotNull Box box, int height, int mark, int block) {
        int size = box.wide();
        int column = i / height;
        int y = i - column * height;
        int x = column % size;
        if (x > 0) {
            visit(cells, i - height, mark, block);
        }
        if (x < size - 1) {
            visit(cells, i + height, mark, block);
        }
        if (column >= size) {
            visit(cells, i - size * height, mark, block);
        }
        if (column < size * (box.deep() - 1)) {
            visit(cells, i + size * height, mark, block);
        }
        if (y > 0) {
            visit(cells, i - 1, mark, block);
        }
        if (y < height - 1) {
            visit(cells, i + 1, mark, block);
        }
    }

    private void visit(byte @NotNull [] cells, int i, int mark, int block) {
        if ((cells[i] & block) != 0) {
            return;
        }
        cells[i] |= (byte) mark;
        if (this.count == this.next.length) {
            this.next = Arrays.copyOf(this.next, this.count * 2);
        }
        this.next[this.count++] = i;
    }
}
