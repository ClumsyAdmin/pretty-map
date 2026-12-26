package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** What stands in settings.yml. */
@ConfigSerializable
public record PrettyMapSettings(
        @Setting("accept-mojang-download") boolean acceptMojangDownload,
        @Setting("worlds") @Required @NotNull List<WorldSettings> worlds,
        @Setting("title") @Required @NotNull String title,
        @Setting("address") @Required @NotNull String address,
        @Setting("port") int port,
        @Setting("core-percent") int corePercent,
        @Setting("resource-packs") @Required @NotNull List<String> resourcePacks,
        @Setting("show-players") boolean showPlayers,
        @Setting("player-faces") boolean playerFaces
) {

    private static final int DEFAULT_PORT = 8110;
    private static final int DEFAULT_PERCENT = 50;
    /** Only one thread draws, and those that read for it do not need as much as it does. */
    private static final int MOST_PERCENT = 200;

    public PrettyMapSettings {
        // A number that is missing arrives as 0
        port = port <= 0 ? DEFAULT_PORT : port;
        corePercent = corePercent <= 0 ? DEFAULT_PERCENT : Math.min(MOST_PERCENT, corePercent);
        worlds = List.copyOf(worlds);
        resourcePacks = List.copyOf(resourcePacks);
    }
}
