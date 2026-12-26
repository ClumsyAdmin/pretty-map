package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Models and textures out of resource packs. What comes first in the list wins, as it does in the game. */
public final class Assets implements AutoCloseable {

    private static final int MOST_STATES = 100;

    private final List<Path> roots = new ArrayList<>();
    private final List<FileSystem> open = new ArrayList<>();
    /** Those asked for last: a block has many states, and all of them are in the same file. */
    private final Map<String, List<JsonObject>> lastStates = new LinkedHashMap<>(16, .75f, true) {

        @Override
        protected boolean removeEldestEntry(@NotNull Map.Entry<String, List<JsonObject>> eldest) {
            return size() > MOST_STATES;
        }
    };
    private final Map<String, JsonObject> models = new HashMap<>();
    private final Logger logger;

    /** Each pack is a folder or a zip with a folder named {@code assets} in it. */
    public Assets(@NotNull List<Path> packs, @NotNull Logger logger) throws IOException {
        this.logger = logger;
        for (Path pack : packs) {
            if (Files.isDirectory(pack)) {
                this.roots.add(pack.resolve("assets"));
            } else {
                FileSystem zip = FileSystems.newFileSystem(pack);
                this.open.add(zip);
                this.roots.add(zip.getPath("assets"));
            }
        }
    }

    /** All versions of a file, the winning one first. */
    @NotNull List<JsonObject> blockStates(@NotNull String block) {
        return this.lastStates.computeIfAbsent(block, this::readBlockStates);
    }

    private @NotNull List<JsonObject> readBlockStates(@NotNull String block) {
        List<JsonObject> found = new ArrayList<>();
        for (Path root : this.roots) {
            JsonObject json = json(root.resolve(path("blockstates", block, ".json")));
            if (json != null) {
                found.add(json);
            }
        }
        return found;
    }

    @Nullable JsonObject model(@NotNull String id) {
        if (!this.models.containsKey(id)) {
            JsonObject found = null;
            for (int i = 0; i < this.roots.size() && found == null; i++) {
                found = json(this.roots.get(i).resolve(path("models", id, ".json")));
            }
            this.models.put(id, found);
        }
        return this.models.get(id);
    }

    @Nullable Texture texture(@NotNull String id) {
        for (Path root : this.roots) {
            Path file = root.resolve(path("textures", id, ".png"));
            if (Files.exists(file)) {
                try {
                    boolean moves = Files.exists(root.resolve(path("textures", id, ".png.mcmeta")));
                    return Texture.read(Files.readAllBytes(file), moves);
                } catch (IOException | RuntimeException ex) {
                    this.logger.warning("The texture " + id + " cannot be read and stays empty: " + ex.getMessage());
                }
            }
        }
        return null;
    }

    private static @NotNull String path(@NotNull String kind, @NotNull String id, @NotNull String ending) {
        int colon = id.indexOf(':');
        return (colon < 0 ? "minecraft" : id.substring(0, colon)) + "/" + kind + "/" + id.substring(colon + 1) + ending;
    }

    private @Nullable JsonObject json(@NotNull Path file) {
        if (Files.notExists(file)) {
            return null;
        }
        try {
            return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException | JsonParseException | IllegalStateException ex) {
            this.logger.warning("Left out " + file + ", which cannot be read: " + ex.getMessage());
            return null;
        }
    }

    @Override
    public void close() throws IOException {
        for (FileSystem zip : this.open) {
            zip.close();
        }
    }
}
