package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The files that say where lamps shine at night. docs/map-format.md describes them. The number of a version is the checksum
 * of what is in the file, so the same light always has the same address.
 */
public final class LightFiles {

    /** So many cells lie along each side of a file. */
    public static final int WIDE = 256;
    private static final int CELLS = WIDE * WIDE;
    /** A cell of the next level stands for 4 x 4 of this one. */
    private static final int STEP = 4;
    private static final int LEVELS = 3;
    private static final int LIGHT_BITS = 4;
    private static final int LIGHT = 15;
    private static final int BYTE = 255;
    /** Before the end of a packed file comes the checksum, and then the length. */
    private static final int END = 8;
    private static final long UNSIGNED = 0xffffffffL;

    private record Place(int level, int x, int z) {
    }

    private final Path folder;
    private final Map<Place, Integer> versions = new TreeMap<>(Comparator.comparingInt(Place::level).thenComparingInt(Place::x)
            .thenComparingInt(Place::z));

    /** @param map the folder of the world's map */
    public LightFiles(@NotNull Path map) throws IOException {
        this.folder = map.resolve("light");
        byte[] list = bytes(this.folder.resolve("list.gz"));
        if (list != null) {
            ByteBuffer in = ByteBuffer.wrap(Pack.unzip(list)).order(ByteOrder.LITTLE_ENDIAN);
            while (in.hasRemaining()) {
                this.versions.put(new Place(in.getInt(), in.getInt(), in.getInt()), in.getInt());
            }
        }
    }

    /**
     * A file for a page, from any thread.
     *
     * @param name   what comes after {@code light/}
     * @param wanted the version that the page has heard of, or -1
     */
    public static @Nullable MapFile read(@NotNull Path map, @NotNull String name, long wanted) throws IOException {
        byte[] packed = bytes(map.resolve("light").resolve(name));
        if (packed == null) {
            // Until the first light is found, the list is empty
            return name.equals("list.gz") ? new MapFile(Pack.zip(new byte[0]), false) : null;
        }
        return new MapFile(packed, (versionOf(packed) & UNSIGNED) == wanted);
    }

    private static byte @Nullable [] bytes(@NotNull Path file) throws IOException {
        try {
            return Files.readAllBytes(file);
        } catch (NoSuchFileException ex) {
            return null;
        }
    }

    private static int versionOf(byte @NotNull [] packed) {
        return ByteBuffer.wrap(packed).order(ByteOrder.LITTLE_ENDIAN).getInt(packed.length - END);
    }

    private @NotNull Path file(@NotNull Place place) {
        return this.folder.resolve(place.level + "/" + place.x + "_" + place.z + ".gz");
    }

    /** The cells of a file of the finest level, row by row: four bits of light, and above them how high it lies. */
    public char @NotNull [] cells(int x, int z) throws IOException {
        return cells(new Place(0, x, z));
    }

    private char @NotNull [] cells(@NotNull Place place) throws IOException {
        char[] cells = new char[CELLS];
        byte[] packed = this.versions.containsKey(place) ? bytes(file(place)) : null;
        if (packed != null) {
            byte[] in = Pack.unzip(packed);
            int at = CELLS / 2;
            int height = 0;
            for (int i = 0; i < CELLS; i++) {
                int light = in[i >> 1] >> (i & 1) * LIGHT_BITS & LIGHT;
                if (light > 0) {
                    height = height + in[at++] & BYTE;
                    cells[i] = (char) (height << LIGHT_BITS | light);
                }
            }
        }
        return cells;
    }

    private static byte @NotNull [] pack(char @NotNull [] cells) throws IOException {
        ByteBuffer out = ByteBuffer.allocate(CELLS / 2 + CELLS);
        out.position(CELLS / 2);
        int before = 0;
        for (int i = 0; i < CELLS; i++) {
            if (cells[i] != 0) {
                out.put(i >> 1, (byte) (out.get(i >> 1) | (cells[i] & LIGHT) << (i & 1) * LIGHT_BITS));
                out.put((byte) ((cells[i] >> LIGHT_BITS) - before));
                before = cells[i] >> LIGHT_BITS;
            }
        }
        byte[] used = new byte[out.position()];
        out.get(0, used);
        return Pack.zip(used);
    }

    /** Writes a file of the finest level, and what shows the same from farther away. Does nothing when it is no other one. */
    public void put(int x, int z, char @NotNull [] cells) throws IOException {
        Place place = new Place(0, x, z);
        char[] now = cells;
        boolean isOther = write(place, now);
        while (isOther && place.level < LEVELS - 1) {
            Place next = new Place(place.level + 1, Math.floorDiv(place.x, STEP), Math.floorDiv(place.z, STEP));
            char[] all = cells(next);
            shrink(now, all, Math.floorMod(place.z, STEP) * WIDE / STEP * WIDE + Math.floorMod(place.x, STEP) * WIDE / STEP);
            isOther = write(next, all);
            place = next;
            now = all;
        }
    }

    private boolean write(@NotNull Place place, char @NotNull [] cells) throws IOException {
        Integer before = this.versions.get(place);
        boolean isDark = true;
        for (int i = 0; i < CELLS && isDark; i++) {
            isDark = cells[i] == 0;
        }
        if (isDark) {
            this.versions.remove(place);
            Files.deleteIfExists(file(place));
            return before != null;
        }
        byte[] packed = pack(cells);
        if (before != null && before == versionOf(packed) && Files.exists(file(place))) {
            return false;
        }
        Pack.write(file(place), packed);
        this.versions.put(place, versionOf(packed));
        return true;
    }

    /** Of 16 cells the bright ones count for more, as they do for the eye, and the brightest says how high all of it lies. */
    private static void shrink(char @NotNull [] from, char @NotNull [] to, int corner) {
        for (int i = 0; i < CELLS / STEP / STEP; i++) {
            int column = i % (WIDE / STEP);
            int row = i / (WIDE / STEP);
            int squares = 0;
            char brightest = 0;
            for (int k = 0; k < STEP * STEP; k++) {
                char cell = from[(row * STEP + k / STEP) * WIDE + column * STEP + k % STEP];
                int light = cell & LIGHT;
                squares += light * light;
                brightest = light > (brightest & LIGHT) ? cell : brightest;
            }
            int light = (int) Math.ceil(Math.sqrt(squares / (double) (STEP * STEP)));
            to[corner + row * WIDE + column] = (char) (brightest & ~LIGHT | light);
        }
    }

    /** Has to follow after files were written: pages know of them only by this list. */
    public void saveList() throws IOException {
        ByteBuffer out = ByteBuffer.allocate(this.versions.size() * 4 * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        this.versions.forEach((place, version) -> out.putInt(place.level).putInt(place.x).putInt(place.z).putInt(version));
        Pack.write(this.folder.resolve("list.gz"), Pack.zip(out.array()));
    }

    /** What was noted about a place of the finest level, or null. No page gets to see it. */
    public int @Nullable [] note(int x, int z) throws IOException {
        byte[] packed = bytes(noteFile(x, z));
        if (packed == null) {
            return null;
        }
        ByteBuffer in = ByteBuffer.wrap(Pack.unzip(packed));
        int[] note = new int[in.remaining() / Integer.BYTES];
        in.asIntBuffer().get(note);
        return note;
    }

    public void saveNote(int x, int z, int @NotNull [] note) throws IOException {
        ByteBuffer out = ByteBuffer.allocate(note.length * Integer.BYTES);
        out.asIntBuffer().put(note);
        Pack.write(noteFile(x, z), Pack.zip(out.array()));
    }

    private @NotNull Path noteFile(int x, int z) {
        return this.folder.resolve("saved/" + x + "_" + z + ".gz");
    }
}
