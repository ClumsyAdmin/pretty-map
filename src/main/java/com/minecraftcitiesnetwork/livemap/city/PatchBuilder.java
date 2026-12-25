package com.minecraftcitiesnetwork.livemap.city;

import com.minecraftcitiesnetwork.livemap.anvil.ChunkSection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Finds out what can be seen of a patch of land, and writes it down in small. Keeps its memory between patches, so
 * use one per thread.
 */
public final class PatchBuilder {

    /** How far around the patch it looks: daylight reaches less far than this. */
    public static final int MARGIN = 32;
    private static final int WIDE = Patch.SIZE + 2 * MARGIN;
    private static final int LAYER = WIDE * WIDE;
    private static final int TALLEST = 384;
    /** Heights are counted from here. */
    public static final int BOTTOM = -64;

    /** How many blocks daylight goes in under a roof. What it never reaches is left out. */
    private static final int DAYLIGHT = 24;
    private static final int THROUGH_DOORS = 14;

    private static final int LIT = 1;
    private static final int SOLID = 2;
    private static final int OUTSIDE = 4;
    private static final int SHUT = 8;

    private final Looks looks;
    private final int wall;
    private final Spread spread = new Spread();
    private final PieceWriter writer = new PieceWriter();
    private final CoarseCells coarse;
    private final int[] kinds = new int[4096];
    // Column by column, each from the bottom up
    private char[] blocks = new char[0];
    private byte[] marks = new byte[0];
    private int height;
    /** The lowest block of each column that sees the sky, and the lowest that does so without glass between. */
    private final int[] litFrom = new int[LAYER];
    private final int[] outsideFrom = new int[LAYER];

    public PatchBuilder(@NotNull Looks looks) {
        this.looks = looks;
        // Closes the way into caves, where daylight ends
        this.wall = looks.numberOf("minecraft:black_concrete");
        this.coarse = new CoarseCells(looks, this.spread, this.writer);
    }

    /** Where the chunks come from. */
    @FunctionalInterface
    public interface Chunks {

        /** The blocks of a chunk; empty when there is none. */
        @NotNull List<ChunkSection> at(int chunkX, int chunkZ);
    }

    public @NotNull Patch build(int patchX, int patchZ, @NotNull Chunks chunks) {
        int fromX = patchX * Patch.SIZE;
        int fromZ = patchZ * Patch.SIZE;
        fill(fromX - MARGIN >> 4, fromZ - MARGIN >> 4, chunks);
        leaveOutTheUnseen();
        List<Piece> pieces = new ArrayList<>();
        for (int z = 0; z < Patch.SIZE; z += Piece.CELLS) {
            for (int x = 0; x < Patch.SIZE; x += Piece.CELLS) {
                byte[] content = this.writer.write(this.blocks, WIDE, this.height, MARGIN + x - 1, MARGIN + z - 1, 0);
                if (content != null) {
                    pieces.add(new Piece(0, fromX + x >> 6, fromZ + z >> 6, content));
                }
            }
        }
        return new Patch(pieces, this.coarse.build(this.blocks, this.height, patchX, patchZ, pieces));
    }

    private void fill(int chunkX, int chunkZ, @NotNull Chunks chunks) {
        int across = WIDE / 16;
        List<List<ChunkSection>> all = new ArrayList<>();
        int top = 0;
        for (int i = 0; i < across * across; i++) {
            List<ChunkSection> sections = chunks.at(chunkX + i % across, chunkZ + i / across);
            all.add(sections);
            for (ChunkSection section : sections) {
                if (section.kinds().length > 1 || this.looks.numberOf(section.kinds()[0]) != Looks.AIR) {
                    top = Math.max(top, section.y() * 16 - BOTTOM + 16);
                }
            }
        }
        this.height = Math.min(TALLEST, top + 8);
        int length = this.height * LAYER;
        if (this.blocks.length < length) {
            this.blocks = new char[length];
            this.marks = new byte[length];
        }
        Arrays.fill(this.blocks, 0, length, (char) 0);
        Arrays.fill(this.marks, 0, length, (byte) 0);
        for (int i = 0; i < all.size(); i++) {
            for (ChunkSection section : all.get(i)) {
                place(section, i % across * 16, i / across * 16);
            }
        }
    }

    private void place(@NotNull ChunkSection section, int x, int z) {
        int from = section.y() * 16 - BOTTOM;
        if (from < 0 || from + 16 > this.height) {
            return;
        }
        char[] numbers = new char[section.kinds().length];
        byte[] marks = new byte[numbers.length];
        for (int i = 0; i < numbers.length; i++) {
            int number = this.looks.numberOf(section.kinds()[i]);
            numbers[i] = (char) number;
            marks[i] = (byte) (this.looks.isSolid(number) ? SOLID | SHUT : this.looks.isGlass(number) ? SHUT : 0);
        }
        if (numbers.length == 1 && numbers[0] == Looks.AIR) {
            return;
        }
        section.unpack(this.kinds);
        for (int column = 0; column < 256; column++) {
            int at = ((z + (column >> 4)) * WIDE + x + (column & 15)) * this.height + from;
            for (int y = 0; y < 16; y++) {
                int kind = this.kinds[y << 8 | column];
                this.blocks[at + y] = numbers[kind];
                this.marks[at + y] = marks[kind];
            }
        }
    }

    private void leaveOutTheUnseen() {
        for (int column = 0; column < LAYER; column++) {
            int bottom = column * this.height;
            int y = this.height;
            while (y > 0 && (this.marks[bottom + y - 1] & SHUT) == 0) {
                y--;
            }
            this.outsideFrom[column] = y;
            Arrays.fill(this.marks, bottom + y, bottom + this.height, (byte) (LIT | OUTSIDE));
            while (y > 0 && (this.marks[bottom + y - 1] & SOLID) == 0) {
                y--;
                this.marks[bottom + y] |= LIT;
            }
            this.litFrom[column] = y;
        }
        this.spread.run(this.marks, WIDE, this.height, this.litFrom, LIT, SOLID, DAYLIGHT);
        this.spread.run(this.marks, WIDE, this.height, this.outsideFrom, OUTSIDE, SHUT, THROUGH_DOORS);
        for (int column = 0; column < LAYER; column++) {
            int x = column % WIDE;
            closeColumn(column * this.height, column * this.height + this.outsideFrom[column],
                    x > 0 ? -this.height : 0, x < WIDE - 1 ? this.height : 0,
                    column >= WIDE ? -WIDE * this.height : 0, column < LAYER - WIDE ? WIDE * this.height : 0);
        }
    }

    /** Hides what no light reaches. The last four numbers lead to the columns around; 0 where there is none. */
    private void closeColumn(int from, int to, int west, int east, int north, int south) {
        for (int i = from; i < to; i++) {
            int mark = this.marks[i];
            if ((mark & LIT) != 0) {
                if (this.blocks[i] == Looks.AIR && (mark & OUTSIDE) == 0) {
                    this.blocks[i] = (char) Looks.ROOM;
                }
                continue;
            }
            int around = this.marks[i + west] | this.marks[i + east] | this.marks[i + north] | this.marks[i + south];
            if (i > from) {
                around |= this.marks[i - 1];
            }
            if (i + 1 < from + this.height) {
                around |= this.marks[i + 1];
            }
            if ((around & LIT) == 0) {
                this.blocks[i] = (char) Looks.HIDDEN;
            } else if ((mark & SOLID) == 0) {
                this.blocks[i] = (char) this.wall;
            }
        }
    }
}
