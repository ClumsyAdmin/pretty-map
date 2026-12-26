package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/** Reads settings.yml. Writes it once when there is none, and never touches it again. */
public final class SettingsLoader {

    private static final String FILE = "settings.yml";
    private static final String WORLDS = "worlds";
    /** Until version 0.1 there was one world, and these stood on their own. */
    private static final List<String> SINGLE_WORLD = List.of("world", "middle-x", "middle-z", "radius");

    private final Path folder;
    private final Logger logger;

    public SettingsLoader(@NotNull Path folder, @NotNull Logger logger) {
        this.folder = folder;
        this.logger = logger;
    }

    public @NotNull PrettyMapSettings load() throws IOException {
        Path live = this.folder.resolve(FILE);
        Path reference = this.folder.resolve("defaults").resolve(FILE);
        Files.createDirectories(reference.getParent());
        try (InputStream bundled = SettingsLoader.class.getResourceAsStream("/" + FILE)) {
            if (bundled == null) {
                throw new IOException("There is no " + FILE + " in the plugin");
            }
            byte[] bytes = bundled.readAllBytes();
            Files.write(reference, bytes);
            if (Files.notExists(live)) {
                Files.write(live, bytes);
            }
        }
        ConfigurationNode operator = read(live);
        if (operator.node(WORLDS).virtual()) {
            takeSingleWorld(operator);
        }
        List<String> missing = ConfigKeyGaps.missingKeys(read(reference), operator);
        if (!missing.isEmpty()) {
            this.logger.warning(FILE + " is missing settings added in this version: " + missing + ". See defaults/"
                    + FILE + ".");
        }
        PrettyMapSettings settings = operator.get(PrettyMapSettings.class);
        if (settings == null) {
            throw new IOException(FILE + " is empty");
        }
        return settings;
    }

    /** Turns the settings of an old file into a list with one world. The file itself stays as it is. */
    private static void takeSingleWorld(@NotNull ConfigurationNode operator) throws IOException {
        if (operator.node("world").virtual()) {
            return;
        }
        ConfigurationNode only = operator.node(WORLDS).appendListNode();
        for (String key : SINGLE_WORLD) {
            only.node(key).from(operator.node(key));
        }
    }

    private static @NotNull ConfigurationNode read(@NotNull Path file) throws IOException {
        return YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK).path(file).build().load();
    }
}
