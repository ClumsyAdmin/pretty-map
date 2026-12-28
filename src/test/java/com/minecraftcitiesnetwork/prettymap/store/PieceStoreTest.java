package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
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
    void theListIsWrittenAsPagesReadIt() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(-2, 6, 1));
        store.put(patch(2, -4, 1));
        int version = store.version();
        Assertions.assertEquals("{\"version\":" + version + ",\"files\":{\"0\":[[-4,8],[12,-20],[1,1],[" + (version - 3)
                + ",2]],\"2\":[[-1,2],[3,-5],[1,1],[" + (version - 2) + ",2]]}}", new String(Pack.unzip(store.list()), StandardCharsets.UTF_8));
        store.save();
        PieceStore again = new PieceStore(this.folder);
        for (int level : new int[] {0, 2}) {
            Assertions.assertEquals(2, store.filesOf(level).size());
            Assertions.assertEquals(store.filesOf(level), again.filesOf(level));
        }
    }

    @Test
    void aListFromBeforeItHadColumnsIsStillRead() throws IOException {
        Files.write(this.folder.resolve("list.gz"),
                Pack.zip("{\"0\":[-4,12,1,7,4,-8,9,3],\"version\":11}".getBytes(StandardCharsets.UTF_8)));
        PieceStore store = new PieceStore(this.folder);
        Assertions.assertEquals(11, store.version());
        Assertions.assertEquals(List.of(new PieceStore.State(new PieceStore.Key(0, -4, 12), 1, 7),
                new PieceStore.State(new PieceStore.Key(0, 4, -8), 9, 3)), store.filesOf(0));
    }

    @Test
    void theOldestListsDoNotNameTheHighestVersion() throws IOException {
        Files.write(this.folder.resolve("list.gz"),
                Pack.zip("{\"0\":[-4,12,1,7],\"2\":[-1,3,1,5]}".getBytes(StandardCharsets.UTF_8)));
        PieceStore store = new PieceStore(this.folder);
        Assertions.assertEquals(7, store.version());
        store.put(patch(0, 0, 1));
        Assertions.assertTrue(store.stateOf(NEAR).version() > 7);
    }

    @Test
    void aMapThatWasDeletedAndDrawnAgainHasOtherVersions(@TempDir Path other) throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        PieceStore again = new PieceStore(other);
        again.put(patch(0, 0, 2));
        Assertions.assertNotEquals(store.stateOf(NEAR).version(), again.stateOf(NEAR).version());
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

    /** When the power fails, the last notes may not have come to the disk, but browsers keep what they were given. */
    @Test
    void aVersionThatNobodyNotedIsNotUsedAgain() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.put(patch(0, 0, 2));
        Path notes = this.folder.resolve("list.log");
        byte[] all = Files.readAllBytes(notes);
        Files.write(notes, Arrays.copyOf(all, all.length / 2));
        PieceStore again = new PieceStore(this.folder);
        again.put(patch(0, 0, 3));
        Assertions.assertTrue(again.stateOf(NEAR).version() > store.version());
        Assertions.assertTrue(again.stateOf(SHARED).version() > store.version());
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
        Assertions.assertFalse(Packer.isSmall(quick));
        Assertions.assertTrue(Packer.isSmall(small));
        Assertions.assertArrayEquals(Pack.unzip(quick), Pack.unzip(small));
        Assertions.assertEquals(version, again.stateOf(NEAR).version());
        Assertions.assertTrue(again.put(patch(0, 0, 1)).isEmpty());
        Assertions.assertFalse(store.put(patch(0, 0, 2)).isEmpty());
        Assertions.assertFalse(Packer.isSmall(Files.readAllBytes(file)));
    }

    @Test
    void piecesAreDenseOnlyWhereNobodyNotices() throws IOException {
        Random random = new Random(6);
        ByteBuffer before = ByteBuffer.wrap(DenseTest.piece(random, 50, 9));
        ByteBuffer after = ByteBuffer.wrap(before.array().clone());
        after.put(after.limit() - 5, (byte) (before.get(after.limit() - 5) + 1));
        PieceStore store = new PieceStore(this.folder);
        store.put(List.of(new Piece(0, 0, 0, before), new Piece(0, 1, 0, after)));
        Path file = this.folder.resolve("0/0_0.gz");
        byte[] plain = Pack.unzip(Files.readAllBytes(file));
        int version = store.stateOf(NEAR).version();
        Assertions.assertTrue(store.tidy(Long.MAX_VALUE));
        Assertions.assertTrue(Pack.unzip(Files.readAllBytes(file)).length < plain.length / 2);
        Assertions.assertTrue(store.put(List.of(new Piece(0, 0, 0, before))).isEmpty(), "the same piece");
        store.put(List.of(new Piece(0, 0, 0, after)));
        MapFile steps = store.read(NEAR, store.stateOf(NEAR).version(), version);
        byte[] now = Pack.unzip(Files.readAllBytes(file));
        Assertions.assertTrue(steps.packed().length < 200, "only what is different");
        // The page makes its older version plain before it takes these
        Assertions.assertArrayEquals(now, StepsReader.apply(plain, steps.packed()));
    }

    @Test
    void anOlderMapIsPackedAgain() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.save();
        // As older versions left it: nothing was packed in a hurry
        Files.writeString(this.folder.resolve("loose.txt"), "");
        PieceStore again = new PieceStore(this.folder);
        Assertions.assertTrue(again.tidy(System.currentTimeMillis()));
        again.save();
        PieceStore third = new PieceStore(this.folder);
        Assertions.assertTrue(third.tidy(System.currentTimeMillis()));
        Assertions.assertFalse(third.tidy(System.currentTimeMillis()), "only the one that was left");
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
