package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * An entity as it was saved.
 *
 * @param facts  its {@link #FACTS}, those that it has: numbers, texts, lists and maps by their names
 * @param values what plugins have noted on it, as Bukkit's containers for such data read it. Empty for nothing
 */
public record SavedEntity(@NotNull Map<String, Object> facts, byte @NotNull [] values) {

    static final Set<String> FACTS = Set.of("id", "Pos", "Rotation", "transformation");

    /** The numbers of a list, or none. */
    public double @NotNull [] numbers(@NotNull String fact) {
        return this.facts.get(fact) instanceof List<?> list
                ? list.stream().mapToDouble(number -> ((Number) number).doubleValue()).toArray() : new double[0];
    }
}
