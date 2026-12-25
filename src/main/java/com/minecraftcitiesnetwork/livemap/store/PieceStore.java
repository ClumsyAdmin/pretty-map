package com.minecraftcitiesnetwork.livemap.store;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.livemap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The files the page loads. Each holds four neighbouring pieces, as the page always needs those together. One thread
 * writes, and any may read.
 */
public final class PieceStore {

    private static final int NUMBERS = 4;
    private static final int HEAD = 16;
    /** After the server was killed, versions go on this much higher, in case some were given out that nobody noted. */
    private static final int LEAP = 1000;

    /** Which file: its level and place. Four pieces lie in it, at twice that place and one further. */
    public record Key(int level, int x, int z) {
    }

    /** How a file is now. @param pieces which of the four there are, one bit each; 0 when the file is gone */
    public record State(@NotNull Key key, int pieces, int version) {
    }

    /**
     * @param pieces    which of the four there are, one bit each
     * @param isWritten false while the file is being replaced, when nobody knows which version is on disk
     */
    private record Entry(int pieces, int version, boolean isWritten) {
    }

    private final Path folder;
    private final Map<Key, Entry> entries = new ConcurrentHashMap<>();
    private final Steps<Key> steps = new Steps<>();
    /** Files that changed since the list was last written. */
    private final Journal journal;
    private volatile int version;
    private final Object listLock = new Object();
    /** Counts changes of the list. Guarded by the lock, as is the list. */
    private int listChanges;
    /** The list as it is now, once somebody has asked for it. */
    private byte[] list;

    public PieceStore(@NotNull Path folder) throws IOException {
        this.folder = folder;
        this.journal = new Journal(folder.resolve("list.log"), 5);
        if (Files.exists(listFile())) {
            read(new String(Pack.unzip(Files.readAllBytes(listFile())), StandardCharsets.UTF_8));
        }
        List<int[]> notes = this.journal.read();
        for (int[] note : notes) {
            Key key = new Key(note[0], note[1], note[2]);
            this.version = Math.max(this.version, note[4]);
            if (note[3] == 0) {
                this.entries.remove(key);
            } else {
                this.entries.put(key, new Entry(note[3], note[4], true));
            }
        }
        if (!notes.isEmpty()) {
            this.version += LEAP;
            save();
        }
    }

    /** Throws all files away. */
    public void clear() throws IOException {
        Files.deleteIfExists(listFile());
        for (Key key : this.entries.keySet()) {
            Files.deleteIfExists(file(key));
        }
        this.entries.clear();
        forgetList();
        this.journal.clear();
    }

    private @NotNull Path listFile() {
        return this.folder.resolve("list.gz");
    }

    private void read(@NotNull String text) {
        for (Map.Entry<String, JsonElement> level : JsonParser.parseString(text).getAsJsonObject().entrySet()) {
            int[] numbers = level.getValue().getAsJsonArray().asList().stream().mapToInt(JsonElement::getAsInt)
                    .toArray();
            for (int i = 0; i + NUMBERS <= numbers.length; i += NUMBERS) {
                this.entries.put(new Key(Integer.parseInt(level.getKey()), numbers[i], numbers[i + 1]),
                        new Entry(numbers[i + 2], numbers[i + 3], true));
                this.version = Math.max(this.version, numbers[i + 3]);
            }
        }
    }

    /** The highest version that any file has. */
    public int version() {
        return this.version;
    }

    /** Puts freshly drawn pieces in place of the old ones. Returns which files are different now. */
    public @NotNull List<Key> put(@NotNull Collection<Piece> pieces) throws IOException {
        Map<Key, List<Piece>> files = new LinkedHashMap<>();
        for (Piece piece : pieces) {
            files.computeIfAbsent(new Key(piece.level(), piece.x() >> 1, piece.z() >> 1), key -> new ArrayList<>())
                    .add(piece);
        }
        List<Key> changed = new ArrayList<>();
        for (Map.Entry<Key, List<Piece>> file : files.entrySet()) {
            byte[] old = content(file.getKey());
            byte[][] parts = file.getValue().size() == 4 ? new byte[4][] : split(old);
            for (Piece piece : file.getValue()) {
                parts[piece.x() & 1 | (piece.z() & 1) << 1] = piece.content();
            }
            if (put(file.getKey(), old, parts)) {
                changed.add(file.getKey());
            }
        }
        return changed;
    }

    /** Returns whether anything is different now. */
    public boolean put(@NotNull Key key, byte @Nullable [] @NotNull [] parts) throws IOException {
        return put(key, content(key), parts);
    }

    private boolean put(@NotNull Key key, byte @Nullable [] old, byte @Nullable [] @NotNull [] parts) throws IOException {
        int pieces = 0;
        int size = HEAD;
        for (int i = 0; i < 4; i++) {
            pieces |= parts[i] == null ? 0 : 1 << i;
            size += parts[i] == null ? 0 : parts[i].length;
        }
        Entry was = this.entries.get(key);
        if (pieces == 0) {
            if (was == null) {
                return false;
            }
            this.journal.add(key.level, key.x, key.z, 0, ++this.version);
            this.entries.remove(key);
            forgetList();
            Files.deleteIfExists(file(key));
            return true;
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
        if (was != null && Arrays.equals(old, content.array())) {
            return false;
        }
        Entry now = new Entry(pieces, this.version + 1, true);
        byte[] zipped = Pack.zip(content.array());
        if (was != null && old != null) {
            this.steps.add(key, was.version, now.version, old, content.array());
            this.entries.put(key, new Entry(was.pieces, was.version, false));
        }
        // Noted first: a version that was given out once must never stand for other content
        this.journal.add(key.level, key.x, key.z, pieces, now.version);
        this.version = now.version;
        Pack.write(file(key), zipped);
        this.entries.put(key, now);
        forgetList();
        return true;
    }

    /** What is in a file now, or null when there is none. */
    private byte @Nullable [] content(@NotNull Key key) throws IOException {
        return !this.entries.containsKey(key) || Files.notExists(file(key)) ? null
                : Pack.unzip(Files.readAllBytes(file(key)));
    }

    private static byte @Nullable [] @NotNull [] split(byte @Nullable [] file) {
        byte[][] parts = new byte[4][];
        if (file != null) {
            ByteBuffer content = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
            int from = HEAD;
            for (int i = 0; i < 4; i++) {
                int length = content.getInt(i * 4);
                parts[i] = length == 0 ? null : Arrays.copyOfRange(file, from, from + length);
                from += length;
            }
        }
        return parts;
    }

    private @NotNull Path file(@NotNull Key key) {
        return this.folder.resolve(key.level + "/" + key.x + "_" + key.z + ".gz");
    }

    public @NotNull State stateOf(@NotNull Key key) {
        Entry entry = this.entries.get(key);
        return entry == null ? new State(key, 0, 0) : new State(key, entry.pieces, entry.version);
    }

    /**
     * A file for a page, or null when there is none.
     *
     * @param wanted the version it asks for, or -1
     * @param has    the version it has already, or -1. The answer may then be only what is different
     */
    public @Nullable MapFile read(@NotNull Key key, long wanted, long has) throws IOException {
        byte[] steps = has < 0 ? null : this.steps.between(key, has, wanted);
        if (steps != null) {
            return new MapFile(steps, true);
        }
        Entry before = this.entries.get(key);
        try {
            byte[] content = Files.readAllBytes(file(key));
            return new MapFile(content, before != null && before.isWritten && before.version == wanted
                    && before == this.entries.get(key));
        } catch (NoSuchFileException ex) {
            return null;
        }
    }

    /** The list of all files, packed, which the page loads first. */
    public byte @NotNull [] list() throws IOException {
        int from;
        synchronized (this.listLock) {
            if (this.list != null) {
                return this.list;
            }
            from = this.listChanges;
        }
        Map<Integer, List<Map.Entry<Key, Entry>>> levels = new TreeMap<>();
        for (Map.Entry<Key, Entry> entry : this.entries.entrySet()) {
            levels.computeIfAbsent(entry.getKey().level, level -> new ArrayList<>()).add(entry);
        }
        StringBuilder out = new StringBuilder(this.entries.size() * 16 + 64).append('{');
        levels.forEach((level, files) -> {
            files.sort(Comparator.comparingInt((Map.Entry<Key, Entry> file) -> file.getKey().x)
                    .thenComparingInt(file -> file.getKey().z));
            out.append(out.length() > 1 ? "," : "").append('"').append(level).append("\":[");
            for (Map.Entry<Key, Entry> file : files) {
                out.append(out.charAt(out.length() - 1) == '[' ? "" : ",").append(file.getKey().x).append(',')
                        .append(file.getKey().z).append(',').append(file.getValue().pieces).append(',')
                        .append(file.getValue().version);
            }
            out.append(']');
        });
        byte[] now = Pack.zip(out.append('}').toString().getBytes(StandardCharsets.UTF_8));
        synchronized (this.listLock) {
            if (from == this.listChanges) {
                this.list = now;
            }
        }
        return now;
    }

    private void forgetList() {
        synchronized (this.listLock) {
            this.listChanges++;
            this.list = null;
        }
    }

    /** Writes the list down. Until then the journal knows what is different. */
    public void save() throws IOException {
        Pack.write(listFile(), list());
        this.journal.clear();
    }
}
