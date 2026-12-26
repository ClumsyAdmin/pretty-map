package com.minecraftcitiesnetwork.prettymap.player;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/** Who wants to stay off the map. The server keeps the choice with the player's own data. Main thread only. */
public final class HiddenPlayers {

    private final NamespacedKey key;

    public HiddenPlayers(@NotNull Plugin plugin) {
        this.key = new NamespacedKey(plugin, "hidden");
    }

    public boolean isHidden(@NotNull Player player) {
        return player.getPersistentDataContainer().has(this.key);
    }

    public void hide(@NotNull Player player) {
        player.getPersistentDataContainer().set(this.key, PersistentDataType.BOOLEAN, true);
    }

    public void show(@NotNull Player player) {
        player.getPersistentDataContainer().remove(this.key);
    }
}
