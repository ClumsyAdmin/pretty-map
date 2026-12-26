package com.minecraftcitiesnetwork.prettymap.player;

import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import com.minecraftcitiesnetwork.prettymap.web.People;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The place for whoever knows where players are. While it is empty, pages have nothing about players. */
public final class PlayerSlot implements People {

    /** Main thread only. */
    private final Map<World, LiveFeed> worlds = new LinkedHashMap<>();
    private volatile PlayerSource source;

    /** Main thread only. */
    public void fill(@NotNull PlayerSource source) {
        if (this.source != null) {
            throw new IllegalStateException("Something else shows players already");
        }
        this.source = source;
        this.worlds.forEach(source::open);
    }

    /** Takes everybody off the map. Main thread only. */
    public void empty() {
        this.source = null;
        this.worlds.values().forEach(feed -> feed.sendPlayers("[]"));
    }

    /** A world is on the map now. Main thread only. */
    public void open(@NotNull World world, @NotNull LiveFeed feed) {
        this.worlds.put(world, feed);
        PlayerSource now = this.source;
        if (now != null) {
            now.open(world, feed);
        }
    }

    @Override
    public boolean areShown() {
        return this.source != null;
    }

    @Override
    public byte @Nullable [] face(@NotNull String key) throws IOException {
        PlayerSource now = this.source;
        return now == null ? null : now.face(key);
    }
}
