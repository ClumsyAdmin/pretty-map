package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import org.jetbrains.annotations.NotNull;

/**
 * Packs and unpacks many files one after the other. It keeps its memory between them, as large arrays that come and go
 * keep the server's garbage collector busy. Use one per thread.
 */
final class Packer {

    /** What our files start with: packed, with no name and no date. */
    private static final byte[] HEAD = {0x1f, (byte) 0x8b, 8, 0, 0, 0, 0, 0, 0, (byte) 0xff};
    private static final int TAIL = 8;
    /** Nothing can be packed smaller than this many times, so a larger file is a broken one. */
    private static final int MOST_TIMES = 1100;

    private final Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
    private final Inflater inflater = new Inflater(true);
    private final CRC32 sum = new CRC32();
    private byte[] packed = new byte[1 << 16];

    /** @param content from its start up to its limit */
    byte @NotNull [] zip(@NotNull ByteBuffer content) {
        this.deflater.reset();
        this.deflater.setInput(content.array(), 0, content.limit());
        this.deflater.finish();
        System.arraycopy(HEAD, 0, this.packed, 0, HEAD.length);
        int size = HEAD.length;
        while (!this.deflater.finished()) {
            if (this.packed.length - size < TAIL + 1) {
                this.packed = Arrays.copyOf(this.packed, this.packed.length * 2);
            }
            size += this.deflater.deflate(this.packed, size, this.packed.length - size - TAIL);
        }
        this.sum.reset();
        this.sum.update(content.array(), 0, content.limit());
        ByteBuffer.wrap(this.packed).order(ByteOrder.LITTLE_ENDIAN).putInt(size, (int) this.sum.getValue())
                .putInt(size + 4, content.limit());
        return Arrays.copyOf(this.packed, size + TAIL);
    }

    /** Unpacks into the same memory when there is room, and otherwise into new. The limit says where it ends. */
    @NotNull ByteBuffer unzip(byte @NotNull [] zipped, @NotNull ByteBuffer into) throws IOException {
        if (zipped.length < HEAD.length + TAIL || !Arrays.equals(zipped, 0, 4, HEAD, 0, 4)) {
            throw new IOException("A file of the map is broken");
        }
        ByteBuffer tail = ByteBuffer.wrap(zipped).order(ByteOrder.LITTLE_ENDIAN);
        int length = tail.getInt(zipped.length - 4);
        if (length < 0 || length > (long) zipped.length * MOST_TIMES) {
            throw new IOException("A file of the map is broken");
        }
        ByteBuffer out = room(into, length);
        this.inflater.reset();
        this.inflater.setInput(zipped, HEAD.length, zipped.length - HEAD.length - TAIL);
        try {
            int size = 0;
            for (int more = -1; size < length && more != 0; size += more) {
                more = this.inflater.inflate(out.array(), size, length - size);
            }
            this.sum.reset();
            this.sum.update(out.array(), 0, size);
            if (size < length || (int) this.sum.getValue() != tail.getInt(zipped.length - TAIL)) {
                throw new IOException("A file of the map is broken");
            }
        } catch (DataFormatException ex) {
            throw new IOException("A file of the map is broken", ex);
        }
        return out;
    }

    /** An array of at least that size, the same one if it is large enough, with its limit set. */
    static @NotNull ByteBuffer room(@NotNull ByteBuffer known, int size) {
        ByteBuffer room = known.capacity() >= size ? known : ByteBuffer.allocate(size + size / 4);
        return room.clear().limit(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    void close() {
        this.deflater.end();
        this.inflater.end();
    }
}
