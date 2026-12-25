package com.minecraftcitiesnetwork.livemap.city;

import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The same place as seen from afar: in cells of 2 and of 4 blocks, each in its mean colour, and in ground of 8. */
final class CoarseCells {

    private static final int WIDE = Patch.SIZE + 2 * PatchBuilder.MARGIN;
    private static final int WIDE_2 = WIDE / 2;
    private static final int WIDE_4 = WIDE / 4;
    private static final float[] SHALLOW = {70, 140, 165};
    private static final float[] DEEP = {37, 104, 114};
    /** Beyond this many cells from open air, rooms cannot be seen from afar. */
    private static final int INTO_ROOMS = 10;

    /**
     * A tile of 4 x 4 blocks has four columns of cells of 2, and each cell so many sums: red, green, blue, their weight,
     * taken places, hidden places.
     */
    private static final int QUARTERS = 4;
    private static final int SUMS = 6;
    /** A cell shows when more than this many of its eight places are taken. */
    private static final float ENOUGH = 2.9f;

    private static final int OPEN = 1;
    private static final int FULL = 2;
    private static final int EDGE = 4;

    private final Looks looks;
    private final Spread spread;
    private final PieceWriter writer;
    /** The lowest cell of 2 of each column that sees the sky. */
    private final int[] openFrom = new int[WIDE_2 * WIDE_2];
    /** Where the lowest cell of 2 of each column lies in a world that floats, and otherwise 0. */
    private final int[] openBelow = new int[WIDE_2 * WIDE_2];
    private char[] cells2 = new char[0];
    private char[] cells4 = new char[0];
    private byte[] marks = new byte[0];
    private float[] sums = new float[0];

    // One column of blocks, from the bottom up
    private float[] red = new float[0];
    private float[] green = new float[0];
    private float[] blue = new float[0];
    private float[] fill = new float[0];
    private boolean[] hidden = new boolean[0];

    CoarseCells(@NotNull Looks looks, @NotNull Spread spread, @NotNull PieceWriter writer) {
        this.looks = looks;
        this.spread = spread;
        this.writer = writer;
    }

    @NotNull Patch.Ground build(char @NotNull [] blocks, int height, int patchX, int patchZ,
                                @NotNull WorldKind kind, @NotNull List<Piece> pieces) {
        int[] range = range(blocks, height);
        GroundSums ground = new GroundSums();
        if (range == null) {
            return ground.finish();
        }
        int bottom = range[0];
        int layers = range[1] - bottom;
        int high2 = layers / 2;
        int high4 = layers / 4;
        reserve(layers, high2 * WIDE_2 * WIDE_2, high4 * WIDE_4 * WIDE_4);
        for (int z = 0; z < WIDE_4; z++) {
            for (int x = 0; x < WIDE_4; x++) {
                tile(blocks, height, x, z, bottom, layers, ground);
            }
        }
        leaveOutRooms(high2, high4, kind);
        for (int z = 0; z < 2; z++) {
            for (int x = 0; x < 2; x++) {
                add(pieces, 1, patchX * 2 + x, patchZ * 2 + z, this.writer.write(this.cells2, WIDE_2, high2,
                        PatchBuilder.MARGIN / 2 + x * Piece.CELLS - 1, PatchBuilder.MARGIN / 2 + z * Piece.CELLS - 1,
                        bottom / 2));
            }
        }
        add(pieces, 2, patchX, patchZ, this.writer.write(this.cells4, WIDE_4, high4,
                PatchBuilder.MARGIN / 4 - 1, PatchBuilder.MARGIN / 4 - 1, bottom / 4));
        return ground.finish();
    }

    /** Fills in the cells above 4 x 4 blocks of ground. */
    private void tile(char @NotNull [] blocks, int height, int tileX, int tileZ, int bottom, int layers,
                      @NotNull GroundSums ground) {
        int reach = Math.min(layers, height - bottom);
        int low = reach;
        int high = 0;
        for (int i = 0; i < 16; i++) {
            int from = ((tileZ * 4 + (i >> 2)) * WIDE + tileX * 4 + (i & 3)) * height + bottom;
            int y = 0;
            while (y < low && blocks[from + y] == Looks.HIDDEN) {
                y++;
            }
            low = y;
            y = reach;
            while (y > high && blocks[from + y - 1] == Looks.AIR) {
                y--;
            }
            high = y;
        }
        // Below there is nothing but hidden blocks, and above nothing but air
        low = low / 4 * 4;
        high = Math.min(layers, (high + 3) / 4 * 4);
        Arrays.fill(this.sums, low / 2 * QUARTERS * SUMS, high / 2 * QUARTERS * SUMS, 0);
        for (int i = 0; i < 16; i++) {
            int x = tileX * 4 + (i & 3);
            int z = tileZ * 4 + (i >> 2);
            int top = column(blocks, (z * WIDE + x) * height + bottom, low, Math.min(high, reach), layers);
            if (top >= 0) {
                ground.add(x - PatchBuilder.MARGIN, z - PatchBuilder.MARGIN, bottom + top + 1, this.red[top],
                        this.green[top], this.blue[top]);
            }
            addUp((i >> 3) * 2 + (i >> 1 & 1), low, Math.min(high, reach));
        }
        mix(tileX, tileZ, low, high, layers);
    }

    /** Adds the column to the sums of the quarter of the tile it stands in. */
    private void addUp(int quarter, int low, int high) {
        for (int y = low; y < high; y++) {
            int at = ((y >> 1) * QUARTERS + quarter) * SUMS;
            float share = this.fill[y];
            if (this.hidden[y]) {
                this.sums[at + 4]++;
                this.sums[at + 5]++;
            } else if (share > 0) {
                this.sums[at] += this.red[y] * this.red[y] * share;
                this.sums[at + 1] += this.green[y] * this.green[y] * share;
                this.sums[at + 2] += this.blue[y] * this.blue[y] * share;
                this.sums[at + 3] += share;
                this.sums[at + 4] += share;
            }
        }
    }

    /** Turns the sums into the four columns of cells of 2, and the one column of cells of 4. */
    private void mix(int tileX, int tileZ, int low, int high, int layers) {
        int high2 = layers / 2;
        int[] columns = new int[QUARTERS];
        for (int quarter = 0; quarter < QUARTERS; quarter++) {
            columns[quarter] = ((tileZ * 2 + (quarter >> 1)) * WIDE_2 + tileX * 2 + (quarter & 1)) * high2;
            Arrays.fill(this.cells2, columns[quarter], columns[quarter] + low / 2, (char) Looks.HIDDEN);
            Arrays.fill(this.cells2, columns[quarter] + high / 2, columns[quarter] + high2, (char) Looks.AIR);
        }
        int column4 = (tileZ * WIDE_4 + tileX) * (layers / 4);
        Arrays.fill(this.cells4, column4, column4 + low / 4, (char) Looks.HIDDEN);
        Arrays.fill(this.cells4, column4 + high / 4, column4 + layers / 4, (char) Looks.AIR);
        for (int y4 = low / 4; y4 < high / 4; y4++) {
            float r = 0;
            float g = 0;
            float b = 0;
            int shown = 0;
            int taken = 0;
            int unseen = 0;
            for (int part = 0; part < 8; part++) {
                int y2 = y4 * 2 + (part >> 2);
                int at = (y2 * QUARTERS + (part & 3)) * SUMS;
                boolean isHidden = this.sums[at + 5] == 8;
                boolean isOn = this.sums[at + 4] > ENOUGH;
                float share = this.sums[at + 3];
                float mr = mean(this.sums[at], share);
                float mg = mean(this.sums[at + 1], share);
                float mb = mean(this.sums[at + 2], share);
                this.cells2[columns[part & 3] + y2] = cell(isHidden, isOn, share > 0, mr, mg, mb);
                if (isHidden) {
                    unseen++;
                }
                if (isOn) {
                    taken++;
                    if (share > 0) {
                        shown++;
                        r += mr * mr;
                        g += mg * mg;
                        b += mb * mb;
                    }
                }
            }
            this.cells4[column4 + y4] = cell(unseen == 8, taken > ENOUGH, shown > 0, mean(r, shown), mean(g, shown),
                    mean(b, shown));
        }
    }

    private static void add(@NotNull List<Piece> pieces, int level, int x, int z, byte @Nullable [] content) {
        if (content != null) {
            pieces.add(new Piece(level, x, z, content));
        }
    }

    private static float mean(float sum, float share) {
        return (float) Math.sqrt(sum / Math.max(share, 1e-6f));
    }

    private static char cell(boolean isHidden, boolean isOn, boolean hasColour, float r, float g, float b) {
        if (isHidden || isOn && !hasColour) {
            return (char) Looks.HIDDEN;
        }
        return isOn ? (char) (1 + (five(r) << 10 | five(g) << 5 | five(b))) : 0;
    }

    private static int five(float colour) {
        return (int) Math.min(31, Math.max(0, colour / 255 * 31 + .5f));
    }

    /**
     * Fills in the colours of one column, and returns the highest place with something to see, or -1.
     *
     * @param from  where the column starts
     * @param start below this layer everything is hidden
     * @param end   from this layer on there is only air
     */
    private int column(char @NotNull [] blocks, int from, int start, int end, int layers) {
        int top = -1;
        int floor = -1;
        int state = start < end ? visible(blocks[from + start]) : 0;
        int lowest = start == 0 ? state : 0;
        int ground = state;
        for (int y = start; y < end; y++) {
            int above = y + 1 < end ? visible(blocks[from + y + 1]) : 0;
            this.hidden[y] = blocks[from + y] == Looks.HIDDEN;
            if (state == 0) {
                this.fill[y] = 0;
                state = above;
                continue;
            }
            int colour = this.looks.colour(state);
            float share = this.looks.fill(state);
            float r = colour >> 16 & 255;
            float g = colour >> 8 & 255;
            float b = colour & 255;
            if (share > 0 && above != 0 && this.looks.fill(above) == 0 && this.looks.colour(above) != 0) {
                // A plant colours the ground it stands on
                int plant = this.looks.colour(above);
                r = .35f * r + .65f * (plant >> 16 & 255);
                g = .35f * g + .65f * (plant >> 8 & 255);
                b = .35f * b + .65f * (plant & 255);
            }
            boolean wet = this.looks.isWater(state);
            if (!wet && share > 0) {
                floor = y;
                ground = state;
            } else if (wet && !this.looks.isWater(above) && y + 1 < layers) {
                // Water takes the colour of its depth, as the page draws it from near by
                float depth = Math.min(7, (y - floor) / 3) / 7f;
                float cover = .7f + .27f * (float) Math.sqrt(depth);
                float dark = Math.min(1, depth * 1.15f);
                int under = this.looks.colour(floor < 0 ? lowest : ground);
                r = cover * ((1 - dark) * SHALLOW[0] + dark * DEEP[0]) + (1 - cover) * (under >> 16 & 255);
                g = cover * ((1 - dark) * SHALLOW[1] + dark * DEEP[1]) + (1 - cover) * (under >> 8 & 255);
                b = cover * ((1 - dark) * SHALLOW[2] + dark * DEEP[2]) + (1 - cover) * (under & 255);
            }
            this.red[y] = r;
            this.green[y] = g;
            this.blue[y] = b;
            this.fill[y] = share;
            if (share > 0) {
                top = y;
            }
            state = above;
        }
        return top;
    }

    private static int visible(int block) {
        return block >= Looks.ROOM ? 0 : block;
    }

    /** Rooms behind walls and windows cannot be seen from afar: closes them, and leaves out what is in them. */
    private void leaveOutRooms(int high2, int high4, @NotNull WorldKind kind) {
        for (int column = 0; column < this.openFrom.length; column++) {
            int bottom = column * high2;
            int y = high2;
            while (y > 0 && this.cells2[bottom + y - 1] == 0) {
                y--;
                this.marks[bottom + y] = OPEN;
            }
            this.openFrom[column] = y;
            while (y > 0) {
                y--;
                this.marks[bottom + y] = (byte) (this.cells2[bottom + y] != 0 ? FULL : 0);
            }
            while (kind == WorldKind.FLOATING && y < this.openFrom[column] && this.cells2[bottom + y] == 0) {
                this.marks[bottom + y++] = OPEN;
            }
            this.openBelow[column] = y;
        }
        this.spread.run(this.marks, WIDE_2, high2, this.openFrom, this.openBelow, OPEN, FULL, INTO_ROOMS);
        markEdges(high2);
        for (int i = 0; i < this.openFrom.length * high2; i++) {
            this.cells2[i] = shut(this.cells2[i], this.marks[i]);
        }
        for (int i = 0; i < WIDE_4 * WIDE_4 * high4; i++) {
            int column = i / high4;
            int first = (column / WIDE_4 * 2 * WIDE_2 + column % WIDE_4 * 2) * high2 + i % high4 * 2;
            int any = 0;
            for (int part = 0; part < 4; part++) {
                int at = first + ((part >> 1) * WIDE_2 + (part & 1)) * high2;
                any |= this.marks[at] | this.marks[at + 1];
            }
            this.cells4[i] = shut(this.cells4[i], any);
        }
    }

    /** Marks what is open or next to something open. */
    private void markEdges(int high) {
        for (int column = 0; column < WIDE_2 * WIDE_2; column++) {
            int x = column % WIDE_2;
            int west = x > 0 ? -high : 0;
            int east = x < WIDE_2 - 1 ? high : 0;
            int north = column >= WIDE_2 ? -WIDE_2 * high : 0;
            int south = column < WIDE_2 * (WIDE_2 - 1) ? WIDE_2 * high : 0;
            for (int y = 0; y < high; y++) {
                int i = column * high + y;
                int around = this.marks[i] | this.marks[i + west] | this.marks[i + east] | this.marks[i + north]
                        | this.marks[i + south] | this.marks[y > 0 ? i - 1 : i] | this.marks[y < high - 1 ? i + 1 : i];
                if ((around & OPEN) != 0) {
                    this.marks[i] |= EDGE;
                }
            }
        }
    }

    private static char shut(char cell, int marks) {
        if ((marks & EDGE) == 0) {
            return cell == 0 && (marks & OPEN) != 0 ? 0 : (char) Looks.HIDDEN;
        }
        return cell == 0 && (marks & OPEN) == 0 ? 1 : cell;
    }

    /** From which layer to which there is something, on multiples of 4 and with room above. */
    private static int @Nullable [] range(char @NotNull [] blocks, int height) {
        int low = height;
        int high = -1;
        for (int column = 0; column < WIDE * WIDE; column++) {
            int from = column * height;
            int y = 0;
            while (y < low && visible(blocks[from + y]) == 0) {
                y++;
            }
            low = y;
            y = height - 1;
            while (y > high && visible(blocks[from + y]) == 0) {
                y--;
            }
            high = y;
        }
        return high < 0 ? null : new int[] {low / 4 * 4, (high / 4 + 2) * 4};
    }

    private void reserve(int layers, int length2, int length4) {
        if (this.red.length < layers) {
            this.red = new float[layers];
            this.green = new float[layers];
            this.blue = new float[layers];
            this.fill = new float[layers];
            this.hidden = new boolean[layers];
            this.sums = new float[layers / 2 * QUARTERS * SUMS];
        }
        if (this.cells2.length < length2) {
            this.cells2 = new char[length2];
            this.marks = new byte[length2];
            this.cells4 = new char[length4];
        }
    }
}
