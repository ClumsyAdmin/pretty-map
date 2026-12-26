package com.minecraftcitiesnetwork.prettymap.player;

import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.io.IOException;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Knows who is on the map. PrettyMap itself does not: the module players does. */
public interface PlayerSource {

    /** This world is on the map, and its pages listen to the feed. Called once for each world, on the main thread. */
    void open(@NotNull World world, @NotNull LiveFeed feed);

    /** The PNG file of a face, or null when there is none with this key. Called from any thread. */
    byte @Nullable [] face(@NotNull String key) throws IOException;
}
