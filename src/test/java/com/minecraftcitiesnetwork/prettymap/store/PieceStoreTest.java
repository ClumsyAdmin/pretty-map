package com.minecraftcitiesnetwork.prettymap.store;

import com.aayushatharva.brotli4j.decoder.Decoder;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PieceStoreTest {

    private static final PieceStore.Key NEAR = new PieceStore.Key(0, 0, 0);
    private static final PieceStore.Key SHARED = new PieceStore.Key(2, 0, 0);

    @TempDir
    private Path folder;

    private static @NotNull List<Piece> patch(int x, int z, int content) {
        ByteBuffer bytes = ByteBuffer.wrap(new byte[] {1, 0, (byte) content, 0});
        return List.of(new Piece(0, x * 4, z * 4, bytes), new Piece(2, x, z, bytes));
    }

    @Test
    void onlyFilesWithOtherContentAreReported() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        Assertions.assertEquals(Set.of(NEAR, SHARED), Set.copyOf(store.put(patch(0, 0, 1))));
        Assertions.assertTrue(store.put(patch(0, 0, 1)).isEmpty());
        int version = store.stateOf(NEAR).version();
        Assertions.assertEquals(2, store.put(patch(0, 0, 2)).size());
        Assertions.assertTrue(store.stateOf(NEAR).version() > version);
    }

    @Test
    void neighboursInTheSameFileStay() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.put(patch(1, 1, 2));
        Assertions.assertEquals(0b1001, store.stateOf(SHARED).pieces());
    }

    @Test
    void theListOutlivesARestart() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.save();
        PieceStore again = new PieceStore(this.folder);
        Assertions.assertEquals(store.stateOf(NEAR).version(), again.stateOf(NEAR).version());
        Assertions.assertTrue(again.put(patch(0, 0, 1)).isEmpty());
    }

    @Test
    void aVersionIsNeverUsedAgainWhenItsFileIsGone() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.put(List.of(new Piece(0, 0, 0, null), new Piece(2, 0, 0, null)));
        store.save();
        int highest = store.version();
        PieceStore again = new PieceStore(this.folder);
        again.put(patch(0, 0, 3));
        Assertions.assertTrue(again.stateOf(NEAR).version() > highest);
        Assertions.assertTrue(again.stateOf(SHARED).version() > highest);
    }

    @Test
    void filesArePackedAgainOnceNothingIsNewInThem() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.save();
        Path file = this.folder.resolve("0/0_0.gz");
        byte[] quick = Files.readAllBytes(file);
        int version = store.stateOf(NEAR).version();
        Assertions.assertFalse(store.tidy(System.currentTimeMillis()), "too soon");
        // Those that nobody came to before the server stopped
        PieceStore again = new PieceStore(this.folder);
        int count = 0;
        while (again.tidy(System.currentTimeMillis())) {
            count++;
        }
        Assertions.assertEquals(2, count);
        byte[] small = Files.readAllBytes(file);
        Assertions.assertTrue(Packer.isQuick(quick));
        Assertions.assertFalse(Packer.isQuick(small));
        Assertions.assertArrayEquals(Pack.unzip(quick), Pack.unzip(small));
        Assertions.assertEquals(version, again.stateOf(NEAR).version());
        Assertions.assertTrue(again.put(patch(0, 0, 1)).isEmpty());
        Assertions.assertFalse(store.put(patch(0, 0, 2)).isEmpty());
        Assertions.assertTrue(Packer.isQuick(Files.readAllBytes(file)));
    }

    private static void tidyAll(@NotNull PieceStore store) throws IOException {
        while (store.tidy(System.currentTimeMillis() + 60_000)) {
            // Goes on until there is nothing left
        }
    }

    private static byte @NotNull [] unzip(@NotNull MapFile file) throws IOException {
        return file.isBrotli() ? Decoder.decompress(file.packed()).getDecompressedData() : Pack.unzip(file.packed());
    }

    @Test
    void brotliComesOnlyOnceSomebodyTookItAndOnlyForThisVersion() throws IOException {
        Assumptions.assumeTrue(Brotli.works());
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        Path small = this.folder.resolve("0/0_0.br");
        int version = store.stateOf(NEAR).version();
        store.read(NEAR, version, -1, false);
        tidyAll(store);
        Assertions.assertTrue(Files.notExists(small), "nobody would take it");

        byte[] content = unzip(store.read(NEAR, version, -1, true));
        tidyAll(store);
        MapFile file = store.read(NEAR, version, -1, true);
        Assertions.assertTrue(file.isBrotli() && file.isFixed());
        Assertions.assertArrayEquals(content, unzip(file));
        Assertions.assertFalse(store.read(NEAR, version, -1, false).isBrotli());
        Assertions.assertFalse(store.read(NEAR, version - 1, -1, true).isBrotli());

        store.save();
        PieceStore again = new PieceStore(this.folder);
        Assertions.assertTrue(again.read(NEAR, version, -1, true).isBrotli(), "it outlives a restart");
        again.put(patch(0, 0, 2));
        Assertions.assertTrue(Files.notExists(small), "it holds what was there before");
        int next = again.stateOf(NEAR).version();
        Assertions.assertFalse(again.read(NEAR, next, -1, true).isBrotli());
        tidyAll(again);
        file = again.read(NEAR, next, -1, true);
        Assertions.assertTrue(file.isBrotli());
        Assertions.assertArrayEquals(unzip(again.read(NEAR, next, -1, false)), unzip(file));
        again.clear();
        Assertions.assertTrue(Files.notExists(small));
    }

    @Test
    void landThatIsGoneLosesItsFile() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.put(List.of(new Piece(0, 0, 0, null)));
        Assertions.assertEquals(0, store.stateOf(NEAR).pieces());
        Assertions.assertTrue(Files.notExists(this.folder.resolve("0/0_0.gz")));
    }
}
