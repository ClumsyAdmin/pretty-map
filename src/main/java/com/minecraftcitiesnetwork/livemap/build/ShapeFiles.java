package com.minecraftcitiesnetwork.livemap.build;

import com.minecraftcitiesnetwork.livemap.shape.BlockShapes;
import com.minecraftcitiesnetwork.livemap.store.Pack;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;

/** Keeps the block shapes on disk: for the page, and so that the kinds of block keep their numbers. */
public final class ShapeFiles {

    private final Path folder;
    private int written;
    private volatile long version;

    public ShapeFiles(@NotNull Path folder) {
        this.folder = folder;
    }

    /** The kinds of block met before, in the order of their numbers. */
    public static @NotNull List<String> known(@NotNull Path folder) throws IOException {
        Path names = folder.resolve("blocks.txt");
        return Files.exists(names) ? Files.readAllLines(names) : List.of();
    }

    /** Writes the shapes after a start. Returns whether blocks look so different that all has to be drawn anew. */
    boolean start(@NotNull BlockShapes shapes) throws IOException {
        Path mark = this.folder.resolve("looks.txt");
        List<String> was = Files.exists(mark) ? Files.readAllLines(mark) : List.of();
        save(shapes);
        if (was.size() < 2) {
            return true;
        }
        int count = Integer.parseInt(was.get(0));
        return count > shapes.count() || Long.parseLong(was.get(1)) != shapes.fingerprint(count);
    }

    /** Has to come before pieces with new kinds of block, or the page would not know them. */
    boolean saveIfGrown(@NotNull BlockShapes shapes) throws IOException {
        if (shapes.count() == this.written) {
            return false;
        }
        save(shapes);
        return true;
    }

    private void save(@NotNull BlockShapes shapes) throws IOException {
        int count = shapes.count();
        byte[] json = shapes.json().getBytes(StandardCharsets.UTF_8);
        byte[] textures = shapes.textures();
        Pack.write(this.folder.resolve("textures.gz"), Pack.zip(textures));
        Pack.write(this.folder.resolve("shapes.json.gz"), Pack.zip(json));
        Pack.write(this.folder.resolve("blocks.txt"),
                String.join("\n", shapes.names()).getBytes(StandardCharsets.UTF_8));
        Pack.write(this.folder.resolve("looks.txt"),
                (count + "\n" + shapes.fingerprint(count)).getBytes(StandardCharsets.UTF_8));
        CRC32 sum = new CRC32();
        sum.update(json);
        sum.update(textures);
        this.version = sum.getValue();
        this.written = count;
    }

    /** Is another number when the shapes are others. */
    public long version() {
        return this.version;
    }
}
