package com.minecraftcitiesnetwork.prettymap.griefprevention;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Which claims the owner of the server wants on the map. Everything in the sets is in small letters. */
record ClaimFilter(@NotNull Set<String> only, @NotNull Set<String> hide) {

    private static final String WORLD = "world:";
    private static final String NOBODY = "administrator";

    static @NotNull ClaimFilter of(@NotNull Collection<String> only, @NotNull Collection<String> hide) {
        return new ClaimFilter(small(only), small(hide));
    }

    private static @NotNull Set<String> small(@NotNull Collection<String> entries) {
        return entries.stream().map(entry -> entry.strip().toLowerCase(Locale.ROOT)).filter(entry -> !entry.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * @param worlds all names of the world
     * @param owner null for an administrative claim
     */
    boolean shows(@NotNull List<String> worlds, @Nullable UUID owner, @NotNull Names names) {
        if (this.only.isEmpty() && this.hide.isEmpty()) {
            return true;
        }
        List<String> owners = owner == null ? List.of(NOBODY)
                : List.of(owner.toString(), names.of(owner).orElse("").toLowerCase(Locale.ROOT));
        return (this.only.isEmpty() || names(this.only, worlds, owners)) && !names(this.hide, worlds, owners);
    }

    private static boolean names(@NotNull Set<String> entries, @NotNull List<String> worlds, @NotNull List<String> owners) {
        return owners.stream().anyMatch(entries::contains) || worlds.stream().map(world -> world.toLowerCase(Locale.ROOT))
                .anyMatch(world -> entries.contains(WORLD + world)
                        || owners.stream().anyMatch(owner -> entries.contains(world + "/" + owner)));
    }
}
