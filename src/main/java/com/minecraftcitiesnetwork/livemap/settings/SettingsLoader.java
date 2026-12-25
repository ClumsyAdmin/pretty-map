package com.minecraftcitiesnetwork.livemap.settings;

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

    private final Path folder;
    private final Logger logger;

    public SettingsLoader(@NotNull Path folder, @NotNull Logger logger) {
        this.folder = folder;
        this.logger = logger;
    }

    public @NotNull LiveMapSettings load() throws IOException {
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
        List<String> missing = ConfigKeyGaps.missingKeys(read(reference), operator);
        if (!missing.isEmpty()) {
            this.logger.warning(FILE + " is missing settings added in this version: " + missing + ". See defaults/"
                    + FILE + ".");
        }
        LiveMapSettings settings = operator.get(LiveMapSettings.class);
        if (settings == null) {
            throw new IOException(FILE + " is empty");
        }
        return settings;
    }

    private static @NotNull ConfigurationNode read(@NotNull Path file) throws IOException {
        return YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK).path(file).build().load();
    }
}
