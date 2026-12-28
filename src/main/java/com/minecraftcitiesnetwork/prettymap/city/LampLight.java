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
    /** So many blocks high is a box, and so many of them are as high as the world. */
    public static final int BOX = 4;
    public static final int BOXES = 96;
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

    /**
     * What lamps light in a chunk.
     *
     * @param cells the land under the open sky, from west to east and then north to south. 0 is where no lamp shines
     * @param boxes what lies under roofs, bridges and behind windows: the light of each {@link #BOX} blocks of height of a cell,
     *              in the order x, z, y. Only where daylight comes as well, as nobody sees the rest from outside
     */
    public record Lit(char @NotNull [] cells, byte @NotNull [] boxes) {
    }

    public @NotNull Lit find(@NotNull List<LitSection> sections, @NotNull Columns columns) {
        char[] cells = new char[CELLS * CELLS];
        byte[] boxes = new byte[CELLS * CELLS * BOXES];
        boolean[] isDone = new boolean[COLUMNS];
        int[] roofs = new int[COLUMNS];
        List<LitSection> fromTop = new ArrayList<>(sections);
        fromTop.sort(Comparator.comparingInt((LitSection section) -> section.blocks().y()).reversed());
        LitSection above = null;
        int left = COLUMNS;
        for (LitSection section : fromTop) {
            boolean hasBoxes = left < COLUMNS && section.light() != null && section.sky() != null;
            int[] kinds = left > 0 || hasBoxes ? Arrays.stream(section.blocks().kinds()).mapToInt(this::endsLight).toArray() : new int[0];
            boolean hasEnds = Arrays.stream(kinds).anyMatch(kind -> kind == 1);
            if (hasEnds || hasBoxes) {
                section.blocks().unpack(this.blocks, kinds);
            }
            boolean isNext = above != null && above.blocks().y() == section.blocks().y() + 1;
            for (int column = 0; column < COLUMNS && (hasEnds || hasBoxes); column++) {
                boolean isShown = columns.holds(column % LAYERS, column / LAYERS);
                int from = LAYERS;
                if (!isDone[column]) {
                    from = hasEnds ? highest(column) : -1;
                    if (from < 0) {
                        continue;
                    }
                    isDone[column] = true;
                    roofs[column] = (section.blocks().y() * LAYERS + from - BOTTOM) / BOX;
                    left--;
                    int block = from * COLUMNS + column;
                    // A lamp has its light in itself, and all else has it in the air above
                    int light = Math.max(section.lightAt(block), from < LAYERS - 1 ? section.lightAt(block + COLUMNS)
                            : isNext ? above.lightAt(column) : 0);
                    if (light > 0 && isShown) {
                        note(cells, column, light, section.blocks().y() * LAYERS + from - BOTTOM);
                    }
                }
                if (isShown && section.light() != null && section.sky() != null) {
                    noteBelow(boxes, section, column, from, roofs[column]);
                }
            }
            above = section;
        }
        return new Lit(cells, boxes);
    }

    private void noteBelow(byte @NotNull [] boxes, @NotNull LitSection section, int column, int from, int roof) {
        int bottom = section.blocks().y() * LAYERS - BOTTOM;
        if (bottom < 0 || bottom >= BOXES * BOX) {
            return;
        }
        int cell = column / LAYERS / 2 * CELLS + column % LAYERS / 2;
        // The box that the roof lies in stays dark, or light would shine through onto it
        for (int layer = Math.min(from - 1, roof * BOX - bottom - 1); layer >= 0; layer--) {
            int block = layer * COLUMNS + column;
            if (this.blocks[block] == 0 && section.lightAt(block) > 0 && section.daylightAt(block) > 0) {
                int box = (bottom + layer) / BOX * CELLS * CELLS + cell;
                boxes[box] = (byte) Math.max(boxes[box], section.lightAt(block));
            }
        }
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
