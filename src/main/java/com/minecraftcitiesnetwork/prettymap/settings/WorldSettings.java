package com.minecraftcitiesnetwork.prettymap.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** A world on the map, and the round piece of it that is shown. */
@ConfigSerializable
public record WorldSettings(
        @Setting("world") @Required @NotNull String world,
        @Setting("title") @Nullable String title,
        @Setting("middle-x") int middleX,
        @Setting("middle-z") int middleZ,
        @Setting("radius") int radius,
        @Setting("start") @Nullable StartSettings start
) {

    private static final int DEFAULT_RADIUS = 3000;
    private static final int LARGEST_RADIUS = 30_000;

    public WorldSettings {
        title = title == null ? world : title;
        start = start == null ? StartSettings.WHOLE_WORLD : start;
        // A number that is missing arrives as 0
        radius = radius <= 0 ? DEFAULT_RADIUS : Math.min(LARGEST_RADIUS, radius);
    }
}
