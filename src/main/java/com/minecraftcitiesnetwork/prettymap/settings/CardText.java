package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;

/**
 * What the owner of the server wants a marker to say, with places in braces for what is different in each. For modules.
 */
public record CardText(@NotNull String title, @NotNull List<String> details) {

    private static final Pattern PLACE = Pattern.compile("\\{([a-z]+)}");

    /** Empty when something that belongs into the title is not there. */
    public @NotNull String title(@NotNull Map<String, String> values) {
        return fill(this.title, values, UnaryOperator.identity());
    }

    /**
     * Leaves out each line in which something is not there, and each that only says again what the title says.
     *
     * @param safe what to do with values, so that marks in them do nothing
     */
    public @NotNull String details(@NotNull Map<String, String> values, @NotNull UnaryOperator<String> safe) {
        Set<String> told = title(values).isEmpty() ? Set.of() : places(this.title);
        return this.details.stream().filter(line -> places(line).isEmpty() || !told.containsAll(places(line)))
                .map(line -> fill(line, values, safe)).filter(line -> !line.isEmpty()).collect(Collectors.joining("\n"));
    }

    private static @NotNull Set<String> places(@NotNull String text) {
        return PLACE.matcher(text).results().map(place -> place.group(1)).collect(Collectors.toSet());
    }

    private static @NotNull String fill(@NotNull String text, @NotNull Map<String, String> values,
                                        @NotNull UnaryOperator<String> safe) {
        Matcher places = PLACE.matcher(text);
        StringBuilder filled = new StringBuilder();
        while (places.find()) {
            String value = values.getOrDefault(places.group(1), "");
            if (value.isEmpty()) {
                return "";
            }
            places.appendReplacement(filled, Matcher.quoteReplacement(safe.apply(value)));
        }
        return places.appendTail(filled).toString();
    }
}
