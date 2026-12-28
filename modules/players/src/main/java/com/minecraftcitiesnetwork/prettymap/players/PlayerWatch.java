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
                Location at = player.getLocation();
                spots.add(Spot.of(player.getUniqueId(), player.getName(),
                        this.hasFaces.getAsBoolean() ? this.faces.of(player) : null, at.getX(), at.getY(), at.getZ(), at.getYaw(),
                        doing(player)));
            }
        }
        this.news.tell(spots);
    }

    private @NotNull Doing doing(@NotNull Player player) {
        return this.choices.isPlaceOnly(player) ? Doing.ON_FOOT
                : Doing.of(player.isInsideVehicle(), player.isGliding(), player.isFlying());
    }

    private boolean isShown(@NotNull Player player) {
        // Vanish plugins mark their players this way
        return player.getGameMode() != GameMode.SPECTATOR && !player.isInvisible()
                && !this.choices.isHidden(player)
                && player.getMetadata("vanished").stream().noneMatch(MetadataValue::asBoolean);
    }
}
