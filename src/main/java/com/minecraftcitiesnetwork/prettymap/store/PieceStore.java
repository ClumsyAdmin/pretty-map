package com.minecraftcitiesnetwork.prettymap.store;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The files the page loads. Each holds four neighbouring pieces, as the page always needs those together. One thread
 * writes, and any may read.
 */
public final class PieceStore {

    private static final int NUMBERS = 4;
    /** In the list, the highest version so far. */
    private static final String VERSION = "version";
    private static final int HEAD = 16;
    /** A file is packed again when nothing was new in it for so many milliseconds, as others would soon be another one. */
    private static final long QUIET = 30_000;
    /** How the names of files with brotli end. */
    private static final String BROTLI = ".br";
    private static final Pattern LOOSE = Pattern.compile("(\\d)/(-?\\d+)_(-?\\d+)");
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

    private static final ByteBuffer NOTHING = ByteBuffer.allocate(0);

    /** A piece of a file, or nothing when it has no length. */
    private record Part(byte @NotNull [] from, int start, int length) {

        private static final Part NONE = new Part(new byte[0], 0, 0);

        private static @NotNull Part of(@Nullable ByteBuffer content) {
            return content == null ? NONE : new Part(content.array(), content.arrayOffset(), content.limit());
        }
    }

    private final Path folder;
    private final Map<Key, Entry> entries = new ConcurrentHashMap<>();
    private final Steps<Key> steps = new Steps<>();
    /** Files that changed since the list was last written. */
    private final Journal journal;
    private volatile int version;
    /** The same, but only once the file is really there: what the list may promise. */
    private volatile int settled;
    private final Packer packer = new Packer();
    /** Files that were packed in a hurry, and when. The latest stand last. */
    private final Map<Key, Long> loose = new LinkedHashMap<>();
    /** Files that lie there with brotli as well, for those who can take it. */
    private final Set<Key> smaller = ConcurrentHashMap.newKeySet();
    /** Whether any browser has asked that would take brotli. On a map without https none ever does. */
    private volatile boolean isBrotliWanted;
    /** Files that still have to be packed with brotli. Null until somebody wants that. */
    private Deque<Key> large;
    /** The last file as it was, and as it is now. Kept, as such large arrays are work for the garbage collector. */
    private ByteBuffer old = NOTHING;
    private ByteBuffer fresh = NOTHING;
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
        if (Files.exists(looseFile())) {
            Matcher keys = LOOSE.matcher(Files.readString(looseFile()));
            while (keys.find()) {
                this.loose.put(new Key(Integer.parseInt(keys.group(1)), Integer.parseInt(keys.group(2)),
                        Integer.parseInt(keys.group(3))), 0L);
            }
        }
        List<int[]> notes = this.journal.read();
        for (int[] note : notes) {
            Key key = new Key(note[0], note[1], note[2]);
            this.version = Math.max(this.version, note[4]);
            this.loose.put(key, 0L);
            if (note[3] == 0) {
                this.entries.remove(key);
            } else {
                this.entries.put(key, new Entry(note[3], note[4], true));
            }
        }
        if (!notes.isEmpty()) {
            this.version += LEAP;
        }
        this.settled = this.version;
        findSmaller();
        if (!notes.isEmpty()) {
            save();
        }
    }

    private void findSmaller() throws IOException {
        if (Files.notExists(this.folder)) {
            return;
        }
        try (Stream<Path> files = Files.find(this.folder, 2, (file, about) -> file.toString().endsWith(BROTLI))) {
            for (Path file : files.toList()) {
                Matcher key = LOOSE.matcher(file.getParent().getFileName() + "/" + file.getFileName());
                if (key.lookingAt()) {
                    this.smaller.add(new Key(Integer.parseInt(key.group(1)), Integer.parseInt(key.group(2)),
                            Integer.parseInt(key.group(3))));
                }
            }
        }
        for (Key key : List.copyOf(this.smaller)) {
            if (!this.entries.containsKey(key)) {
                dropSmaller(key);
            }
        }
    }

    /** Has to come before the file itself is another one. */
    private void dropSmaller(@NotNull Key key) throws IOException {
        if (this.smaller.contains(key)) {
            Files.deleteIfExists(smallerFile(key));
            this.smaller.remove(key);
        }
    }

    private @NotNull Path smallerFile(@NotNull Key key) {
        return this.folder.resolve(key.level + "/" + key.x + "_" + key.z + BROTLI);
    }

    /** Throws all files away. */
    public void clear() throws IOException {
        Files.deleteIfExists(listFile());
        for (Key key : this.entries.keySet()) {
            dropSmaller(key);
            Files.deleteIfExists(file(key));
        }
        this.entries.clear();
        this.loose.clear();
        Files.deleteIfExists(looseFile());
        forgetList();
        this.journal.clear();
    }

    private @NotNull Path listFile() {
        return this.folder.resolve("list.gz");
    }

    private @NotNull Path looseFile() {
        return this.folder.resolve("loose.txt");
    }

    private void read(@NotNull String text) {
        for (Map.Entry<String, JsonElement> level : JsonParser.parseString(text).getAsJsonObject().entrySet()) {
            if (level.getKey().equals(VERSION)) {
                this.version = Math.max(this.version, level.getValue().getAsInt());
                continue;
            }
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
            boolean isThere = load(file.getKey());
            Part[] parts = split(isThere);
            for (Piece piece : file.getValue()) {
                parts[piece.x() & 1 | (piece.z() & 1) << 1] = Part.of(piece.content());
            }
            if (put(file.getKey(), isThere, parts)) {
                changed.add(file.getKey());
            }
        }
        return changed;
    }

    /** Returns whether anything is different now. */
    public boolean put(@NotNull Key key, @Nullable ByteBuffer @NotNull [] parts) throws IOException {
        return put(key, load(key), Arrays.stream(parts).map(Part::of).toArray(Part[]::new));
    }

    /** @param isThere whether there is a file already, which was loaded just before */
    private boolean put(@NotNull Key key, boolean isThere, @NotNull Part @NotNull [] parts) throws IOException {
        int pieces = 0;
        int size = HEAD;
        for (int i = 0; i < 4; i++) {
            pieces |= parts[i].length == 0 ? 0 : 1 << i;
            size += parts[i].length;
        }
        Entry was = this.entries.get(key);
        if (pieces == 0) {
            if (was == null) {
                return false;
            }
            this.journal.add(key.level, key.x, key.z, 0, ++this.version);
            this.entries.remove(key);
            this.settled = this.version;
            forgetList();
            dropSmaller(key);
            Files.deleteIfExists(file(key));
            return true;
        }
        ByteBuffer content = Packer.room(this.fresh, size);
        this.fresh = content;
        for (Part part : parts) {
            content.putInt(part.length);
        }
        for (Part part : parts) {
            content.put(part.from, part.start, part.length);
        }
        content.rewind();
        if (was != null && isThere && this.old.equals(content)) {
            return false;
        }
        Entry now = new Entry(pieces, this.version + 1, true);
        byte[] zipped = this.packer.zip(content, true);
        if (was != null && isThere) {
            this.steps.add(key, was.version, now.version, this.old, content);
            this.entries.put(key, new Entry(was.pieces, was.version, false));
        }
        dropSmaller(key);
        // Noted first: a version that was given out once must never stand for other content
        this.journal.add(key.level, key.x, key.z, pieces, now.version);
        this.version = now.version;
        Pack.write(file(key), zipped);
        this.loose.remove(key);
        this.loose.put(key, System.currentTimeMillis());
        this.entries.put(key, now);
        this.settled = now.version;
        forgetList();
        return true;
    }

    /**
     * Packs one file as small as it gets, when there is one that was packed in a hurry and did not change for a while.
     * What is in it stays the same, and so does its version.
     *
     * @return whether there was one, so that there may be more
     */
    public boolean tidy(long now) throws IOException {
        Iterator<Map.Entry<Key, Long>> oldest = this.loose.entrySet().iterator();
        Map.Entry<Key, Long> next = oldest.hasNext() ? oldest.next() : null;
        if (next == null || now - next.getValue() < QUIET) {
            return makeSmaller();
        }
        Key key = next.getKey();
        // Taken out first: a file that cannot be read must not hold up the others
        oldest.remove();
        if (this.entries.containsKey(key) && Files.exists(file(key))) {
            byte[] zipped = Files.readAllBytes(file(key));
            if (Packer.isQuick(zipped)) {
                this.old = this.packer.unzip(zipped, this.old);
                Pack.write(file(key), this.packer.zip(this.old, false));
            }
            if (this.large != null) {
                this.large.add(key);
            }
        }
        return true;
    }

    /** Packs one more file with brotli, if anybody would take it. Returns whether there was one. */
    private boolean makeSmaller() throws IOException {
        if (!this.isBrotliWanted || !Brotli.works()) {
            return false;
        }
        if (this.large == null) {
            // What everybody loads comes first
            this.large = this.entries.keySet().stream().sorted(Comparator.comparingInt(Key::level).reversed())
                    .collect(Collectors.toCollection(ArrayDeque::new));
        }
        while (!this.large.isEmpty()) {
            Key key = this.large.remove();
            // One that changed a moment ago comes back once it rests
            if (this.smaller.contains(key) || this.loose.containsKey(key) || !load(key)) {
                continue;
            }
            try {
                Pack.write(smallerFile(key), Brotli.zip(Arrays.copyOf(this.old.array(), this.old.limit())));
            } catch (IOException ex) {
                // The next ones would fail as well, for example without room on the disk
                this.large.clear();
                throw ex;
            }
            this.smaller.add(key);
            return true;
        }
        return false;
    }

    /** Gets what is in a file now. Returns false when there is none. */
    private boolean load(@NotNull Key key) throws IOException {
        if (!this.entries.containsKey(key) || Files.notExists(file(key))) {
            return false;
        }
        this.old = this.packer.unzip(Files.readAllBytes(file(key)), this.old);
        return true;
    }

    /** The four pieces of the file that was loaded last. */
    private @NotNull Part @NotNull [] split(boolean isThere) {
        Part[] parts = new Part[4];
        int from = HEAD;
        for (int i = 0; i < 4; i++) {
            int length = isThere ? this.old.getInt(i * 4) : 0;
            parts[i] = length == 0 ? Part.NONE : new Part(this.old.array(), from, length);
            from += length;
        }
        return parts;
    }

    private @NotNull Path file(@NotNull Key key) {
        return this.folder.resolve(key.level + "/" + key.x + "_" + key.z + ".gz");
    }

    /** All files of a level as they are now. Any thread may ask. */
    public @NotNull List<State> filesOf(int level) {
        return this.entries.keySet().stream().filter(key -> key.level == level)
                .sorted(Comparator.comparingInt(Key::x).thenComparingInt(Key::z)).map(this::stateOf).toList();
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
     * @param takesBrotli whether the answer may be packed with brotli
     */
    public @Nullable MapFile read(@NotNull Key key, long wanted, long has, boolean takesBrotli) throws IOException {
        this.isBrotliWanted |= takesBrotli;
        byte[] steps = has < 0 ? null : this.steps.between(key, has, wanted);
        if (steps != null) {
            return new MapFile(steps, true);
        }
        Entry before = this.entries.get(key);
        if (takesBrotli && before != null && before.version == wanted && this.smaller.contains(key)) {
            byte[] content = null;
            try {
                content = Files.readAllBytes(smallerFile(key));
            } catch (NoSuchFileException ex) {
                // It has just become another one
            }
            if (content != null && before == this.entries.get(key)) {
                return new MapFile(content, true, true);
            }
        }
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
        // Asked for first, so that the list never claims to be newer than it is
        int version = this.settled;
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
        // Not only for pages: the highest one may have been given to a file that is gone, and must not be used again
        out.append(out.length() > 1 ? "," : "").append('"').append(VERSION).append("\":").append(version);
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
        Pack.write(looseFile(), this.loose.keySet().stream().map(key -> key.level + "/" + key.x + "_" + key.z + "\n")
                .collect(Collectors.joining()).getBytes(StandardCharsets.UTF_8));
        Pack.write(listFile(), list());
        this.journal.clear();
    }
}
