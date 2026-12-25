package com.minecraftcitiesnetwork.livemap.store;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.jetbrains.annotations.NotNull;

/** Writes small files in one go, so that nobody ever reads half of one. */
public final class Pack {

    private Pack() {
    }

    public static byte @NotNull [] zip(byte @NotNull [] content) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(content.length / 8 + 64);
        try (GZIPOutputStream zip = new GZIPOutputStream(out, 8192) {
            {
                this.def.setLevel(Deflater.DEFAULT_COMPRESSION);
            }
        }) {
            zip.write(content);
        }
        return out.toByteArray();
    }

    public static byte @NotNull [] unzip(byte @NotNull [] zipped) throws IOException {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(zipped))) {
            return in.readAllBytes();
        }
    }

    public static void write(@NotNull Path file, byte @NotNull [] content) throws IOException {
        Files.createDirectories(file.getParent());
        Path fresh = file.resolveSibling(file.getFileName() + ".new");
        Files.write(fresh, content);
        try {
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
