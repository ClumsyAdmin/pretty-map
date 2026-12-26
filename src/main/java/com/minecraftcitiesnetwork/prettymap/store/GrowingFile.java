package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A file to which more is added now and then. One thread changes it, and any may read. */
public final class GrowingFile {

    /** @param brotli the same with brotli, or null */
    private record Content(long version, byte @NotNull [] packed, byte @Nullable [] brotli) {
    }

    private final Path file;
    private final Steps<String> steps = new Steps<>();
    private volatile Content now;
    /** Whether any browser has asked that would take brotli. */
    private volatile boolean isBrotliWanted;

    public GrowingFile(@NotNull Path file) {
        this.file = file;
    }

    /** Takes the new content, which pages get from now on. */
    public void show(long version, byte @NotNull [] content) throws IOException {
        Content old = this.now;
        if (old != null) {
            this.steps.add("", old.version, version, ByteBuffer.wrap(Pack.unzip(old.packed)),
                    ByteBuffer.wrap(content));
        }
        byte[] packed = Pack.zip(content);
        synchronized (this) {
            this.now = new Content(version, packed, null);
        }
    }

    public void save() throws IOException {
        Pack.write(this.file, this.now.packed);
    }

    /** Packs it with brotli if somebody would take that. Returns whether there was anything to do. */
    public boolean tidy() throws IOException {
        Content content = this.now;
        if (!this.isBrotliWanted || content == null || content.brotli != null || !Brotli.works()) {
            return false;
        }
        byte[] brotli = Brotli.zip(Pack.unzip(content.packed));
        synchronized (this) {
            // Another thread may have shown something new in the meantime
            if (this.now == content) {
                this.now = new Content(content.version, content.packed, brotli);
            }
        }
        return true;
    }

    /**
     * The file, or only what is different when the page has an older version. Null when there is nothing yet.
     *
     * @param takesBrotli whether the answer may be packed with brotli
     */
    public @Nullable MapFile read(long wanted, long has, boolean takesBrotli) throws IOException {
        this.isBrotliWanted |= takesBrotli;
        byte[] difference = has < 0 ? null : this.steps.between("", has, wanted);
        Content content = this.now;
        if (difference != null) {
            return new MapFile(difference, true);
        }
        if (content != null && takesBrotli && content.brotli != null) {
            return new MapFile(content.brotli, content.version == wanted, true);
        }
        return content == null ? null : new MapFile(content.packed, content.version == wanted);
    }
}
