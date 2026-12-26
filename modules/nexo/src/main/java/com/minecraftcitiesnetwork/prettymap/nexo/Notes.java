package com.minecraftcitiesnetwork.prettymap.nexo;

import java.io.IOException;
import java.util.Set;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.jetbrains.annotations.NotNull;

/** Those of the notes on a piece of furniture that say how it looks. */
final class Notes {

    private static final String NEXO = "nexo";
    /** How far a plant has grown changes all the time, and what somebody put into furniture can be a lot. */
    private static final Set<String> UNSEEN = Set.of("evolution", "storage", "personal_storage", "music_disc", "display_name");

    private Notes() {
    }

    static @NotNull Piece.Values of(@NotNull PersistentDataContainer all) throws IOException {
        PersistentDataContainer seen = all.getAdapterContext().newPersistentDataContainer();
        all.copyTo(seen, true);
        for (NamespacedKey key : all.getKeys()) {
            if (!key.getNamespace().equals(NEXO) || UNSEEN.contains(key.getKey())) {
                seen.remove(key);
            }
        }
        return new Piece.Values(seen.serializeToBytes());
    }
}
