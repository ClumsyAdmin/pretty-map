package com.minecraftcitiesnetwork.prettymap.players;

import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;
import org.jetbrains.annotations.NotNull;

/** Tells open pages once a second where players are. Runs on the main thread, and only while somebody looks. */
final class PlayerWatch implements Runnable {

    private final World world;
    private final LiveFeed feed;
    private final MapChoices choices;
    private final PlayerFaces faces;
    private final BooleanSupplier hasFaces;
    private final PlayerNews news;

    /** @param hasFaces whether names have a face beside them. May change at any time */
    PlayerWatch(@NotNull World world, @NotNull LiveFeed feed, @NotNull MapChoices choices,
                       @NotNull PlayerFaces faces, @NotNull BooleanSupplier hasFaces) {
        this.world = world;
        this.feed = feed;
        this.choices = choices;
        this.faces = faces;
        this.hasFaces = hasFaces;
        this.news = new PlayerNews(feed);
    }

    @Override
    public void run() {
        if (!this.feed.isWatched()) {
            this.news.forget();
            return;
        }
        List<Spot> spots = new ArrayList<>();
        for (Player player : this.world.getPlayers()) {
            if (isShown(player)) {
                spots.add(spot(player));
            }
        }
        this.news.tell(spots);
    }

    private @NotNull Spot spot(@NotNull Player player) {
        Location at = player.getLocation();
        String face = this.hasFaces.getAsBoolean() ? this.faces.of(player) : null;
        if (this.choices.isPinOnly(player)) {
            return Spot.pin(player.getUniqueId(), player.getName(), face, at.getX(), top(at), at.getZ());
        }
        return Spot.of(player.getUniqueId(), player.getName(), face, at.getX(), at.getY(), at.getZ(), at.getYaw(),
                Doing.of(player.isInsideVehicle(), player.isGliding(), player.isFlying()));
    }

    /** The height of the ground or roof there, and under a ceiling that of the floor below. */
    private int top(@NotNull Location at) {
        int x = at.getBlockX();
        int z = at.getBlockZ();
        if (!this.world.hasCeiling()) {
            return this.world.getHighestBlockYAt(x, z) + 1;
        }
        int y = Math.min(at.getBlockY(), this.world.getMaxHeight());
        while (y > this.world.getMinHeight() && this.world.getBlockAt(x, y - 1, z).isPassable()) {
            y--;
        }
        return y;
    }

    private boolean isShown(@NotNull Player player) {
        // Vanish plugins mark their players this way
        return player.getGameMode() != GameMode.SPECTATOR && !player.isInvisible()
                && !this.choices.isHidden(player)
                && player.getMetadata("vanished").stream().noneMatch(MetadataValue::asBoolean);
    }
}
