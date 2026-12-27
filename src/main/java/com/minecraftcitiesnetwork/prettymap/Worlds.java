package com.minecraftcitiesnetwork.prettymap;

import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.settings.WorldSettings;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds out what the map has to know about the server's worlds. Main thread only. */
final class Worlds {

    private Worlds() {
    }

    /** By its name, as {@code world_nether}, or by its key, as {@code minecraft:the_nether}. */
    static @Nullable World find(@NotNull Server server, @NotNull String name) {
        World world = server.getWorld(name);
        NamespacedKey key = world == null ? NamespacedKey.fromString(name) : null;
        return key == null ? world : server.getWorld(key);
    }

    static @NotNull MapWorld describe(@NotNull World world, @NotNull WorldSettings settings) {
        MapArea area = new MapArea(settings.middleX(), settings.middleZ(), settings.radius(), settings.radiusZ(),
                world.getSeaLevel());
        return new MapWorld(idOf(world), settings.title(),
                world.getWorldPath().resolve("region"), area, kind(world));
    }

    static @NotNull String idOf(@NotNull World world) {
        return MapWorld.idOf(world.getKey().getNamespace(), world.getKey().getKey());
    }

    private static @NotNull WorldKind kind(@NotNull World world) {
        if (world.hasCeiling()) {
            return WorldKind.ROOFED;
        }
        return world.getEnvironment() == World.Environment.THE_END ? WorldKind.FLOATING : WorldKind.LAND;
    }
}
