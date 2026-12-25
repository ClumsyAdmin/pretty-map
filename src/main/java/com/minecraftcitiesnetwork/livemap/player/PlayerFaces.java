package com.minecraftcitiesnetwork.livemap.player;

import com.minecraftcitiesnetwork.livemap.skin.FaceStore;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Knows which face belongs to a player. Runs on the main thread, so it reads a profile only now and then. */
public final class PlayerFaces {

    /** Plugins can change a skin while somebody plays, so profiles are read again after this many ticks. */
    private static final int LOOK_AGAIN = 1200;

    private final FaceStore store;
    private final Map<Player, Look> looks = new WeakHashMap<>();

    /** What a player's profile said, and at which tick to read it again. */
    private record Look(@Nullable String texture, int until) {
    }

    public PlayerFaces(@NotNull FaceStore store) {
        this.store = store;
    }

    /** Empty while there is no face, or no skin at all. */
    @NotNull String of(@NotNull Player player) {
        int now = Bukkit.getCurrentTick();
        Look look = this.looks.get(player);
        if (look == null || now >= look.until) {
            // The first round is shorter by a different time for everybody, so not all are read in the same tick
            int wait = look == null ? Math.floorMod(player.getUniqueId().hashCode(), LOOK_AGAIN) : LOOK_AGAIN;
            look = new Look(FaceStore.textureIn(player.getPlayerProfile().getTextures().getSkin()), now + wait);
            this.looks.put(player, look);
        }
        return look.texture == null ? "" : Objects.requireNonNullElse(this.store.keyOf(look.texture), "");
    }
}
