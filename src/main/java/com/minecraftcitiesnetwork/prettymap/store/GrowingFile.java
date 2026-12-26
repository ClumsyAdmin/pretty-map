package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A file to which more is added now and then. One thread changes it, and any may read. */
public final class GrowingFile {

    private record Content(long version, byte @NotNull [] packed) {
    }

    private final Path file;
    private final Steps<String> steps = new Steps<>();
    private volatile Content now;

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
        this.now = new Content(version, Pack.zip(content));
    }

    public void save() throws IOException {
        Pack.write(this.file, this.now.packed);
    }

    /** The file, or only what is different when the page has an older version. Null when there is nothing yet. */
    public @Nullable MapFile read(long wanted, long has) throws IOException {
        byte[] difference = has < 0 ? null : this.steps.between("", has, wanted);
        Content content = this.now;
        if (difference != null) {
            return new MapFile(difference, true);
        }
        return content == null ? null : new MapFile(content.packed, content.version == wanted);
    }
}
