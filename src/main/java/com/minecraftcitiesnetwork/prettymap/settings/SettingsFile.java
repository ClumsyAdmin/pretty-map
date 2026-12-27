package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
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

    /** Writes the first file with these changes to the one that came with this version. Does nothing when there is one. */
    void writeFirst(@NotNull UnaryOperator<String> change) throws IOException {
        Path live = this.folder.resolve(this.name);
        if (Files.notExists(live)) {
            write(live, change.apply(new String(readBundled(), StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8));
        }
    }

    private byte @NotNull [] readBundled() throws IOException {
        try (InputStream in = this.bundled.get()) {
            if (in == null) {
                throw new IOException("There is no " + this.name + " in the jar");
            }
            return in.readAllBytes();
        }
    }

    /** @param older turns what an older version wrote into what this one reads. The file itself stays as it is */
    @NotNull ConfigurationNode read(@NotNull Repair older) throws IOException {
        byte[] bytes = readBundled();
        Path live = this.folder.resolve(this.name);
        write(this.folder.resolve("defaults").resolve(this.name), bytes);
        if (Files.notExists(live)) {
            write(live, bytes);
        }
        ConfigurationNode bundled = load(() -> new BufferedReader(new StringReader(new String(bytes, StandardCharsets.UTF_8))));
        // A file that is there but cannot be read is an error: its owner may have forbidden something in it
        ConfigurationNode settings = Files.notExists(live) ? bundled.copy() : load(() -> Files.newBufferedReader(live));
        older.apply(settings);
        List<String> missing = ConfigKeyGaps.missingKeys(bundled, settings);
        if (!missing.isEmpty()) {
            this.logger.warning(this.name + " is missing settings added in this version: " + missing + ". See defaults/"
                    + this.name + ".");
        }
        return settings;
    }

    /** Goes on without the file when the server may not write it: what came with this version is good enough to start with. */
    private void write(@NotNull Path file, byte @NotNull [] bytes) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, bytes);
        } catch (IOException ex) {
            this.logger.warning("The server may not write " + file + ". Make its folder belong to the user that the server "
                    + "runs as. (" + ex + ")");
        }
    }

    private static @NotNull ConfigurationNode load(@NotNull Callable<BufferedReader> source) throws IOException {
        return YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK).source(source).build().load();
    }
}
