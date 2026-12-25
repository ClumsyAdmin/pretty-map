package com.minecraftcitiesnetwork.livemap.store;

import com.minecraftcitiesnetwork.livemap.city.Patch;
import com.minecraftcitiesnetwork.livemap.city.Piece;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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

    private static @NotNull Patch patch(int x, int z, int content) {
        byte[] bytes = {1, 0, (byte) content, 0};
        return new Patch(List.of(new Piece(0, x * 4, z * 4, bytes), new Piece(2, x, z, bytes)),
                new Patch.Ground(new short[1024], new int[1024]));
    }

    @Test
    void onlyFilesWithOtherContentAreReported() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        Assertions.assertEquals(Set.of(NEAR, SHARED), Set.copyOf(store.put(0, 0, patch(0, 0, 1))));
        Assertions.assertTrue(store.put(0, 0, patch(0, 0, 1)).isEmpty());
        int version = store.stateOf(NEAR).version();
        Assertions.assertEquals(2, store.put(0, 0, patch(0, 0, 2)).size());
        Assertions.assertTrue(store.stateOf(NEAR).version() > version);
    }

    @Test
    void neighboursInTheSameFileStay() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(0, 0, patch(0, 0, 1));
        store.put(1, 1, patch(1, 1, 2));
        Assertions.assertEquals(0b1001, store.stateOf(SHARED).pieces());
    }

    @Test
    void theListOutlivesARestart() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(0, 0, patch(0, 0, 1));
        store.save();
        PieceStore again = new PieceStore(this.folder);
        Assertions.assertEquals(store.stateOf(NEAR).version(), again.stateOf(NEAR).version());
        Assertions.assertTrue(again.put(0, 0, patch(0, 0, 1)).isEmpty());
    }

    @Test
    void landThatIsGoneLosesItsFile() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(0, 0, patch(0, 0, 1));
        store.put(0, 0, new Patch(List.of(), new Patch.Ground(new short[1024], new int[1024])));
        Assertions.assertEquals(0, store.stateOf(NEAR).pieces());
        Assertions.assertTrue(Files.notExists(this.folder.resolve("0/0_0.gz")));
    }
}
