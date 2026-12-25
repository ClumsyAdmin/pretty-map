package com.minecraftcitiesnetwork.livemap.store;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * What makes one version of a file into the next, so that a page that has the old one need not load all of the new one.
 * It is a list of steps, each of them: how many new bytes follow, these bytes, how many bytes to copy from the old
 * file, and (unless that is 0) how far from the end of the last copy they start. {@code docs/map-format.md} describes it.
 */
final class Difference {

    /** So many equal bytes are worth copying. */
    private static final int WORTH = 8;
    private static final int TABLE = 1 << 16;
    private static final int MIX = 0x9e3779b1;

    private final byte[] old;
    private final byte[] now;
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    /** One more than the last place in the old file where bytes with this sum start. */
    private final int[] places = new int[TABLE];

    private Difference(byte @NotNull [] old, byte @NotNull [] now) {
        this.old = old;
        this.now = now;
    }

    static byte @NotNull [] between(byte @NotNull [] old, byte @NotNull [] now) {
        return new Difference(old, now).find();
    }

    private byte @NotNull [] find() {
        for (int i = 0; i + WORTH <= this.old.length; i += WORTH / 2) {
            this.places[sum(this.old, i)] = i + 1;
        }
        int written = 0;
        int expected = 0;
        int at = 0;
        while (at < this.now.length) {
            int from = place(at, expected + at - written);
            if (from < 0) {
                at++;
                continue;
            }
            int same = Arrays.mismatch(this.old, from, this.old.length, this.now, at, this.now.length);
            int end = same < 0 ? this.now.length : at + same;
            while (at > written && from > 0 && this.old[from - 1] == this.now[at - 1]) {
                at--;
                from--;
            }
            literal(written, at);
            number(end - at);
            number(from - expected << 1 ^ from - expected >> 31);
            expected = from + end - at;
            at = end;
            written = end;
        }
        if (written < this.now.length) {
            literal(written, this.now.length);
            number(0);
        }
        return this.out.toByteArray();
    }

    /** Where in the old file the same bytes are, or -1. Most likely right where the last copy would go on. */
    private int place(int at, int likely) {
        if (isSame(likely, at)) {
            return likely;
        }
        int place = at + WORTH <= this.now.length ? this.places[sum(this.now, at)] - 1 : -1;
        return isSame(place, at) ? place : -1;
    }

    private boolean isSame(int from, int at) {
        return from >= 0 && from + WORTH <= this.old.length && at + WORTH <= this.now.length
                && Arrays.equals(this.old, from, from + WORTH, this.now, at, at + WORTH);
    }

    private static int sum(byte @NotNull [] bytes, int at) {
        int sum = 0;
        for (int i = 0; i < WORTH; i++) {
            sum = sum * 31 + bytes[at + i];
        }
        return sum * MIX >>> 16;
    }

    private void literal(int from, int to) {
        number(to - from);
        this.out.write(this.now, from, to - from);
    }

    /** Seven bits per byte, the lowest first; the eighth says that more follow. */
    private void number(int number) {
        int left = number;
        while ((left & ~0x7f) != 0) {
            this.out.write(left & 0x7f | 0x80);
            left >>>= 7;
        }
        this.out.write(left);
    }
}
