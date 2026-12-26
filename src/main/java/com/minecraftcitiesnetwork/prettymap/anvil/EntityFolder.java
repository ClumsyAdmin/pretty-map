package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/** The saved entities of a world, read straight from its files. For one thread at a time. */
public final class EntityFolder {

    private static final Pattern FILE = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");

    private final Path folder;
    private final RegionFolder regions;
    private final ChunkNbt reader = new ChunkNbt();

    /** @param world where the world lies */
    public EntityFolder(@NotNull Path world) {
        this.folder = world.resolve("entities");
        this.regions = new RegionFolder(this.folder);
    }

    /**
     * Reads all chunks in whose data a name occurs. Looking for that takes far less than reading them all.
     *
     * @param found   gets each of these chunks and all entities in it
     * @param trouble gets what went wrong with a chunk or a file, which is left out
     */
    public void search(@NotNull String name, @NotNull BiConsumer<ChunkPlace, List<SavedEntity>> found,
                       @NotNull Consumer<IOException> trouble) throws IOException {
        if (Files.notExists(this.folder)) {
            return;
        }
        List<Matcher> files = new ArrayList<>();
        try (DirectoryStream<Path> all = Files.newDirectoryStream(this.folder)) {
            all.forEach(file -> files.add(FILE.matcher(file.getFileName().toString())));
        }
        byte[] wanted = name.getBytes(StandardCharsets.UTF_8);
        for (Matcher file : files) {
            if (file.matches()) {
                search(Integer.parseInt(file.group(1)), Integer.parseInt(file.group(2)), wanted, found, trouble);
            }
        }
        this.regions.close();
    }

    private void search(int regionX, int regionZ, byte @NotNull [] wanted,
                        @NotNull BiConsumer<ChunkPlace, List<SavedEntity>> found, @NotNull Consumer<IOException> trouble) {
        int[] savedAt;
        try {
            savedAt = this.regions.savedAt(regionX, regionZ);
        } catch (IOException ex) {
            trouble.accept(ex);
            return;
        }
        for (int i = 0; savedAt != null && i < savedAt.length; i++) {
            ChunkPlace chunk = new ChunkPlace(regionX * 32 + i % 32, regionZ * 32 + i / 32);
            try {
                List<SavedEntity> entities = savedAt[i] == 0 ? null : this.regions.read(chunk.x(), chunk.z(),
                        nbt -> holds(nbt, wanted) ? this.reader.entities(nbt) : List.<SavedEntity>of());
                if (entities != null && !entities.isEmpty()) {
                    found.accept(chunk, entities);
                }
            } catch (IOException ex) {
                trouble.accept(ex);
            }
        }
    }

    private static boolean holds(@NotNull ByteBuffer nbt, byte @NotNull [] wanted) {
        byte[] all = nbt.array();
        for (int i = nbt.position(), end = nbt.limit() - wanted.length; i <= end; i++) {
            int same = 0;
            while (same < wanted.length && all[i + same] == wanted[same]) {
                same++;
            }
            if (same == wanted.length) {
                return true;
            }
        }
        return false;
    }
}
