package com.minecraftcitiesnetwork.prettymap.city;

import java.nio.ByteBuffer;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** Reads pieces back, as {@code docs/map-format.md} describes them. */
final class PieceReader {

    private final byte[] content;
    private final int lowest;
    private final int layers;
    private final char[] cells;
    private int at = 6;
    private final int end;

    /** A copy of what the builder wrote, which it may write over later. */
    static byte @NotNull [] bytes(@NotNull ByteBuffer content) {
        byte[] bytes = new byte[content.limit()];
        content.get(0, bytes);
        return bytes;
    }

    PieceReader(byte @NotNull [] content) {
        this.content = content;
        this.lowest = content[0] & 255 | (content[1] & 255) << 8;
        this.layers = content[2] & 255 | (content[3] & 255) << 8;
        char[] kinds = numbers(content[4] & 255 | (content[5] & 255) << 8);
        char[] runs = numbers(PieceWriter.COLUMNS);
        int all = 0;
        for (char count : runs) {
            all += count;
        }
        char[] lengths = numbers(all - runs.length);
        char[] places = numbers(all);
        this.cells = new char[PieceWriter.COLUMNS * this.layers];
        int length = 0;
        int place = 0;
        for (int column = 0; column < runs.length; column++) {
            int from = column * this.layers;
            int end = from + this.layers;
            for (int run = 1; run <= runs[column]; run++) {
                int to = run == runs[column] ? end : from + lengths[length++];
                Arrays.fill(this.cells, from, to, kinds[places[place++]]);
                from = to;
            }
        }
        this.end = this.at;
    }

    private char @NotNull [] numbers(int count) {
        char[] out = new char[count];
        for (int i = 0; i < count; i++) {
            out[i] = (char) (this.content[this.at + i] & 255 | (this.content[this.at + count + i] & 255) << 8);
        }
        this.at += 2 * count;
        return out;
    }

    int lowest() {
        return this.lowest;
    }

    int layers() {
        return this.layers;
    }

    /** All cells, column by column, each from the bottom up. */
    char @NotNull [] cells() {
        return this.cells;
    }

    /** The colour that a piece of level 1 wears at one of 128 x 128 spots, with five bits each and 1 more. */
    int skin(int x, int z) {
        return colour(this.content, this.end, x, z);
    }

    /** The same for a picture that starts somewhere in these bytes. */
    static int colour(byte @NotNull [] content, int from, int x, int z) {
        int count = content[from] & 255 | (content[from + 1] & 255) << 8;
        int spot = from + 2 + 2 * count + z * Picture.WIDE + x;
        int place = content[spot] & 255 | (count > 256 ? (content[spot + Picture.SIZE] & 255) << 8 : 0);
        return content[from + 2 + place] & 255 | (content[from + 2 + count + place] & 255) << 8;
    }

    int cell(int x, int y, int z) {
        return this.cells[((z + 1) * Piece.WIDE + x + 1) * this.layers + y - this.lowest];
    }
}
