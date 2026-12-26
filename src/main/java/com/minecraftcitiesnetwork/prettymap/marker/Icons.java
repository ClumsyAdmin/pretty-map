package com.minecraftcitiesnetwork.prettymap.marker;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The pictures of points: those in the owner's folder, and those that plugins bring. PNG files only. */
public final class Icons {

    private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,64}");
    private static final String ENDING = ".png";
    private static final long PNG = 0x89504E470D0A1A0AL;
    private static final int LARGEST_FILE = 256 * 1024;
    private static final int LARGEST_SIDE = 256;
    /** A file has its size after its mark and the head of its first part. */
    private static final int SIZE_AT = 16;
    private static final int HEAD = 24;

    private final Path folder;
    private volatile Map<String, byte[]> own = Map.of();
    private final Map<String, byte[]> added = new ConcurrentHashMap<>();

    public Icons(@NotNull Path folder) {
        this.folder = folder;
    }

    /** Reads the owner's folder again. Returns what is wrong with files that cannot be used. */
    public @NotNull List<String> read() throws IOException {
        Files.createDirectories(this.folder);
        Map<String, byte[]> found = new HashMap<>();
        List<String> problems = new ArrayList<>();
        try (Stream<Path> files = Files.list(this.folder)) {
            for (Path file : files.filter(path -> !path.getFileName().toString().startsWith(".")).toList()) {
                String name = file.getFileName().toString();
                try {
                    if (!name.endsWith(ENDING)) {
                        throw new IllegalArgumentException("Icons have to be PNG files");
                    }
                    String icon = name.substring(0, name.length() - ENDING.length());
                    found.put(checkName(icon), checkPicture(Files.size(file) > LARGEST_FILE ? new byte[0]
                            : Files.readAllBytes(file)));
                } catch (IllegalArgumentException ex) {
                    problems.add("icons/" + name + ": " + ex.getMessage());
                }
            }
        }
        this.own = Map.copyOf(found);
        return problems;
    }

    /** Takes a picture from a plugin. Returns the name that markers use. */
    public @NotNull String add(@NotNull String owner, @NotNull String name, byte @NotNull [] png) {
        String full = owner + "." + checkName(name);
        this.added.put(full, checkPicture(png.clone()));
        return full;
    }

    public void removeAllOf(@NotNull String owner) {
        this.added.keySet().removeIf(name -> name.lastIndexOf('.') == owner.length() && name.startsWith(owner));
    }

    public byte @Nullable [] get(@NotNull String name) {
        byte[] icon = this.own.get(name);
        return icon == null ? this.added.get(name) : icon;
    }

    private static @NotNull String checkName(@NotNull String name) {
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("An icon's name has lowercase letters, digits, dashes and underscores"
                    + " only: " + name);
        }
        return name;
    }

    private static byte @NotNull [] checkPicture(byte @NotNull [] png) {
        ByteBuffer file = ByteBuffer.wrap(png);
        if (png.length < HEAD || png.length > LARGEST_FILE || file.getLong(0) != PNG
                || !isSide(file.getInt(SIZE_AT)) || !isSide(file.getInt(SIZE_AT + 4))) {
            throw new IllegalArgumentException("An icon has to be a PNG of up to " + LARGEST_FILE / 1024 + " KB and "
                    + LARGEST_SIDE + " x " + LARGEST_SIDE + " pixels");
        }
        return png;
    }

    private static boolean isSide(int pixels) {
        return pixels > 0 && pixels <= LARGEST_SIDE;
    }
}
