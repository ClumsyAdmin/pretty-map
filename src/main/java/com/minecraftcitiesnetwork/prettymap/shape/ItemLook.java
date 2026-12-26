package com.minecraftcitiesnetwork.prettymap.shape;

import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/**
 * How an item looks when it is shown in the world.
 *
 * @param item   which description of the resource pack it has: the item's {@code item_model}
 * @param place  how it is held, which its model may turn and size it for: one of the names in {@code display}, or
 *               {@code none}
 * @param number its custom model data, or 0
 * @param dye    its colour, or -1 when it has none of its own
 */
public record ItemLook(@NotNull String item, @NotNull String place, float number, int dye) {

    public ItemLook(@NotNull String item, @NotNull String place, float number, int dye) {
        this.item = item;
        this.place = place.toLowerCase(Locale.ROOT);
        this.number = number;
        this.dye = dye < 0 ? -1 : dye & 0xffffff;
    }

    /** All of it in one line. The map keeps these on disk. */
    @Override
    public @NotNull String toString() {
        return this.item + " " + this.place + " " + this.number + " " + this.dye;
    }

    static @NotNull ItemLook read(@NotNull String line) {
        String[] parts = line.split(" ");
        return new ItemLook(parts[0], parts[1], Float.parseFloat(parts[2]), Integer.parseInt(parts[3]));
    }
}
