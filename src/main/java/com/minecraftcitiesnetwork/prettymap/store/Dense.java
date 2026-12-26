package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * Writes the pieces of level 0 to 2 in a way that packs far smaller, and back into the plain one, byte for byte. Most
 * columns are like the one beside them, only higher or lower, and here that takes one byte. {@code docs/map-format.md}
 * describes it. Drawing and the differences between versions know only the plain way. Keeps its memory, so use one per
 * thread.
 */
final class Dense {

    /** From this level on, pieces hold no runs. */
    private static final int LEVELS = 3;
    private static final int PIECES = 4;
    private static final int HEAD = PIECES * Integer.BYTES;
    private static final int COLUMNS = Piece.WIDE * Piece.WIDE;
    private static final int AIR = 0;
    private static final int HIDDEN = 65535;

    /** Where a plain piece has its number of kinds, and what a dense one has there. No piece has that many. */
    private static final int KINDS = 4;
    private static final int DENSE = 65535;
    private static final int DENSE_HEAD = 8;

    /** How a column is written: on its own, or like the one to the west or to the north. */
    private static final int OWN = 0;
    private static final int WEST = 1;
    private static final int NORTH = 2;
    private static final int WAYS = 3;
    /** From here on a mark only says that, and how much higher or lower the column begins comes separately. */
    private static final int FAR = 250;

    private static final int BYTE = 256;
    /** With more kinds of run, one byte and another one cannot name them all. */
    private static final int MOST_RUNS = 1 + 255 * BYTE;
    private static final int LENGTH_BITS = 12;

    /** The piece that was read last: its runs, where those of each column start, and where the last ones end. */
    private int lowest;
    private int height;
    private final int[] starts = new int[COLUMNS + 1];
    private char[] kinds = new char[1 << 14];
    private char[] lengths = new char[1 << 14];

    // The same without what goes without saying: the hidden cells at the bottom of a column, and the air at its top
    private final int[] floors = new int[COLUMNS];
    private final int[] firsts = new int[COLUMNS];
    private final int[] lasts = new int[COLUMNS];

    /** Finds the number of a run or a kind, plus 1. */
    private final Numbers numbers = new Numbers();
    private int[] places = new int[1 << 12];

    private ByteBuffer out = ByteBuffer.allocate(0);
    private ByteBuffer again = ByteBuffer.allocate(0);

    static boolean isFor(int level) {
        return level < LEVELS;
    }

    /** Returns the file with all pieces dense, or as it is when they would not come back as they were. Good until the next call. */
    @NotNull ByteBuffer shrink(@NotNull ByteBuffer file) {
        this.out = change(file, this.out, true);
        this.again = change(this.out, this.again, false);
        return this.again.equals(file) ? this.out : file;
    }

    /** Returns the file with all pieces plain. Good until the next call. */
    @NotNull ByteBuffer widen(@NotNull ByteBuffer file) {
        this.out = change(file, this.out, false);
        return this.out;
    }

    private @NotNull ByteBuffer change(@NotNull ByteBuffer file, @NotNull ByteBuffer room, boolean toDense) {
        byte[] bytes = file.array();
        ByteBuffer in = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer out = Packer.room(room, HEAD);
        int from = HEAD;
        int to = HEAD;
        for (int i = 0; i < PIECES; i++) {
            int end = from + in.getInt(i * Integer.BYTES);
            boolean isDense = end - from >= DENSE_HEAD && number(bytes, from + KINDS) == DENSE;
            int read = isDense == toDense ? -1 : isDense ? readDense(bytes, from) : readPlain(bytes, from, end);
            int most = read < 0 ? 0 : toDense ? mostDense() : mostPlain();
            out = grow(out, to, most + end - from);
            int start = to;
            if (read >= 0) {
                to = toDense ? writeDense(out.array(), to) : writePlain(out.array(), to);
            }
            // What comes after the runs stays, or the whole piece when it cannot be written in the other way
            int rest = to == start ? from : read;
            System.arraycopy(bytes, rest, out.array(), to, end - rest);
            to += end - rest;
            out.putInt(i * Integer.BYTES, to - start);
            from = end;
        }
        return out.limit(to);
    }

    /** Makes room for more bytes, and keeps those that are there. */
    private static @NotNull ByteBuffer grow(@NotNull ByteBuffer out, int used, int more) {
        ByteBuffer room = Packer.room(out, used + more);
        if (room.array() != out.array()) {
            System.arraycopy(out.array(), 0, room.array(), 0, used);
        }
        return room;
    }

    private static int number(byte @NotNull [] bytes, int at) {
        return bytes[at] & 255 | (bytes[at + 1] & 255) << 8;
    }

    private void reserve(int runs) {
        if (this.kinds.length < runs) {
            this.kinds = Arrays.copyOf(this.kinds, Math.max(runs, this.kinds.length * 2));
            this.lengths = Arrays.copyOf(this.lengths, this.kinds.length);
        }
    }

    /** Returns where the runs end, or -1 when this is no piece. */
    private int readPlain(byte @NotNull [] bytes, int from, int end) {
        int table = from + KINDS + 2;
        if (end < table) {
            return -1;
        }
        this.lowest = number(bytes, from);
        this.height = number(bytes, from + 2);
        int size = number(bytes, from + KINDS);
        int counts = table + 2 * size;
        int written = counts + 2 * COLUMNS;
        if (end < written || this.height >= 1 << LENGTH_BITS) {
            return -1;
        }
        int all = 0;
        for (int i = 0; i < COLUMNS; i++) {
            this.starts[i] = all;
            all += one(bytes, counts, COLUMNS, i);
        }
        this.starts[COLUMNS] = all;
        int own = all - COLUMNS;
        int kinds = written + 2 * own;
        if (own < 0 || end < kinds + 2L * all) {
            return -1;
        }
        reserve(all);
        int next = 0;
        for (int column = 0; column < COLUMNS; column++) {
            int left = this.height;
            for (int run = this.starts[column]; run < this.starts[column + 1]; run++) {
                int kind = one(bytes, kinds, all, run);
                if (kind >= size) {
                    return -1;
                }
                this.kinds[run] = (char) one(bytes, table, size, kind);
                // The last run fills what is left of the column
                int length = run + 1 < this.starts[column + 1] ? one(bytes, written, own, next++) : left;
                this.lengths[run] = (char) length;
                left -= length;
            }
            if (left != 0) {
                return -1;
            }
        }
        return kinds + 2 * all;
    }

    /** One number of a list, which has first all low bytes and then all high bytes. */
    private static int one(byte @NotNull [] bytes, int list, int count, int i) {
        return bytes[list + i] & 255 | (bytes[list + count + i] & 255) << 8;
    }

    private int mostPlain() {
        return KINDS + 2 + 2 * (COLUMNS + 3 * this.starts[COLUMNS]);
    }

    /** Kinds get their numbers in the order they are met, as {@code PieceWriter} does it. */
    private int writePlain(byte @NotNull [] out, int from) {
        int all = this.starts[COLUMNS];
        this.numbers.clear();
        placesFor(all);
        for (int run = 0; run < all; run++) {
            this.places[run] = this.numbers.of(this.kinds[run]);
        }
        put(out, from, this.lowest);
        put(out, from + 2, this.height);
        int size = this.numbers.size();
        put(out, from + KINDS, size);
        int at = from + KINDS + 2;
        for (int i = 0; i < size; i++) {
            putOne(out, at, size, i, this.numbers.key(i));
        }
        at += 2 * size;
        for (int i = 0; i < COLUMNS; i++) {
            putOne(out, at, COLUMNS, i, this.starts[i + 1] - this.starts[i]);
        }
        at += 2 * COLUMNS;
        int own = all - COLUMNS;
        int next = 0;
        for (int column = 0; column < COLUMNS; column++) {
            for (int run = this.starts[column]; run < this.starts[column + 1] - 1; run++) {
                putOne(out, at, own, next++, this.lengths[run]);
            }
        }
        at += 2 * own;
        for (int run = 0; run < all; run++) {
            putOne(out, at, all, run, this.places[run]);
        }
        return at + 2 * all;
    }

    private void placesFor(int count) {
        if (this.places.length < count) {
            this.places = new int[count + count / 4];
        }
    }

    private static void put(byte @NotNull [] out, int at, int number) {
        out[at] = (byte) number;
        out[at + 1] = (byte) (number >> 8);
    }

    private static void putOne(byte @NotNull [] out, int list, int count, int i, int number) {
        out[list + i] = (byte) number;
        out[list + count + i] = (byte) (number >> 8);
    }

    private int mostDense() {
        // At most: three bytes for the kind of a run, two for its length and two for its place, and four for each column
        return DENSE_HEAD + 5 + 4 * COLUMNS + 7 * this.starts[COLUMNS];
    }

    /** Returns where it ends, which is where it starts when the piece has too many kinds of run. */
    private int writeDense(byte @NotNull [] out, int from) {
        int at = from + DENSE_HEAD;
        byte[] marks = new byte[COLUMNS];
        this.numbers.clear();
        placesFor(this.starts[COLUMNS]);
        int used = 0;
        for (int i = 0; i < COLUMNS; i++) {
            trim(i);
            int way = way(i);
            int step = this.floors[i] - floorBeside(i, way);
            int twice = step << 1 ^ step >> 31;
            marks[i] = (byte) (twice * WAYS + way < FAR - FAR % WAYS ? twice * WAYS + way : FAR + way);
            for (int run = this.firsts[i]; way == OWN && run < this.lasts[i]; run++) {
                int isLast = run + 1 == this.lasts[i] ? 1 : 0;
                this.places[used++] = this.numbers.of((this.kinds[run] << LENGTH_BITS | this.lengths[run]) << 1 | isLast);
            }
        }
        int size = this.numbers.size();
        if (size > MOST_RUNS) {
            return from;
        }
        put(out, from, this.lowest);
        put(out, from + 2, this.height);
        put(out, from + KINDS, DENSE);
        put(out, from + KINDS + 2, size);
        int direct = direct(size);
        int[] order = this.numbers.oftenFirst(this.places, used);
        // Sorted, neighbours in the table are nearly the same
        Arrays.sort(order, 0, direct);
        Arrays.sort(order, direct, size);
        int[] placeOf = new int[size];
        int before = 0;
        for (int i = 0; i < size; i++) {
            placeOf[this.numbers.of(order[i])] = i;
            int kind = order[i] >>> LENGTH_BITS + 1;
            at = putNumber(out, at, i == direct ? kind : kind - before);
            before = kind;
        }
        for (int run : order) {
            at = putNumber(out, at, run & (1 << LENGTH_BITS + 1) - 1);
        }
        System.arraycopy(marks, 0, out, at, COLUMNS);
        at += COLUMNS;
        for (int i = 0; i < COLUMNS; i++) {
            if ((marks[i] & 255) >= FAR) {
                int step = this.floors[i] - floorBeside(i, (marks[i] & 255) - FAR);
                at = putNumber(out, at, step << 1 ^ step >> 31);
            }
        }
        at = putNumber(out, at, used);
        int rest = at + used;
        for (int i = 0; i < used; i++) {
            int place = placeOf[this.places[i]];
            if (place >= direct) {
                out[rest++] = (byte) (place - direct);
                place = direct + (place - direct >> 8);
            }
            out[at++] = (byte) place;
        }
        return rest;
    }

    /** How many kinds of run take one byte. The other bytes say that another one follows. */
    private static int direct(int size) {
        return size <= BYTE ? size : BYTE - Math.ceilDiv(size - BYTE, BYTE - 1);
    }

    private void trim(int column) {
        int first = this.starts[column];
        int last = this.starts[column + 1];
        this.floors[column] = 0;
        if (last - first > 1 && this.kinds[first] == HIDDEN) {
            this.floors[column] = this.lengths[first++];
        }
        if (last - first > 1 && this.kinds[last - 1] == AIR) {
            last--;
        }
        this.firsts[column] = first;
        this.lasts[column] = last;
    }

    private int way(int column) {
        if (column % Piece.WIDE > 0 && isSame(column, column - 1)) {
            return WEST;
        }
        return column >= Piece.WIDE && isSame(column, column - Piece.WIDE) ? NORTH : OWN;
    }

    private boolean isSame(int one, int other) {
        return Arrays.equals(this.kinds, this.firsts[one], this.lasts[one], this.kinds, this.firsts[other], this.lasts[other])
                && Arrays.equals(this.lengths, this.firsts[one], this.lasts[one], this.lengths, this.firsts[other],
                this.lasts[other]);
    }

    private int floorBeside(int column, int way) {
        int beside = way == NORTH || way != WEST && column % Piece.WIDE == 0 ? column - Piece.WIDE : column - 1;
        return beside < 0 ? 0 : this.floors[beside];
    }

    /** Seven bits per byte, the lowest first; the eighth says that more follow. */
    private static int putNumber(byte @NotNull [] out, int from, int number) {
        int at = from;
        int left = number;
        while (left > 127) {
            out[at++] = (byte) (left | 128);
            left >>= 7;
        }
        out[at++] = (byte) left;
        return at;
    }

    /** Where {@link #takeNumber} goes on. */
    private int at;

    private int takeNumber(byte @NotNull [] bytes) {
        int number = 0;
        int shift = 0;
        while (bytes[this.at] < 0) {
            number |= (bytes[this.at++] & 127) << shift;
            shift += 7;
        }
        return number | bytes[this.at++] << shift;
    }

    private int readDense(byte @NotNull [] bytes, int from) {
        this.lowest = number(bytes, from);
        this.height = number(bytes, from + 2);
        int size = number(bytes, from + KINDS + 2);
        int direct = direct(size);
        this.at = from + DENSE_HEAD;
        int[] tableKinds = new int[size];
        int[] tableLengths = new int[size];
        for (int i = 0; i < size; i++) {
            tableKinds[i] = takeNumber(bytes) + (i == 0 || i == direct ? 0 : tableKinds[i - 1]);
        }
        for (int i = 0; i < size; i++) {
            tableLengths[i] = takeNumber(bytes);
        }
        int marks = this.at;
        this.at += COLUMNS;
        for (int i = 0; i < COLUMNS; i++) {
            int mark = bytes[marks + i] & 255;
            int twice = mark < FAR ? mark / WAYS : takeNumber(bytes);
            this.floors[i] = floorBeside(i, mark < FAR ? mark % WAYS : mark - FAR) + (twice >>> 1 ^ -(twice & 1));
        }
        int used = takeNumber(bytes);
        int next = this.at;
        int rest = next + used;
        int runs = 0;
        for (int i = 0; i < COLUMNS; i++) {
            int mark = bytes[marks + i] & 255;
            int way = mark < FAR ? mark % WAYS : mark - FAR;
            int other = i - (way == WEST ? 1 : Piece.WIDE);
            reserve(runs + 2 + (way == OWN ? this.height : this.lasts[other] - this.firsts[other]));
            this.starts[i] = runs;
            int left = this.height - this.floors[i];
            if (this.floors[i] > 0) {
                this.kinds[runs] = HIDDEN;
                this.lengths[runs++] = (char) this.floors[i];
            }
            this.firsts[i] = runs;
            if (way == OWN) {
                boolean isLast = false;
                while (!isLast) {
                    int place = bytes[next++] & 255;
                    if (place >= direct) {
                        place = direct + (place - direct << 8) + (bytes[rest++] & 255);
                    }
                    isLast = (tableLengths[place] & 1) == 1;
                    this.kinds[runs] = (char) tableKinds[place];
                    this.lengths[runs++] = (char) (tableLengths[place] >> 1);
                    left -= tableLengths[place] >> 1;
                }
            } else {
                for (int run = this.firsts[other]; run < this.lasts[other]; run++) {
                    this.kinds[runs] = this.kinds[run];
                    this.lengths[runs++] = this.lengths[run];
                    left -= this.lengths[run];
                }
            }
            this.lasts[i] = runs;
            if (left > 0) {
                this.kinds[runs] = AIR;
                this.lengths[runs++] = (char) left;
            }
        }
        this.starts[COLUMNS] = runs;
        return rest;
    }
}
