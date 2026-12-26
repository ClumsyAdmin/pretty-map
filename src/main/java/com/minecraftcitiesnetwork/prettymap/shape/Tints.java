package com.minecraftcitiesnetwork.prettymap.shape;

import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/** Minecraft paints grass, leaves and water while it draws them. The map uses one shade of each. */
final class Tints {

    static final int WATER = 3;
    static final double[][] SHADES = {{1, 1, 1}, {.50, .69, .32}, {.42, .60, .24}, {.22, .62, .72}, {.38, .60, .38},
            {.50, .65, .33}, {.75, .1, .05}, {.13, .50, .19}};

    private static final int GRASS = 1;
    private static final Pattern[] NAMES = {Pattern.compile("water|cauldron"), Pattern.compile("spruce_leaves"),
            Pattern.compile("birch_leaves"), Pattern.compile("leaves|vine"), Pattern.compile("redstone"),
            Pattern.compile("lily")};
    private static final int[] SHADE_OF = {WATER, 4, 5, 2, 6, 7};

    private Tints() {
    }

    static int of(@NotNull String block) {
        for (int i = 0; i < NAMES.length; i++) {
            if (NAMES[i].matcher(block).find()) {
                return SHADE_OF[i];
            }
        }
        return GRASS;
    }
}
