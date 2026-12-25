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
     * Cuts a piece out. Null when there is nothing in it.
     *
     * @param fromX  the column it starts at, which is one more than belongs to it
     * @param bottom the lowest layer there is
     */
    byte @Nullable [] write(@NotNull Columns columns, int fromX, int fromZ, int bottom) {
        int low = Columns.NOTHING;
        int high = -1;
        for (int i = 0; i < COLUMNS; i++) {
            int x = fromX + i % Piece.WIDE;
            int z = fromZ + i / Piece.WIDE;
            Columns.Tile tile = columns.tile(x, z);
            int column = Columns.Tile.column(x, z);
            int start = tile.starts()[column];
            char[] runs = tile.runs();
            int run = tile.starts()[column + 1] - 2;
            while (run >= start && !Columns.isSomething(runs[run])) {
                run -= 2;
            }
            if (run < start) {
                continue;
            }
            high = Math.max(high, runs[run + 1] - 1);
            run = start;
            while (!Columns.isSomething(runs[run])) {
                run += 2;
            }
            low = Math.min(low, run == start ? 0 : runs[run - 1]);
        }
        if (high < 0) {
            return null;
        }
        low = Math.max(bottom, low - 1);
        int layers = Math.min(PatchBuilder.TALLEST, high + 2) - low;
        this.kindCount = 0;
        this.lengthCount = 0;
        this.placeCount = 0;
        for (int i = 0; i < COLUMNS; i++) {
            int x = fromX + i % Piece.WIDE;
            int z = fromZ + i / Piece.WIDE;
            this.runs[i] = (char) cut(columns.tile(x, z), Columns.Tile.column(x, z), low, low + layers);
        }
        for (int i = 0; i < this.kindCount; i++) {
            this.placeOf[this.kinds[i]] = 0;
        }
        return finish(low, layers);
    }

    /** Notes the runs of one column between two layers, and returns how many there are. */
    private int cut(@NotNull Columns.Tile tile, int column, int from, int to) {
        char[] runs = tile.runs();
        int end = tile.starts()[column + 1];
        int start = from;
        int count = 0;
        for (int run = tile.starts()[column]; run < end && start < to; run += 2) {
            if (runs[run + 1] > start) {
                count++;
                add(runs[run], Math.min(to, runs[run + 1]) - start, runs[run + 1] >= to);
                start = runs[run + 1];
            }
        }
        if (start < to) {
            count++;
            add((char) Looks.AIR, 0, true);
        }
        return count;
    }

    private void add(char kind, int length, boolean isLast) {
        if (this.placeCount == this.places.length) {
            this.places = Arrays.copyOf(this.places, this.placeCount * 2);
            this.lengths = Arrays.copyOf(this.lengths, this.placeCount * 2);
        }
        this.places[this.placeCount++] = (char) placeOf(kind);
        if (!isLast) {
            this.lengths[this.lengthCount++] = (char) length;
        }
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
