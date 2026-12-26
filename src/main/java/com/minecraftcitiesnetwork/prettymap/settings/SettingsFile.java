package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/**
 * A file that belongs to the owner of the server. Written once when there is none, and never touched again. The folder
 * defaults beside it has the one that came with this version.
 *
 * @param bundled opens the file that came with the plugin or module
 */
public record SettingsFile(@NotNull Path folder, @NotNull String name,
                           @NotNull Supplier<@Nullable InputStream> bundled, @NotNull Logger logger) {

    @FunctionalInterface
    interface Repair {
        void apply(@NotNull ConfigurationNode settings) throws IOException;
    }

    public @NotNull ConfigurationNode read() throws IOException {
        return read(settings -> { });
    }

    /** @param older turns what an older version wrote into what this one reads. The file itself stays as it is */
    @NotNull ConfigurationNode read(@NotNull Repair older) throws IOException {
        Path live = this.folder.resolve(this.name);
        Path reference = this.folder.resolve("defaults").resolve(this.name);
        Files.createDirectories(reference.getParent());
        try (InputStream in = this.bundled.get()) {
            if (in == null) {
                throw new IOException("There is no " + this.name + " in the jar");
            }
            byte[] bytes = in.readAllBytes();
            Files.write(reference, bytes);
            if (Files.notExists(live)) {
                Files.write(live, bytes);
            }
        }
        ConfigurationNode settings = load(live);
        older.apply(settings);
        List<String> missing = ConfigKeyGaps.missingKeys(load(reference), settings);
        if (!missing.isEmpty()) {
            this.logger.warning(this.name + " is missing settings added in this version: " + missing + ". See defaults/"
                    + this.name + ".");
        }
        return settings;
    }

    private static @NotNull ConfigurationNode load(@NotNull Path file) throws IOException {
        return YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK).path(file).build().load();
    }
}
