package com.minecraftcitiesnetwork.prettymap.griefprevention;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

/**
 * What stands in the module's config.yml.
 *
 * @param showsOwners whether everybody may see whose a claim is
 * @param showsTrusted whether everybody may see who can do what in a claim
 * @param secondsBetweenAll how often all claims are read even if nothing was heard
 */
record ClaimSettings(@NotNull String name, boolean isShownAtFirst, boolean showsOwners, boolean showsTrusted,
                     boolean showsAdminClaims, boolean showsSubdivisions, boolean hasWalls, @NotNull ClaimFilter filter,
                     @NotNull ClaimColours colours, double width, double opacity, double farthest,
                     @NotNull ClaimTexts texts, int secondsBetweenAll) {

    private static final int GOLD = 0xFAB005;
    private static final int PURPLE = 0x9C36B5;
    private static final int WHITE = 0xF1F3F5;
    private static final List<String> DETAILS = List.of("**Size:** {size}", "**Area:** {area} blocks",
            "**Subdivisions:** {subdivisions}", "**May manage:** {managers}", "**May build:** {builders}",
            "**May open containers:** {containers}", "**May enter:** {accessors}", "**Trusted:** {nobody}");

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull ClaimSettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        boolean showsOwners = file.node("owners").getBoolean(false);
        ConfigurationNode colours = file.node("colours");
        ConfigurationNode texts = file.node("texts");
        String name = file.node("name").getString("").strip();
        return new ClaimSettings(name.isEmpty() ? "Claims" : name, file.node("shown-at-first").getBoolean(false),
                showsOwners, file.node("trusted").getBoolean(false), file.node("admin-claims").getBoolean(true),
                file.node("subdivisions").getBoolean(false), file.node("walls").getBoolean(false),
                ClaimFilter.of(list(file.node("only"), List.of(), problems), list(file.node("hide"), List.of(), problems)),
                new ClaimColours(colour(colours.node("claims"), GOLD, problems),
                        colour(colours.node("admin-claims"), PURPLE, problems),
                        colour(colours.node("subdivisions"), WHITE, problems),
                        // The same colour would tell which claims belong to the same player
                        showsOwners && colours.node("one-for-each-owner").getBoolean(false),
                        colours(colours.node("of-owners"), problems), colours(colours.node("of-claims"), problems)),
                file.node("width").getDouble(2), file.node("opacity").getDouble(.25), file.node("farthest").getDouble(2500),
                new ClaimTexts(texts.node("claim").getString("Claim of {owner}, {size}"),
                        texts.node("admin-claim").getString("Administrative claim, {size}"),
                        texts.node("subdivision").getString("Part of a claim of {owner}, {size}"),
                        list(texts.node("details"), DETAILS, problems)),
                Math.max(1, file.node("read-again-after").getInt(30)));
    }

    private static @NotNull List<String> list(@NotNull ConfigurationNode from, @NotNull List<String> usual,
                                              @NotNull Consumer<String> problems) {
        try {
            return List.copyOf(from.getList(String.class, usual));
        } catch (SerializationException ex) {
            problems.accept(from.key() + " has to be a list");
            return usual;
        }
    }

    private static @NotNull Map<String, Integer> colours(@NotNull ConfigurationNode from, @NotNull Consumer<String> problems) {
        Map<String, Integer> colours = new HashMap<>();
        from.childrenMap().forEach((key, node) -> {
            Integer colour = colour(node, null, problems);
            if (colour != null) {
                colours.put(String.valueOf(key).toLowerCase(Locale.ROOT), colour);
            }
        });
        return Map.copyOf(colours);
    }

    private static @Nullable Integer colour(@NotNull ConfigurationNode from, @Nullable Integer usual,
                                            @NotNull Consumer<String> problems) {
        if (from.raw() == null) {
            return usual;
        }
        String text = from.getString("");
        if (text.matches("#[0-9a-fA-F]{6}")) {
            return Integer.valueOf(text.substring(1), 16);
        }
        problems.accept("the colour of " + from.key() + " has to look like \"#2b8a3e\", in quotes");
        return usual;
    }
}
