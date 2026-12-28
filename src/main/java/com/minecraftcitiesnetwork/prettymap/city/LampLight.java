package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.LitSection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * How bright lamps make the land at night, for each 2 x 2 blocks of a chunk. The server has worked out the light already, so
 * this only looks for the highest block that light does not go through. For one thread at a time.
 */
public final class LampLight {

    /** So many cells lie along each side of a chunk. */
    public static final int CELLS = 8;
    /** How many bits of a cell are its light. Above them is how high it lies: blocks from the bottom of the world, halved. */
    public static final int LIGHT_BITS = 4;
    private static final int BRIGHTEST = 15;
    private static final int COLUMNS = 256;
    private static final int LAYERS = 16;
    private static final int BOTTOM = -64;
    private static final int HIGHEST = 255;

    /** Which columns of a chunk are on the map. */
    @FunctionalInterface
    public interface Columns {

        boolean holds(int x, int z);
    }

    private final Looks looks;
    /** 1 for kinds of block that light ends at. */
    private final Map<String, Integer> ends = new HashMap<>();
    private final int[] blocks = new int[COLUMNS * LAYERS];

    public LampLight(@NotNull Looks looks) {
        this.looks = looks;
    }

    /** The cells from west to east and then north to south. 0 is where no lamp shines. */
    public char @NotNull [] cells(@NotNull List<LitSection> sections, @NotNull Columns columns) {
        char[] cells = new char[CELLS * CELLS];
        boolean[] isDone = new boolean[COLUMNS];
        int left = COLUMNS;
        List<LitSection> fromTop = new ArrayList<>(sections);
        fromTop.sort(Comparator.comparingInt((LitSection section) -> section.blocks().y()).reversed());
        LitSection above = null;
        for (LitSection section : fromTop) {
            int[] kinds = Arrays.stream(section.blocks().kinds()).mapToInt(this::endsLight).toArray();
            if (left > 0 && Arrays.stream(kinds).anyMatch(kind -> kind == 1)) {
                section.blocks().unpack(this.blocks, kinds);
                boolean isNext = above != null && above.blocks().y() == section.blocks().y() + 1;
                for (int column = 0; column < COLUMNS; column++) {
                    int layer = isDone[column] ? -1 : highest(column);
                    if (layer < 0) {
                        continue;
                    }
                    isDone[column] = true;
                    left--;
                    int block = layer * COLUMNS + column;
                    // A lamp has its light in itself, and all else has it in the air above
                    int light = Math.max(section.lightAt(block), layer < LAYERS - 1 ? section.lightAt(block + COLUMNS)
                            : isNext ? above.lightAt(column) : 0);
                    if (light > 0 && columns.holds(column % LAYERS, column / LAYERS)) {
                        note(cells, column, light, section.blocks().y() * LAYERS + layer - BOTTOM);
                    }
                }
            }
            above = section;
        }
        return cells;
    }

    private int endsLight(@NotNull String kind) {
        return this.ends.computeIfAbsent(kind, name -> {
            int number = this.looks.numberOf(name);
            return this.looks.isSolid(number) || this.looks.isWater(number) ? 1 : 0;
        });
    }

    private int highest(int column) {
        int layer = LAYERS - 1;
        while (layer >= 0 && this.blocks[layer * COLUMNS + column] == 0) {
            layer--;
        }
        return layer;
    }

    private static void note(char @NotNull [] cells, int column, int light, int height) {
        int cell = column / LAYERS / 2 * CELLS + column % LAYERS / 2;
        if (light > (cells[cell] & BRIGHTEST)) {
            cells[cell] = (char) (Math.clamp(height / 2, 0, HIGHEST) << LIGHT_BITS | light);
        }
    }
}
