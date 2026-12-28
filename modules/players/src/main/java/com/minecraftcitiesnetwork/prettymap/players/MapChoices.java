package com.minecraftcitiesnetwork.prettymap.players;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/** How much each player lets the map show of them. The server keeps the choice with the player's own data. Main thread only. */
final class MapChoices {

    private final NamespacedKey hidden;
    private final NamespacedKey placeOnly;

    MapChoices(@NotNull Plugin plugin) {
        this.hidden = new NamespacedKey(plugin, "hidden");
        this.placeOnly = new NamespacedKey(plugin, "place-only");
    }

    public boolean isHidden(@NotNull Player player) {
        return player.getPersistentDataContainer().has(this.hidden);
    }

    /** Whether the map must not tell that they fly, glide or ride. */
    public boolean isPlaceOnly(@NotNull Player player) {
        return player.getPersistentDataContainer().has(this.placeOnly);
    }

    public void hide(@NotNull Player player) {
        player.getPersistentDataContainer().set(this.hidden, PersistentDataType.BOOLEAN, true);
    }

    public void showPlace(@NotNull Player player) {
        player.getPersistentDataContainer().remove(this.hidden);
        player.getPersistentDataContainer().set(this.placeOnly, PersistentDataType.BOOLEAN, true);
    }

    public void showAll(@NotNull Player player) {
        player.getPersistentDataContainer().remove(this.hidden);
        player.getPersistentDataContainer().remove(this.placeOnly);
    }
}
