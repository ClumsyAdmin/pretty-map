package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChunkLedgerTest {

    private static final int SAVED = 1000;
    private static final int FINGERPRINT = 77;

    @TempDir
    private Path folder;
    private Path file;

    @BeforeEach
    void writeOne() throws IOException {
        this.file = this.folder.resolve("chunks.gz");
        ChunkLedger ledger = new ChunkLedger(this.file);
        ledger.look(1, 1, SAVED, FINGERPRINT);
        ledger.look(2, 1, SAVED, FINGERPRINT);
        ledger.save(Set.of());
    }

    private ChunkLedger load() throws IOException {
        ChunkLedger ledger = new ChunkLedger(this.file);
        Assertions.assertTrue(ledger.load());
        return ledger;
    }

    @Test
    void knowsEveryChunkAgain() throws IOException {
        ChunkLedger ledger = load();
        Assertions.assertFalse(ledger.look(1, 1, SAVED + 1, FINGERPRINT));
        Assertions.assertTrue(ledger.look(1, 1, SAVED + 1, FINGERPRINT + 1));
        Assertions.assertTrue(ledger.look(3, 1, SAVED, FINGERPRINT), "never seen before");
    }

    @Test
    void anUpdateThatMakesOtherFingerprintsDrawsOnlyWhatWasSavedSince() throws IOException {
        byte[] older = Pack.unzip(Files.readAllBytes(this.file));
        Pack.write(this.file, Pack.zip(Arrays.copyOf(older, older.length - Integer.BYTES)));
        ChunkLedger ledger = load();
        int other = FINGERPRINT + 5;
        Assertions.assertFalse(ledger.look(1, 1, SAVED, other), "not saved since");
        Assertions.assertTrue(ledger.look(1, 1, SAVED, other + 1), "from here on it is known");
        Assertions.assertTrue(ledger.look(2, 1, SAVED + 1, other), "nobody knows, so it is drawn");
    }
}
