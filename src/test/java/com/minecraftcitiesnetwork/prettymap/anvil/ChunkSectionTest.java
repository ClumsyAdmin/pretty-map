package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ChunkSectionTest {

    private static final int BLOCKS = 4096;
    private static final int PER_LONG = 16;
    private static final String[] KINDS = {"minecraft:air", "minecraft:stone", "minecraft:gold_block"};

    @Test
    void everySingleBlockChangesTheFingerprint() {
        long[] empty = new long[BLOCKS / PER_LONG];
        long[] full = new Random(5).longs(empty.length).map(row -> row & 0x1111111111111111L).toArray();
        for (long[] before : new long[][] {empty, full}) {
            Set<Integer> known = new HashSet<>();
            known.add(new ChunkSection(0, KINDS, before).fingerprint());
            for (int block = 0; block < BLOCKS; block++) {
                long[] after = before.clone();
                after[block / PER_LONG] ^= 2L << block % PER_LONG * 4;
                Assertions.assertTrue(known.add(new ChunkSection(0, KINDS, after).fingerprint()), "block " + block);
            }
        }
    }
}
