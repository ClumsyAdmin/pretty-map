package com.minecraftcitiesnetwork.livemap.city;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Writes pieces down column by column, as runs of equal cells. {@code docs/map-format.md} describes the result. Keeps
 * its memory between pieces, so use one per thread.
 */
final class PieceWriter {

    static final int COLUMNS = Piece.WIDE * Piece.WIDE;
    private static final int HEAD = 6;

    /** One more than the place of each kind of cell in the list of kinds; 0 for those that are not in it. */
    private final char[] placeOf = new char[1 << 16];
    private final char[] runs = new char[COLUMNS];
    private char[] kinds = new char[256];
    private char[] lengths = new char[1 << 14];
    private char[] places = new char[1 << 14];
    private int kindCount;
    private int lengthCount;
    private int placeCount;

    /**
     * Cuts a piece out of a box of cells that lie column by column, each from the bottom up. Null when there is
     * nothing in it.
     *
     * @param bottom how high the lowest cell of the box lies
     */
    byte @Nullable [] write(char @NotNull [] cells, int wide, int height, int fromX, int fromZ, int bottom) {
        int low = height;
        int high = -1;
        for (int i = 0; i < COLUMNS; i++) {
            int column = column(i, wide, fromX, fromZ) * height;
            int y = 0;
            while (y < low && !isSomething(cells[column + y])) {
                y++;
            }
            low = Math.min(low, y);
            y = height - 1;
            while (y > high && !isSomething(cells[column + y])) {
                y--;
            }
            high = Math.max(high, y);
        }
        if (high < 0) {
            return null;
        }
        low = Math.max(0, low - 1);
        int layers = Math.min(height, high + 2) - low;
        this.kindCount = 0;
        this.lengthCount = 0;
        this.placeCount = 0;
        for (int i = 0; i < COLUMNS; i++) {
            int from = column(i, wide, fromX, fromZ) * height + low;
            this.runs[i] = (char) cut(cells, from, from + layers);
        }
        for (int i = 0; i < this.kindCount; i++) {
            this.placeOf[this.kinds[i]] = 0;
        }
        return finish(low + bottom, layers);
    }

    private static int column(int i, int wide, int fromX, int fromZ) {
        return (fromZ + i / Piece.WIDE) * wide + fromX + i % Piece.WIDE;
    }

    private static boolean isSomething(int cell) {
        return cell != 0 && cell < Looks.ROOM;
    }

    /** Notes the runs of one column, and returns how many there are. */
    private int cut(char @NotNull [] cells, int from, int to) {
        int count = 0;
        int start = from;
        while (start < to) {
            char kind = cells[start];
            int end = start + 1;
            while (end < to && cells[end] == kind) {
                end++;
            }
            if (this.placeCount == this.places.length) {
                this.places = Arrays.copyOf(this.places, this.placeCount * 2);
                this.lengths = Arrays.copyOf(this.lengths, this.placeCount * 2);
            }
            this.places[this.placeCount++] = (char) placeOf(kind);
            if (end < to) {
                this.lengths[this.lengthCount++] = (char) (end - start);
            }
            count++;
            start = end;
        }
        return count;
    }

    private int placeOf(char kind) {
        if (this.placeOf[kind] == 0) {
            if (this.kindCount == this.kinds.length) {
                this.kinds = Arrays.copyOf(this.kinds, this.kindCount * 2);
            }
            this.kinds[this.kindCount++] = kind;
            this.placeOf[kind] = (char) this.kindCount;
        }
        return this.placeOf[kind] - 1;
    }

    private byte @NotNull [] finish(int lowest, int layers) {
        byte[] out = new byte[HEAD + 2 * (COLUMNS + this.kindCount + this.lengthCount + this.placeCount)];
        char[] head = {(char) lowest, (char) layers, (char) this.kindCount};
        for (int i = 0; i < head.length; i++) {
            out[2 * i] = (byte) head[i];
            out[2 * i + 1] = (byte) (head[i] >> 8);
        }
        int at = add(out, HEAD, this.kinds, this.kindCount);
        at = add(out, at, this.runs, COLUMNS);
        at = add(out, at, this.lengths, this.lengthCount);
        add(out, at, this.places, this.placeCount);
        return out;
    }

    /** First all low bytes, then all high bytes: that packs better than pairs. */
    private static int add(byte @NotNull [] out, int at, char @NotNull [] numbers, int count) {
        for (int i = 0; i < count; i++) {
            out[at + i] = (byte) numbers[i];
            out[at + count + i] = (byte) (numbers[i] >> 8);
        }
        return at + 2 * count;
    }
}
