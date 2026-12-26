package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.zip.DataFormatException;
import java.util.zip.GZIPInputStream;
import java.util.zip.Inflater;
import net.jpountz.lz4.LZ4BlockInputStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The saved chunks of a world, read straight from its region files. The server may write to them at the same time, so
 * a chunk counts only when its entry in the file's index was the same before and after reading it. For one thread at a
 * time: a world has many thousand chunks, so the room for reading them is used again and again.
 */
public final class RegionFolder {

    public static final int CHUNKS = 1024;
    private static final int SECTOR = 4096;
    private static final int TRIES = 4;
    private static final int OUTSIDE = 128;

    private final Path folder;
    private final ChunkNbt reader = new ChunkNbt();
    private byte[] packed = new byte[1 << 16];
    private byte[] unpacked = new byte[1 << 19];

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
        return read(chunkX, chunkZ, this.reader::sections);
    }

    /**
     * Gives the unpacked data of a chunk to a reader and returns what that makes of it, or null when there is no such
     * chunk. The reader may be asked twice, and must not keep the data.
     */
    <T> @Nullable T read(int chunkX, int chunkZ, @NotNull Function<ByteBuffer, T> reader) throws IOException {
        Path path = file(chunkX >> 5, chunkZ >> 5);
        if (Files.notExists(path)) {
            return null;
        }
        try (FileChannel file = FileChannel.open(path, StandardOpenOption.READ)) {
            return read(file, chunkX, chunkZ, reader);
        }
    }

    private <T> @Nullable T read(@NotNull FileChannel file, int chunkX, int chunkZ,
                                 @NotNull Function<ByteBuffer, T> reader) throws IOException {
        long place = ((chunkX & 31) + (chunkZ & 31) * 32) * 4L;
        IOException last = null;
        for (int i = 0; i < TRIES; i++) {
            ByteBuffer before = read(file, place, 4);
            if (before == null || before.getInt(0) == 0) {
                return null;
            }
            int entry = before.getInt(0);
            try {
                ByteBuffer nbt = content(file, (entry >>> 8) * (long) SECTOR, chunkX, chunkZ);
                ByteBuffer after = read(file, place, 4);
                if (after != null && after.getInt(0) == entry) {
                    return nbt == null ? null : reader.apply(nbt);
                }
            } catch (IOException | RuntimeException ex) {
                // Most likely caught in the middle of being saved: look again.
                last = new IOException("Could not read chunk " + chunkX + ", " + chunkZ, ex);
            }
            pause();
        }
        throw last != null ? last : new IOException("Chunk " + chunkX + ", " + chunkZ + " keeps changing");
    }

    private @Nullable ByteBuffer content(@NotNull FileChannel file, long from, int chunkX, int chunkZ)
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
        ByteBuffer body;
        if ((packing & OUTSIDE) != 0) {
            body = ByteBuffer.wrap(Files.readAllBytes(this.folder.resolve("c." + chunkX + "." + chunkZ + ".mcc")));
        } else {
            checkPlace(file, from + 5, length);
            if (length > this.packed.length) {
                this.packed = new byte[length * 2];
            }
            body = length == 0 ? null : read(file, from + 5, ByteBuffer.wrap(this.packed, 0, length));
        }
        if (body == null) {
            return null;
        }
        return switch (packing & ~OUTSIDE) {
            case 1 -> unpack(new GZIPInputStream(new ByteArrayInputStream(body.array(), 0, body.limit()), SECTOR * 4));
            case 2 -> inflate(body);
            case 3 -> body.rewind();
            case 4 -> unpack(LZ4BlockInputStream.newBuilder()
                    .build(new ByteArrayInputStream(body.array(), 0, body.limit())));
            default -> throw new IOException("Chunks packed in way " + packing + " cannot be read. Set"
                    + " region-file-compression in server.properties to deflate");
        };
    }

    private @NotNull ByteBuffer unpack(@NotNull InputStream in) throws IOException {
        int length = 0;
        try (in) {
            for (int more = 0; more >= 0; more = in.read(this.unpacked, length, this.unpacked.length - length)) {
                length += more;
                if (length == this.unpacked.length) {
                    this.unpacked = Arrays.copyOf(this.unpacked, length * 2);
                }
            }
        }
        return ByteBuffer.wrap(this.unpacked, 0, length);
    }

    private @NotNull ByteBuffer inflate(@NotNull ByteBuffer body) throws IOException {
        int length = 0;
        try (Inflater inflater = new Inflater()) {
            inflater.setInput(body.array(), 0, body.limit());
            while (!inflater.finished()) {
                if (length == this.unpacked.length) {
                    this.unpacked = Arrays.copyOf(this.unpacked, length * 2);
                }
                int more = inflater.inflate(this.unpacked, length, this.unpacked.length - length);
                if (more == 0 && !inflater.finished()) {
                    throw new IOException("The chunk ends too early");
                }
                length += more;
            }
        } catch (DataFormatException ex) {
            throw new IOException("The chunk is damaged", ex);
        }
        return ByteBuffer.wrap(this.unpacked, 0, length);
    }

    private static @Nullable ByteBuffer read(@NotNull FileChannel file, long from, int length) throws IOException {
        checkPlace(file, from, length);
        return read(file, from, ByteBuffer.allocate(length));
    }

    private static void checkPlace(@NotNull FileChannel file, long from, int length) throws IOException {
        if (length < 0 || from + length > file.size() + SECTOR) {
            throw new IOException("A place outside the file");
        }
    }

    private static @Nullable ByteBuffer read(@NotNull FileChannel file, long from, @NotNull ByteBuffer buffer)
            throws IOException {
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
