package com.minecraftcitiesnetwork.livemap.store;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.livemap.city.Patch;
import com.minecraftcitiesnetwork.livemap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The files the page loads. Each holds four neighbouring pieces, as the page always needs those together. */
public final class PieceStore {

    private static final int NUMBERS = 4;

    /** Which file: its level and place. Four pieces lie in it, at twice that place and one further. */
    public record Key(int level, int x, int z) {
    }

    /** How a file is now. @param pieces which of the four there are, one bit each; 0 when the file is gone */
    public record State(@NotNull Key key, int pieces, int version) {
    }

    /** @param pieces which of the four there are, one bit each */
    private record Entry(int pieces, int version) {
    }

    private final Path folder;
    private final Map<Key, Entry> entries = new HashMap<>();
    private int version;

    public PieceStore(@NotNull Path folder) throws IOException {
        this.folder = folder;
        Path list = list();
        if (Files.exists(list)) {
            read(new String(Pack.unzip(Files.readAllBytes(list)), StandardCharsets.UTF_8));
        }
    }

    /** Throws all files away. */
    public synchronized void clear() throws IOException {
        Files.deleteIfExists(list());
        for (Key key : this.entries.keySet()) {
            Files.deleteIfExists(file(key));
        }
        this.entries.clear();
    }

    private @NotNull Path list() {
        return this.folder.resolve("list.gz");
    }

    private void read(@NotNull String text) {
        JsonObject json = JsonParser.parseString(text).getAsJsonObject();
        for (Map.Entry<String, JsonElement> level : json.entrySet()) {
            int[] numbers = level.getValue().getAsJsonArray().asList().stream().mapToInt(JsonElement::getAsInt)
                    .toArray();
            for (int i = 0; i + NUMBERS <= numbers.length; i += NUMBERS) {
                this.entries.put(new Key(Integer.parseInt(level.getKey()), numbers[i], numbers[i + 1]),
                        new Entry(numbers[i + 2], numbers[i + 3]));
                this.version = Math.max(this.version, numbers[i + 3]);
            }
        }
    }

    /** Puts a freshly drawn patch in place of the old one. Returns what is different now. */
    public synchronized @NotNull List<Key> put(int patchX, int patchZ, @NotNull Patch patch) throws IOException {
        Map<Key, byte[][]> files = new HashMap<>();
        for (int z = 0; z < 2; z++) {
            for (int x = 0; x < 2; x++) {
                files.put(new Key(0, patchX * 2 + x, patchZ * 2 + z), new byte[4][]);
            }
        }
        files.put(new Key(1, patchX, patchZ), new byte[4][]);
        for (Piece piece : patch.pieces()) {
            if (piece.level() < 2) {
                files.get(new Key(piece.level(), piece.x() >> 1, piece.z() >> 1))[quarter(piece.x(), piece.z())] =
                        piece.content();
            }
        }
        // At the third level four patches share a file
        Key shared = new Key(2, patchX >> 1, patchZ >> 1);
        byte[][] parts = parts(shared);
        parts[quarter(patchX, patchZ)] = patch.pieces().stream().filter(piece -> piece.level() == 2)
                .map(Piece::content).findFirst().orElse(null);
        files.put(shared, parts);
        List<Key> changed = new ArrayList<>();
        for (Map.Entry<Key, byte[][]> file : files.entrySet()) {
            if (put(file.getKey(), file.getValue())) {
                changed.add(file.getKey());
            }
        }
        return changed;
    }

    private static int quarter(int x, int z) {
        return x & 1 | (z & 1) << 1;
    }

    /** Returns whether anything is different now. */
    public synchronized boolean put(@NotNull Key key, byte @Nullable [] @NotNull [] parts) throws IOException {
        int pieces = 0;
        int size = 16;
        for (int i = 0; i < 4; i++) {
            pieces |= parts[i] == null ? 0 : 1 << i;
            size += parts[i] == null ? 0 : parts[i].length;
        }
        Path file = file(key);
        if (pieces == 0) {
            Files.deleteIfExists(file);
            return this.entries.remove(key) != null;
        }
        ByteBuffer content = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        for (byte[] part : parts) {
            content.putInt(part == null ? 0 : part.length);
        }
        for (byte[] part : parts) {
            if (part != null) {
                content.put(part);
            }
        }
        byte[] zipped = Pack.zip(content.array());
        if (this.entries.containsKey(key) && Files.exists(file) && Arrays.equals(Files.readAllBytes(file), zipped)) {
            return false;
        }
        Pack.write(file, zipped);
        this.entries.put(key, new Entry(pieces, ++this.version));
        return true;
    }

    private byte @Nullable [] @NotNull [] parts(@NotNull Key key) throws IOException {
        byte[][] parts = new byte[4][];
        if (!this.entries.containsKey(key) || Files.notExists(file(key))) {
            return parts;
        }
        ByteBuffer content = ByteBuffer.wrap(Pack.unzip(Files.readAllBytes(file(key)))).order(ByteOrder.LITTLE_ENDIAN);
        int[] lengths = {content.getInt(), content.getInt(), content.getInt(), content.getInt()};
        for (int i = 0; i < 4; i++) {
            if (lengths[i] > 0) {
                parts[i] = new byte[lengths[i]];
                content.get(parts[i]);
            }
        }
        return parts;
    }

    private @NotNull Path file(@NotNull Key key) {
        return this.folder.resolve(key.level + "/" + key.x + "_" + key.z + ".gz");
    }

    public synchronized @NotNull State stateOf(@NotNull Key key) {
        Entry entry = this.entries.get(key);
        return entry == null ? new State(key, 0, 0) : new State(key, entry.pieces, entry.version);
    }

    /** Writes the list of all files, which the page loads first. */
    public synchronized void save() throws IOException {
        JsonObject json = new JsonObject();
        Map<Integer, StringBuilder> levels = new TreeMap<>();
        this.entries.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<Key, Entry> e) -> e.getKey().x)
                        .thenComparing(e -> e.getKey().z))
                .forEach(e -> {
                    StringBuilder level = levels.computeIfAbsent(e.getKey().level, key -> new StringBuilder("["));
                    level.append(level.length() > 1 ? "," : "").append(e.getKey().x).append(',').append(e.getKey().z)
                            .append(',').append(e.getValue().pieces).append(',').append(e.getValue().version);
                });
        levels.forEach((level, text) -> json.add(String.valueOf(level), JsonParser.parseString(text + "]")));
        Pack.write(list(), Pack.zip(json.toString().getBytes(StandardCharsets.UTF_8)));
    }
}
