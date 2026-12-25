package com.minecraftcitiesnetwork.livemap.settings;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** What stands in settings.yml. */
@ConfigSerializable
public record LiveMapSettings(
        @Setting("accept-mojang-download") boolean acceptMojangDownload,
        @Setting("world") @Required @NotNull String world,
        @Setting("middle-x") int middleX,
        @Setting("middle-z") int middleZ,
        @Setting("radius") int radius,
        @Setting("title") @Required @NotNull String title,
        @Setting("address") @Required @NotNull String address,
        @Setting("port") int port,
        @Setting("core-percent") int corePercent,
        @Setting("resource-packs") @Required @NotNull List<String> resourcePacks,
        @Setting("show-players") boolean showPlayers,
        @Setting("player-faces") boolean playerFaces
) {

    private static final int DEFAULT_RADIUS = 3000;
    private static final int LARGEST_RADIUS = 30_000;
    private static final int DEFAULT_PORT = 8110;
    private static final int DEFAULT_PERCENT = 50;

    public LiveMapSettings {
        // A number that is missing arrives as 0
        radius = radius <= 0 ? DEFAULT_RADIUS : Math.min(LARGEST_RADIUS, radius);
        port = port <= 0 ? DEFAULT_PORT : port;
        corePercent = corePercent <= 0 ? DEFAULT_PERCENT : Math.min(100, corePercent);
        resourcePacks = List.copyOf(resourcePacks);
    }
}
