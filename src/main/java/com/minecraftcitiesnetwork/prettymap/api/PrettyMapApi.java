package com.minecraftcitiesnetwork.prettymap.api;

import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/**
 * Puts markers on the map.
 *
 * <pre>{@code
 * PrettyMapApi map = getServer().getServicesManager().load(PrettyMapApi.class);
 * MarkerLayer shops = map.layer(this, "shops", "Shops");
 * shops.put(world, "bakery", Marker.point(120, 66, -40).label("Bakery").detail("Open **all day**").build());
 * }</pre>
 *
 * It is there from the moment PrettyMap is enabled, also while the map itself is still starting. Layers go away when the
 * plugin that made them is disabled, so put your markers there again each time your plugin starts.
 */
public interface PrettyMapApi {

    /**
     * Returns the plugin's layer with this id, and makes it when there is none. A layer is what people on the page
     * switch on and off. It can hold markers in all worlds.
     *
     * @param id   up to 64 lowercase letters, digits, dots, dashes and underscores
     * @param name what the page calls it, as plain text
     * @throws IllegalArgumentException when the id has other characters
     */
    @NotNull MarkerLayer layer(@NotNull Plugin owner, @NotNull String id, @NotNull String name);

    /**
     * Adds a picture for points.
     *
     * @param name lowercase letters, digits, dashes and underscores
     * @param png  a PNG file of up to 256 KB and 256 x 256 pixels. The page draws it 24 pixels high; one of twice that
     *             size stays sharp on every screen
     * @return what to give to {@link Marker.Builder#icon}
     * @throws IllegalArgumentException when it is not such a file, or the name has other characters
     */
    @NotNull String addIcon(@NotNull Plugin owner, @NotNull String name, byte @NotNull [] png);
}
