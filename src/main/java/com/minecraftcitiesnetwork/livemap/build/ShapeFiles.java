package com.minecraftcitiesnetwork.livemap.build;

import com.minecraftcitiesnetwork.livemap.shape.BlockShapes;
import com.minecraftcitiesnetwork.livemap.store.GrowingFile;
import com.minecraftcitiesnetwork.livemap.store.MapFile;
import com.minecraftcitiesnetwork.livemap.store.Pack;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Keeps the block shapes: for the page, and so that the kinds of block keep their numbers. */
public final class ShapeFiles {

    private final Path folder;
    private final GrowingFile shapesFile;
    private final GrowingFile texturesFile;
    /** How many kinds the names on disk and the page know. */
    private int written;
    private boolean isSaved;
    private volatile long version;

    public ShapeFiles(@NotNull Path folder) {
        this.folder = folder;
        this.shapesFile = new GrowingFile(folder.resolve("shapes.json.gz"));
        this.texturesFile = new GrowingFile(folder.resolve("textures.gz"));
    }

    /** The kinds of block met before, in the order of their numbers. */
    public static @NotNull List<String> known(@NotNull Path folder) throws IOException {
        Path names = names(folder);
        return Files.exists(names) ? Files.readAllLines(names) : List.of();
    }

    private static @NotNull Path names(@NotNull Path folder) {
        return folder.resolve("blocks.txt");
    }

    private @NotNull Path looks() {
        return this.folder.resolve("looks.txt");
    }

    /** Writes the shapes after a start. Returns whether blocks look so different that all has to be drawn anew. */
    boolean start(@NotNull BlockShapes shapes) throws IOException {
        List<String> was = Files.exists(looks()) ? Files.readAllLines(looks()) : List.of();
        Pack.write(names(this.folder), (String.join("\n", shapes.names()) + "\n").getBytes(StandardCharsets.UTF_8));
        show(shapes);
        saveAll(shapes);
        if (was.size() < 2) {
            return true;
        }
        int count = Integer.parseInt(was.get(0));
        return count > shapes.count() || Long.parseLong(was.get(1)) != shapes.fingerprint(count);
    }

    /** Has to come before pieces with new kinds of block, or the page would not know them. */
    boolean showIfGrown(@NotNull BlockShapes shapes) throws IOException {
        if (shapes.count() == this.written) {
            return false;
        }
        // A number must never get lost once a piece uses it. The rest can be worked out again
        List<String> names = shapes.names();
        Files.writeString(names(this.folder), String.join("\n", names.subList(this.written, names.size())) + "\n",
                StandardOpenOption.APPEND);
        show(shapes);
        return true;
    }

    private void show(@NotNull BlockShapes shapes) throws IOException {
        int count = shapes.count();
        byte[] json = shapes.json().getBytes(StandardCharsets.UTF_8);
        byte[] textures = shapes.textures();
        CRC32 sum = new CRC32();
        sum.update(json);
        sum.update(textures);
        this.shapesFile.show(sum.getValue(), json);
        this.texturesFile.show(sum.getValue(), textures);
        this.version = sum.getValue();
        this.written = count;
        this.isSaved = false;
    }

    /** Writes everything to disk that is not there yet. */
    void save(@NotNull BlockShapes shapes) throws IOException {
        if (!this.isSaved) {
            saveAll(shapes);
        }
    }

    private void saveAll(@NotNull BlockShapes shapes) throws IOException {
        this.shapesFile.save();
        this.texturesFile.save();
        Pack.write(looks(), (this.written + "\n" + shapes.fingerprint(this.written)).getBytes(StandardCharsets.UTF_8));
        this.isSaved = true;
    }

    /** Is another number when the shapes are others. */
    public long version() {
        return this.version;
    }

    /** One of the two files for a page, or null when it is not there yet. The version before may be all it needs. */
    public @Nullable MapFile read(@NotNull String name, long wanted, long has) throws IOException {
        return (name.equals("textures.gz") ? this.texturesFile : this.shapesFile).read(wanted, has);
    }
}
