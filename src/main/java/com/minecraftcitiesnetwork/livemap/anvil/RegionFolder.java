package com.minecraftcitiesnetwork.livemap.anvil;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.GZIPInputStream;
import java.util.zip.Inflater;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The saved chunks of a world, read straight from its region files. The server may write to them at the same time, so
 * a chunk counts only when its entry in the file's index was the same before and after reading it.
 */
public final class RegionFolder {

    public static final int CHUNKS = 1024;
    private static final int SECTOR = 4096;
    private static final int TRIES = 4;
    private static final int OUTSIDE = 128;

    private final Path folder;

    public RegionFolder(@NotNull Path folder) {
        this.folder = folder;
    }

    public @NotNull Path file(int regionX, int regionZ) {
        return this.folder.resolve("r." + regionX + "." + regionZ + ".mca");
    }

    /** When each chunk of a region was last saved, in seconds. Zero: never. Null: there is no such region. */
    public int @Nullable [] savedAt(int regionX, int regionZ) throws IOException {
        try (FileChannel file = FileChannel.open(file(regionX, regionZ), StandardOpenOption.READ)) {
            ByteBuffer index = read(file, 0, SECTOR * 2);
            if (index == null) {
                return null;
            }
            int[] times = new int[CHUNKS];
            for (int i = 0; i < CHUNKS; i++) {
                times[i] = index.getInt(i * 4) == 0 ? 0 : index.getInt(SECTOR + i * 4);
            }
            return times;
        } catch (NoSuchFileException ex) {
            return null;
        }
    }

    /** The blocks of a chunk, or null when it has not been saved yet. */
    public @Nullable List<ChunkSection> chunk(int chunkX, int chunkZ) throws IOException {
        Path path = file(chunkX >> 5, chunkZ >> 5);
        if (Files.notExists(path)) {
            return null;
        }
        try (FileChannel file = FileChannel.open(path, StandardOpenOption.READ)) {
            return chunk(file, chunkX, chunkZ);
        }
    }

    private @Nullable List<ChunkSection> chunk(@NotNull FileChannel file, int chunkX, int chunkZ) throws IOException {
        long place = ((chunkX & 31) + (chunkZ & 31) * 32) * 4L;
        IOException last = null;
        for (int i = 0; i < TRIES; i++) {
            ByteBuffer before = read(file, place, 4);
            if (before == null || before.getInt(0) == 0) {
                return null;
            }
            int entry = before.getInt(0);
            try {
                byte[] nbt = content(file, (entry >>> 8) * (long) SECTOR, chunkX, chunkZ);
                ByteBuffer after = read(file, place, 4);
                if (after != null && after.getInt(0) == entry) {
                    return nbt == null ? null : ChunkNbt.sections(nbt);
                }
            } catch (IOException | RuntimeException ex) {
                // Most likely caught in the middle of being saved: look again.
                last = new IOException("Could not read chunk " + chunkX + ", " + chunkZ, ex);
            }
            pause();
        }
        throw last != null ? last : new IOException("Chunk " + chunkX + ", " + chunkZ + " keeps changing");
    }

    private byte @Nullable [] content(@NotNull FileChannel file, long from, int chunkX, int chunkZ)
            throws IOException {
        ByteBuffer head = read(file, from, 5);
        if (head == null) {
            throw new IOException("The file ends too early");
        }
        int length = head.getInt(0) - 1;
        int packing = head.get(4) & 0xff;
        if (length < 0) {
            return null;
        }
        byte[] packed;
        if ((packing & OUTSIDE) != 0) {
            packed = Files.readAllBytes(this.folder.resolve("c." + chunkX + "." + chunkZ + ".mcc"));
        } else {
            ByteBuffer body = length == 0 ? null : read(file, from + 5, length);
            if (body == null) {
                return null;
            }
            packed = body.array();
        }
        return switch (packing & ~OUTSIDE) {
            case 1 -> new GZIPInputStream(new ByteArrayInputStream(packed), SECTOR * 4).readAllBytes();
            case 2 -> inflate(packed);
            case 3 -> packed;
            default -> throw new IOException("Chunks packed in way " + packing + " cannot be read. Set"
                    + " region-file-compression in server.properties to deflate");
        };
    }

    private static byte @NotNull [] inflate(byte @NotNull [] packed) throws IOException {
        byte[] out = new byte[Math.max(1 << 16, packed.length * 8)];
        int length = 0;
        try (Inflater inflater = new Inflater()) {
            inflater.setInput(packed);
            while (!inflater.finished()) {
                if (length == out.length) {
                    out = Arrays.copyOf(out, length * 2);
                }
                int more = inflater.inflate(out, length, out.length - length);
                if (more == 0 && !inflater.finished()) {
                    throw new IOException("The chunk ends too early");
                }
                length += more;
            }
        } catch (DataFormatException ex) {
            throw new IOException("The chunk is damaged", ex);
        }
        return out;
    }

    private static @Nullable ByteBuffer read(@NotNull FileChannel file, long from, int length) throws IOException {
        if (length < 0 || from + length > file.size() + SECTOR) {
            throw new IOException("A place outside the file");
        }
        ByteBuffer buffer = ByteBuffer.allocate(length);
        while (buffer.hasRemaining()) {
            if (file.read(buffer, from + buffer.position()) < 0) {
                return null;
            }
        }
        return buffer;
    }

    private static void pause() throws IOException {
        try {
            Thread.sleep(20);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Stopped while reading", ex);
        }
    }
}
