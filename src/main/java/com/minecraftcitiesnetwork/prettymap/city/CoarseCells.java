package com.minecraftcitiesnetwork.prettymap.city;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** The same place as seen from afar: in cells of 2 and of 4 blocks, each in its mean colour, and in ground of 8. */
final class CoarseCells {

    // Water as shaders.js draws it: so much of the colour of the biome it has with nothing below it, and in the deep
    private static final float SHALLOW = .694f;
    private static final float DEEP = .65f;
    /** What water and ice show of the sky, as the page draws them from near by. */
    private static final float[] SKY = {169, 205, 234};
    /** Beyond this many cells from open air, rooms cannot be seen from afar. */
    private static final int INTO_ROOMS = 10;
    /** How many blocks away a block can make a difference here: into rooms, one cell more, and up to a multiple of 8. */
    static final int REACH = 24;

    /**
     * A tile of 4 x 4 blocks has four columns of cells of 2, and each cell so many sums: red, green, blue, their weight,
     * taken places, hidden places, the weight of the top of water.
     */
    private static final int QUARTERS = 4;
    private static final int SUMS = 7;
    /** A cell shows when more than this many of its eight places are taken. A roof of one layer of slabs has 2.4. */
    private static final float ENOUGH = 2.3f;
    /** With at least this much open air below it, something floats. */
    private static final int FLOATS = 12;
    /** From afar slopes show their sides too: so many blocks below the top of a column, each counting this much, and darker. */
    private static final int SIDES = 4;
    private static final float SIDE = .35f;
    private static final float SHADE = .75f;

    /** What has nothing above it is seen most, and counts so many times in the colour of its cell. */
    private static final float ON_TOP = 10;
    /** What lies below the top of water hardly counts, so that it does not change the colour of the top. */
    private static final float UNDER_WATER = .01f;

    /** Only these tiles are ever written down, with one cell around the patch. The others only say where something stands. */
    private static final int FIRST_SEEN = PatchBuilder.MARGIN / 4 - 1;
    private static final int LAST_SEEN = (PatchBuilder.MARGIN + Patch.SIZE) / 4;

    /** Outside of these, nothing can make a difference to those. */
    private static final int FIRST_NEEDED = FIRST_SEEN - Math.ceilDiv(INTO_ROOMS + 1, 2);
    private static final int LAST_NEEDED = LAST_SEEN + Math.ceilDiv(INTO_ROOMS + 1, 2);

    private static final int OPEN = 1;
    private static final int FULL = 2;
    private static final int EDGE = 4;

    private final Looks looks;
    private final Spread spread;
    /** Added to the colour of a cell that is water. {@code web/mesh-cells.js} has to know, and colours have only 15 bits. */
    private static final int IS_WATER = 1 << 15;

    /** The lowest cell of 2 of each column that sees the sky. */
    private final int[] openFrom = new int[PatchBuilder.ALL.columns() / 4];
    /** Where the lowest cell of 2 of each column lies in a world that floats, and otherwise 0. */
    private final int[] openBelow = new int[PatchBuilder.ALL.columns() / 4];
    private Box box = PatchBuilder.ALL;
    /** How many blocks wide the box is. */
    private int wide;
    private char[] cells2 = new char[0];
    private char[] cells4 = new char[0];
    private byte[] marks = new byte[0];
    private float[] sums = new float[0];
    /** Where the four columns of a tile start. */
    private final int[] quarters = new int[QUARTERS];
    /** Where something other than hidden blocks begins in each column of a tile, and where only air is left. */
    private final int[] lows = new int[16];
    private final int[] highs = new int[16];

    // One column of blocks, from the bottom up
    private float[] red = new float[0];
    private float[] green = new float[0];
    private float[] blue = new float[0];
    private float[] fill = new float[0];
    /** How much each block counts in the colour of its cell. */
    private float[] weight = new float[0];
    /** The same where it is the top of water, and otherwise 0. */
    private float[] water = new float[0];
    /** What the biome paints this column with. */
    private BiomeColours paints = Looks.WHITE;
    /** The colour of each kind of block with these paints, below the turn in which it was worked out. */
    private long[] painted = new long[1024];
    private long turn;
    /** The colour of the last top, with what can be seen of its sides. */
    private float topRed;
    private float topGreen;
    private float topBlue;
    /** The lowest place of what floated last. */
    private int under;

    CoarseCells(@NotNull Looks looks, @NotNull Spread spread) {
        this.looks = looks;
        this.spread = spread;
    }

    /** The cells of the last place, of 2 and of 4 blocks. */
    record Result(@NotNull Columns.Cells cells2, @NotNull Columns.Cells cells4) {
    }

    /**
     * @param from   what can be seen in a box that lies on multiples of 8. All of it starts at layer 0
     * @param bottom the lowest layer of the patch with something to see, on a multiple of 4
     * @param high   from this layer on there is nothing to see in the box
     * @param skin   gets the colour and the height of the top of each column
     * @param biomes say how grass, leaves and water look in each column
     */
    @NotNull Result build(@NotNull Columns.Cells from, int bottom, int high, @NotNull WorldKind kind,
                          @NotNull GroundSums ground, @NotNull Skin skin, @NotNull BiomeMap biomes) {
        this.box = from.box();
        this.turn++;
        this.wide = this.box.wide();
        // On multiples of 4 and with room above
        int layers = ((Math.max(high, bottom + 1) - 1) / 4 + 2) * 4 - bottom;
        int high2 = layers / 2;
        int high4 = layers / 4;
        reserve(layers, high2 * this.box.columns() / 4, high4 * this.box.columns() / 16);
        for (int z = 0; z < this.box.deep() / 4; z++) {
            for (int x = 0; x < this.wide / 4; x++) {
                tile(from.cells(), from.height(), x, z, bottom, layers, ground, skin, biomes);
            }
        }
        leaveOutRooms(high2, high4, kind);
        return new Result(new Columns.Cells(this.cells2, this.box.dividedBy(2), high2, bottom / 2),
                new Columns.Cells(this.cells4, this.box.dividedBy(4), high4, bottom / 4));
    }

    /** Fills in the cells above 4 x 4 blocks of ground. */
    private void tile(char @NotNull [] blocks, int height, int tileX, int tileZ, int bottom, int layers,
                      @NotNull GroundSums ground, @NotNull Skin skin, @NotNull BiomeMap biomes) {
        int seenX = tileX + this.box.x() / 4;
        int seenZ = tileZ + this.box.z() / 4;
        if (seenX < FIRST_NEEDED || seenX > LAST_NEEDED || seenZ < FIRST_NEEDED || seenZ > LAST_NEEDED) {
            mix(tileX, tileZ, layers, layers, layers);
            return;
        }
        int reach = Math.min(layers, height - bottom);
        int low = reach;
        int high = 0;
        for (int i = 0; i < 16; i++) {
            int from = ((tileZ * 4 + (i >> 2)) * this.wide + tileX * 4 + (i & 3)) * height + bottom;
            this.lows[i] = RunCutter.hidden(blocks, from, from + reach);
            int y = reach;
            while (y > this.lows[i] && blocks[from + y - 1] == Looks.AIR) {
                y--;
            }
            this.highs[i] = y;
            low = Math.min(low, this.lows[i]);
            high = Math.max(high, y);
        }
        // Below there is nothing but hidden blocks, and above nothing but air
        low = low / 4 * 4;
        high = Math.min(layers, (high + 3) / 4 * 4);
        Arrays.fill(this.sums, low / 2 * QUARTERS * SUMS, high / 2 * QUARTERS * SUMS, 0);
        boolean isSeen = seenX >= FIRST_SEEN && seenX <= LAST_SEEN && seenZ >= FIRST_SEEN && seenZ <= LAST_SEEN;
        BiomeColours same = isSeen ? biomes.ofPlace(seenX, seenZ) : null;
        for (int i = 0; i < 16; i++) {
            int x = tileX * 4 + (i & 3);
            int z = tileZ * 4 + (i >> 2);
            int column = (z * this.wide + x) * height + bottom;
            int start = this.lows[i];
            int end = this.highs[i];
            int quarter = (i >> 3) * 2 + (i >> 1 & 1);
            for (int y = low; y < start; y++) {
                int at = ((y >> 1) * QUARTERS + quarter) * SUMS;
                this.sums[at + 4]++;
                this.sums[at + 5]++;
            }
            if (!isSeen) {
                addPlaces(blocks, column, quarter, start, end);
                continue;
            }
            paintWith(same != null ? same : biomes.ofColumn(x + this.box.x(), z + this.box.z()));
            int top = column(blocks, column, start, end, layers);
            skin.put(x + this.box.x() - PatchBuilder.MARGIN, z + this.box.z() - PatchBuilder.MARGIN,
                    top < 0 ? 0 : 1 + fifteen(this.red[top], this.green[top], this.blue[top]),
                    top < 0 ? 0 : bottom + top + 1);
            if (top >= 0) {
                showSides(blocks, column, top, start);
                int land = below(blocks, column, start, top);
                if (land >= 0) {
                    ground.addFloating(x + this.box.x() - PatchBuilder.MARGIN, z + this.box.z() - PatchBuilder.MARGIN,
                            bottom + top + 1, bottom + this.under, this.topRed, this.topGreen, this.topBlue);
                    top = land;
                    showSides(blocks, column, top, start);
                }
                ground.add(x + this.box.x() - PatchBuilder.MARGIN, z + this.box.z() - PatchBuilder.MARGIN,
                        bottom + top + 1, this.topRed, this.topGreen, this.topBlue);
            }
            addUp(blocks, column, quarter, start, end);
        }
        mix(tileX, tileZ, low, high, layers);
    }

    /** Mixes what can be seen below the top of a column into the colour of the top. */
    private void showSides(char @NotNull [] blocks, int from, int top, int low) {
        float weight = 1;
        float r = this.red[top];
        float g = this.green[top];
        float b = this.blue[top];
        // Water and ice have the colour of what lies below them already
        int highest = visible(blocks[from + top]);
        int end = this.looks.isWater(highest) || this.looks.dense(highest) < 1 ? top : Math.max(low, top - SIDES);
        for (int y = top - 1; y >= end && this.fill[y] > 0 && !this.looks.isWater(visible(blocks[from + y])); y--) {
            weight += SIDE;
            r += SIDE * SHADE * this.red[y];
            g += SIDE * SHADE * this.green[y];
            b += SIDE * SHADE * this.blue[y];
        }
        this.topRed = r / weight;
        this.topGreen = g / weight;
        this.topBlue = b / weight;
    }

    /** Returns the highest place below what floats at the top of a column, or -1 when nothing does. Notes where that ends. */
    private int below(char @NotNull [] blocks, int from, int start, int top) {
        int land = -1;
        int air = 0;
        this.under = top;
        for (int y = top - 1; y >= start; y--) {
            if (land >= 0 && blocks[from + y] == Looks.HIDDEN) {
                // The inside of the land. What floats has one too
                break;
            }
            // Far in under something wide the air counts as a room
            if (blocks[from + y] == Looks.AIR || blocks[from + y] == Looks.ROOM) {
                air++;
            } else {
                if (air >= FLOATS && this.fill[y] > 0) {
                    // Something else may float below it, but only the first counts, and what the land is
                    land = y;
                    air = 0;
                } else if (land < 0 && air < FLOATS) {
                    this.under = y;
                    air = 0;
                } else if (this.fill[y] > 0) {
                    air = 0;
                }
            }
        }
        return land;
    }

    /** Adds the column to the sums of the quarter of the tile it stands in. */
    private void addUp(char @NotNull [] blocks, int from, int quarter, int start, int end) {
        for (int y = start; y < end; y++) {
            int at = ((y >> 1) * QUARTERS + quarter) * SUMS;
            float share = this.fill[y];
            if (blocks[from + y] == Looks.HIDDEN) {
                this.sums[at + 4]++;
                this.sums[at + 5]++;
            } else if (share > 0) {
                this.sums[at] += this.red[y] * this.red[y] * this.weight[y];
                this.sums[at + 1] += this.green[y] * this.green[y] * this.weight[y];
                this.sums[at + 2] += this.blue[y] * this.blue[y] * this.weight[y];
                this.sums[at + 3] += this.weight[y];
                this.sums[at + 4] += share;
                this.sums[at + 6] += this.water[y];
            }
        }
    }

    /** The same for land that nobody sees the colour of. */
    private void addPlaces(char @NotNull [] blocks, int from, int quarter, int start, int end) {
        int last = Looks.AIR;
        float share = 0;
        for (int y = start; y < end; y++) {
            int block = blocks[from + y];
            if (block != last) {
                last = block;
                share = visible(block) == 0 ? 0 : this.looks.fill(block);
            }
            int at = ((y >> 1) * QUARTERS + quarter) * SUMS;
            if (block == Looks.HIDDEN) {
                this.sums[at + 4]++;
                this.sums[at + 5]++;
            } else if (share > 0) {
                this.sums[at + 3] += share;
                this.sums[at + 4] += share;
            }
        }
    }

    /** Turns the sums into the four columns of cells of 2, and the one column of cells of 4. */
    private void mix(int tileX, int tileZ, int low, int high, int layers) {
        int high2 = layers / 2;
        int[] columns = this.quarters;
        for (int quarter = 0; quarter < QUARTERS; quarter++) {
            columns[quarter] = ((tileZ * 2 + (quarter >> 1)) * (this.wide / 2) + tileX * 2 + (quarter & 1)) * high2;
            Arrays.fill(this.cells2, columns[quarter], columns[quarter] + low / 2, (char) Looks.HIDDEN);
            Arrays.fill(this.cells2, columns[quarter] + high / 2, columns[quarter] + high2, (char) Looks.AIR);
        }
        int column4 = (tileZ * (this.wide / 4) + tileX) * (layers / 4);
        Arrays.fill(this.cells4, column4, column4 + low / 4, (char) Looks.HIDDEN);
        Arrays.fill(this.cells4, column4 + high / 4, column4 + layers / 4, (char) Looks.AIR);
        for (int y4 = low / 4; y4 < high / 4; y4++) {
            float r = 0;
            float g = 0;
            float b = 0;
            float shown = 0;
            float water = 0;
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
                this.cells2[columns[part & 3] + y2] = cell(isHidden, isOn, share > 0, this.sums[at + 6] * 2 > share, mr, mg, mb);
                if (isHidden) {
                    unseen++;
                }
                if (isOn) {
                    taken++;
                    if (share > 0) {
                        shown += share;
                        r += this.sums[at];
                        g += this.sums[at + 1];
                        b += this.sums[at + 2];
                        water += this.sums[at + 6];
                    }
                }
            }
            this.cells4[column4 + y4] = cell(unseen == 8, taken > ENOUGH, shown > 0, water * 2 > shown, mean(r, shown),
                    mean(g, shown), mean(b, shown));
        }
    }

    private static float mean(float sum, float share) {
        return (float) Math.sqrt(sum / Math.max(share, 1e-6f));
    }

    private static char cell(boolean isHidden, boolean isOn, boolean hasColour, boolean isWater, float r, float g, float b) {
        if (isHidden || isOn && !hasColour) {
            return (char) Looks.HIDDEN;
        }
        // The highest numbers mean something else, but no water is so white
        return !isOn ? 0 : (char) Math.min(Looks.ROOM - 1, 1 + fifteen(r, g, b) + (isWater ? IS_WATER : 0));
    }

    private static int fifteen(float r, float g, float b) {
        return five(r) << 10 | five(g) << 5 | five(b);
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
        // Each block is looked up once, as what lies above the one before
        float share = state == 0 ? 0 : this.looks.fill(state);
        boolean wet = state != 0 && this.looks.isWater(state);
        int colour = state == 0 ? 0 : colourOf(state);
        float dense = this.looks.dense(state);
        for (int y = start; y < end; y++) {
            int above = y + 1 < end ? visible(blocks[from + y + 1]) : 0;
            boolean isSame = above == state;
            float shareAbove = isSame ? share : above == 0 ? 0 : this.looks.fill(above);
            boolean wetAbove = isSame ? wet : above != 0 && this.looks.isWater(above);
            int colourAbove = isSame ? colour : above == 0 ? 0 : colourOf(above);
            float denseAbove = isSame ? dense : this.looks.dense(above);
            if (state == 0) {
                this.fill[y] = 0;
                state = above;
                share = shareAbove;
                wet = wetAbove;
                colour = colourAbove;
                dense = denseAbove;
                continue;
            }
            float r = colour >> 16 & 255;
            float g = colour >> 8 & 255;
            float b = colour & 255;
            if (dense < 1 && y > start && this.fill[y - 1] > 0) {
                if (visible(blocks[from + y - 1]) == state) {
                    // The page draws no faces between two of them
                    r = this.red[y - 1];
                    g = this.green[y - 1];
                    b = this.blue[y - 1];
                } else {
                    r = Math.min(255, dense * (r + (1 - dense) * SKY[0]) + (1 - dense) * this.red[y - 1]);
                    g = Math.min(255, dense * (g + (1 - dense) * SKY[1]) + (1 - dense) * this.green[y - 1]);
                    b = Math.min(255, dense * (b + (1 - dense) * SKY[2]) + (1 - dense) * this.blue[y - 1]);
                }
            }
            if (!wet && share > 0) {
                floor = y;
                ground = state;
            } else if (wet && wetAbove) {
                // Seen only through the clear water of finer pieces beside it, where the ground would be
                int under = colourOf(floor < 0 ? lowest : ground);
                r = under >> 16 & 255;
                g = under >> 8 & 255;
                b = under & 255;
            } else if (wet && y + 1 < layers) {
                // Water takes the colour of its depth, as the page draws it from near by
                float depth = Math.min(7, (y - floor) / 3) / 7f;
                float cover = .706f + .264f * (float) Math.sqrt(depth);
                float clear = 1 - cover;
                float dark = Math.min(1, depth * 1.15f);
                int under = colourOf(floor < 0 ? lowest : ground);
                float own = cover * ((1 - dark) * SHALLOW + dark * DEEP);
                r = own * (this.paints.water() >> 16) + cover * clear * SKY[0] + clear * (under >> 16 & 255);
                g = own * (this.paints.water() >> 8 & 255) + cover * clear * SKY[1] + clear * (under >> 8 & 255);
                b = own * (this.paints.water() & 255) + cover * clear * SKY[2] + clear * (under & 255);
            }
            if (share > 0 && above != 0 && shareAbove == 0 && colourAbove != 0) {
                // A plant colours what it stands on, and a lily the water
                float cover = this.looks.cover(above);
                r = (1 - cover) * r + cover * (colourAbove >> 16 & 255);
                g = (1 - cover) * g + cover * (colourAbove >> 8 & 255);
                b = (1 - cover) * b + cover * (colourAbove & 255);
            }
            this.red[y] = r;
            this.green[y] = g;
            this.blue[y] = b;
            this.fill[y] = share;
            this.weight[y] = shareAbove == 0 ? ON_TOP * share : wet && wetAbove ? UNDER_WATER : share;
            this.water[y] = wet && !wetAbove ? this.weight[y] : 0;
            if (share > 0) {
                top = y;
            }
            state = above;
            share = shareAbove;
            wet = wetAbove;
            colour = colourAbove;
            dense = denseAbove;
        }
        return top;
    }

    private void paintWith(@NotNull BiomeColours next) {
        // Equal ones are nearly always the same object
        if (next != this.paints) {
            this.paints = next;
            this.turn++;
        }
    }

    /** The colour of a block in this column. */
    private int colourOf(int state) {
        if (state >= this.painted.length) {
            this.painted = Arrays.copyOf(this.painted, state * 2);
        }
        long known = this.painted[state];
        if (known >> 24 == this.turn) {
            return (int) known & 0xffffff;
        }
        int colour = paint(state);
        this.painted[state] = this.turn << 24 | colour;
        return colour;
    }

    private int paint(int state) {
        int own = this.looks.colour(state);
        int paint = this.looks.paint(state);
        if (paint == 0) {
            return own;
        }
        int painted = this.looks.painted(state);
        int with = this.paints.of(paint);
        int mixed = 0;
        for (int shift = 0; shift < 24; shift += 8) {
            mixed |= Math.min(255, (own >> shift & 255) + (painted >> shift & 255) * (with >> shift & 255) / 255) << shift;
        }
        return mixed;
    }

    private static int visible(int block) {
        return block >= Looks.ROOM ? 0 : block;
    }

    /** Rooms behind walls and windows cannot be seen from afar: closes them, and leaves out what is in them. */
    private void leaveOutRooms(int high2, int high4, @NotNull WorldKind kind) {
        int columns = this.box.columns() / 4;
        int wide2 = this.wide / 2;
        for (int column = 0; column < columns; column++) {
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
        this.spread.run(this.marks, this.box.dividedBy(2), high2, this.openFrom, this.openBelow, OPEN, FULL, INTO_ROOMS);
        markEdges(high2);
        for (int i = 0; i < columns * high2; i++) {
            this.cells2[i] = shut(this.cells2[i], this.marks[i]);
        }
        for (int i = 0; i < columns / 4 * high4; i++) {
            int column = i / high4;
            int first = (column / (wide2 / 2) * 2 * wide2 + column % (wide2 / 2) * 2) * high2 + i % high4 * 2;
            int any = 0;
            for (int part = 0; part < 4; part++) {
                int at = first + ((part >> 1) * wide2 + (part & 1)) * high2;
                any |= this.marks[at] | this.marks[at + 1];
            }
            this.cells4[i] = shut(this.cells4[i], any);
        }
    }

    /** Marks what is open or next to something open. */
    private void markEdges(int high) {
        int wide2 = this.wide / 2;
        int columns = this.box.columns() / 4;
        for (int column = 0; column < columns; column++) {
            int x = column % wide2;
            int west = x > 0 ? -high : 0;
            int east = x < wide2 - 1 ? high : 0;
            int north = column >= wide2 ? -wide2 * high : 0;
            int south = column < columns - wide2 ? wide2 * high : 0;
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

    private void reserve(int layers, int length2, int length4) {
        if (this.red.length < layers) {
            this.red = new float[layers];
            this.green = new float[layers];
            this.blue = new float[layers];
            this.fill = new float[layers];
            this.weight = new float[layers];
            this.water = new float[layers];
            this.sums = new float[layers / 2 * QUARTERS * SUMS];
        }
        if (this.cells2.length < length2) {
            // With room for somewhat higher ones
            this.cells2 = new char[length2 + length2 / 4];
            this.marks = new byte[length2 + length2 / 4];
        }
        if (this.cells4.length < length4) {
            this.cells4 = new char[length4 + length4 / 4];
        }
    }
}
