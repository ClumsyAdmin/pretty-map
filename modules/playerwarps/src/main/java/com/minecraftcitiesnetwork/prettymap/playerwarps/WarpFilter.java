package com.minecraftcitiesnetwork.prettymap.playerwarps;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/** Which warps the owner of the server wants on the map. Everything in the sets is in small letters. */
record WarpFilter(@NotNull Set<String> only, @NotNull Set<String> hide) {

    private static final String OF_SERVER = "server";

    static @NotNull WarpFilter of(@NotNull Collection<String> only, @NotNull Collection<String> hide) {
        return new WarpFilter(small(only.stream()), small(hide.stream()));
    }

    private static @NotNull Set<String> small(@NotNull Stream<String> texts) {
        return texts.map(text -> text.strip().toLowerCase(Locale.ROOT)).filter(text -> !text.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** @param worlds all names of the world */
    boolean shows(@NotNull List<String> worlds, @NotNull Place warp) {
        if (this.only.isEmpty() && this.hide.isEmpty()) {
            return true;
        }
        Set<String> about = about(worlds, warp);
        return (this.only.isEmpty() || about.stream().anyMatch(this.only::contains))
                && about.stream().noneMatch(this.hide::contains);
    }

    /** Every entry that would mean this warp. */
    private static @NotNull Set<String> about(@NotNull List<String> worlds, @NotNull Place warp) {
        List<String> owners = warp.owner() == null ? List.of(OF_SERVER) : List.of(warp.owner().toString(), warp.ownerName());
        return small(Stream.of(owners.stream(), Stream.of("warp:" + warp.command()),
                warp.categories().stream().map(category -> "category:" + category.id()),
                worlds.stream().map(world -> "world:" + world),
                worlds.stream().flatMap(world -> owners.stream().map(owner -> world + "/" + owner)))
                .flatMap(entries -> entries));
    }
}
