package com.minecraftcitiesnetwork.livemap.city;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A square of columns of cells, each kept as runs of equal cells from the bottom up. It takes a tenth of the room that
 * the cells themselves would. Above its last run a column is air.
 */
final class Columns {

    /** Columns along each side of a tile, which is the part that is written anew when something in it changes. */
    static final int TILE = 16;
    private static final int TILE_COLUMNS = TILE * TILE;
    static final int NOTHING = Integer.MAX_VALUE;

    /**
     * @param starts where the runs of each column start, and where the last ones end
     * @param runs   for each run its kind and the layer above it
     * @param lowest the lowest layer with something to see, or {@link #NOTHING}
     */
    record Tile(int @NotNull [] starts, char @NotNull [] runs, int lowest) {

        /** The place of a column in {@link #starts}. */
        static int column(int x, int z) {
            return z % TILE * TILE + x % TILE;
        }
    }

    private static final Tile EMPTY = new Tile(new int[TILE_COLUMNS + 1], new char[0], NOTHING);

    private final int wide;
    private final Tile[] tiles;
    private char[] scratch = new char[1 << 12];
    private int used;

    /** @param wide how many columns wide and deep it is, a multiple of {@link #TILE} */
    Columns(int wide) {
        this.wide = wide;
        this.tiles = new Tile[wide / TILE * (wide / TILE)];
        Arrays.fill(this.tiles, EMPTY);
    }

    @NotNull Tile tile(int x, int z) {
        return this.tiles[z / TILE * (this.wide / TILE) + x / TILE];
    }

    /** Cells of a box that lie column by column, each from the bottom up, starting at some layer. */
    record Cells(char @NotNull [] cells, @NotNull Box box, int height, int bottom) {

        int column(int x, int z) {
            return ((z - this.box.z()) * this.box.wide() + x - this.box.x()) * this.height;
        }
    }

    /** Takes over all columns in a part of the cells. Returns the box around those that are different now, or null. */
    @Nullable Box take(@NotNull Cells from, @NotNull Box part) {
        Box changed = null;
        for (int z = part.z() / TILE; z * TILE < part.endZ(); z++) {
            for (int x = part.x() / TILE; x * TILE < part.endX(); x++) {
                Box tile = new Box(x * TILE, z * TILE, TILE, TILE);
                Box different = takeTile(from, tile, tile.in(part));
                if (different != null) {
                    changed = changed == null ? different : changed.with(different);
                }
            }
        }
        return changed;
    }

    private @Nullable Box takeTile(@NotNull Cells from, @NotNull Box place, @NotNull Box part) {
        int number = place.z() / TILE * (this.wide / TILE) + place.x() / TILE;
        Tile old = this.tiles[number];
        int[] starts = new int[TILE_COLUMNS + 1];
        this.used = 0;
        int lowest = NOTHING;
        Box changed = null;
        for (int i = 0; i < TILE_COLUMNS; i++) {
            int x = place.x() + i % TILE;
            int z = place.z() + i / TILE;
            int start = this.used;
            boolean isNew = x >= part.x() && x < part.endX() && z >= part.z() && z < part.endZ();
            if (isNew) {
                cut(from.cells, from.column(x, z), from.height, from.bottom);
                if (!Arrays.equals(this.scratch, start, this.used, old.runs, old.starts[i], old.starts[i + 1])) {
                    Box column = new Box(x, z, 1, 1);
                    changed = changed == null ? column : changed.with(column);
                }
            } else {
                int length = old.starts[i + 1] - old.starts[i];
                reserve(length);
                System.arraycopy(old.runs, old.starts[i], this.scratch, start, length);
                this.used += length;
            }
            starts[i + 1] = this.used;
            lowest = Math.min(lowest, lowest(this.scratch, start, this.used));
        }
        if (changed != null) {
            this.tiles[number] = new Tile(starts, Arrays.copyOf(this.scratch, this.used), lowest);
        }
        return changed;
    }

    /** Writes the runs of a column down. */
    private void cut(char @NotNull [] cells, int from, int height, int bottom) {
        int end = from + height;
        while (end > from && cells[end - 1] == Looks.AIR) {
            end--;
        }
        if (bottom > 0 && end > from) {
            // Nobody asks what lies below, but runs have to start at the bottom
            add(Looks.HIDDEN, bottom);
        }
        int at = from;
        while (at < end) {
            char kind = cells[at++];
            while (at < end && cells[at] == kind) {
                at++;
            }
            add(kind, bottom + at - from);
        }
    }

    private void add(int kind, int end) {
        reserve(2);
        this.scratch[this.used++] = (char) kind;
        this.scratch[this.used++] = (char) end;
    }

    private void reserve(int more) {
        if (this.used + more > this.scratch.length) {
            this.scratch = Arrays.copyOf(this.scratch, this.scratch.length * 2 + more);
        }
    }

    private static int lowest(char @NotNull [] runs, int from, int to) {
        int bottom = 0;
        for (int i = from; i < to; i += 2) {
            if (isSomething(runs[i])) {
                return bottom;
            }
            bottom = runs[i + 1];
        }
        return NOTHING;
    }

    /** Writes the cells of a box out again. Its lowest layer is 0. */
    void unpack(@NotNull Cells into) {
        Box box = into.box;
        for (int i = 0; i < box.columns(); i++) {
            int x = box.x() + i % box.wide();
            int z = box.z() + i / box.wide();
            Tile tile = tile(x, z);
            int column = Tile.column(x, z);
            int from = i * into.height;
            int end = from + into.height;
            int at = from;
            for (int run = tile.starts[column]; run < tile.starts[column + 1]; run += 2) {
                Arrays.fill(into.cells, at, from + tile.runs[run + 1], tile.runs[run]);
                at = from + tile.runs[run + 1];
            }
            Arrays.fill(into.cells, at, end, (char) Looks.AIR);
        }
    }

    /** How high the runs of a part reach, so that everything above is air. */
    int height(@NotNull Box part) {
        int height = 0;
        for (int i = 0; i < part.columns(); i++) {
            int x = part.x() + i % part.wide();
            int z = part.z() + i / part.wide();
            Tile tile = tile(x, z);
            int end = tile.starts[Tile.column(x, z) + 1];
            height = Math.max(height, end > tile.starts[Tile.column(x, z)] ? tile.runs[end - 1] : 0);
        }
        return height;
    }

    int bytes() {
        int bytes = 0;
        for (Tile tile : this.tiles) {
            bytes += tile == EMPTY ? 0 : (tile.starts.length * 2 + tile.runs.length) * 2 + 64;
        }
        return bytes;
    }

    /** Whether a cell is more than air or hidden. */
    static boolean isSomething(int kind) {
        return kind != Looks.AIR && kind < Looks.ROOM;
    }

    /** The lowest layer with something to see in all columns, or {@link #NOTHING}. */
    int lowest() {
        int lowest = NOTHING;
        for (Tile tile : this.tiles) {
            lowest = Math.min(lowest, tile.lowest);
        }
        return lowest;
    }
}
