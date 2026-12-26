package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/** Reads settings.yml. */
public final class SettingsLoader {

    private static final String FILE = "settings.yml";
    private static final String WORLDS = "worlds";
    private static final String ALIASES = "aliases";
    private static final List<String> DEFAULT_ALIASES = List.of("map");
    /** Until version 0.1 there was one world, and these stood on their own. */
    private static final List<String> SINGLE_WORLD = List.of("world", "middle-x", "middle-z", "radius");

    private final SettingsFile file;

    public SettingsLoader(@NotNull Path folder, @NotNull Logger logger) {
        this.file = new SettingsFile(folder, FILE, () -> SettingsLoader.class.getResourceAsStream("/" + FILE), logger);
    }

    public @NotNull PrettyMapSettings load() throws IOException {
        ConfigurationNode written = this.file.read(SettingsLoader::takeSingleWorld);
        // A list that is missing would arrive as an empty one, which stands for no other name
        if (written.node(ALIASES).virtual()) {
            written.node(ALIASES).setList(String.class, DEFAULT_ALIASES);
        }
        PrettyMapSettings settings = written.get(PrettyMapSettings.class);
        if (settings == null) {
            throw new IOException(FILE + " is empty");
        }
        return settings;
    }

    /** Turns the settings of an old file into a list with one world. */
    private static void takeSingleWorld(@NotNull ConfigurationNode operator) throws IOException {
        if (!operator.node(WORLDS).virtual() || operator.node("world").virtual()) {
            return;
        }
        ConfigurationNode only = operator.node(WORLDS).appendListNode();
        for (String key : SINGLE_WORLD) {
            only.node(key).from(operator.node(key));
        }
    }
}
