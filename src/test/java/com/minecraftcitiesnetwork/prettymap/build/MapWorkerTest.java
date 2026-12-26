package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(60)
class MapWorkerTest {

    @TempDir
    private Path folder;
    private final BlockingQueue<MapWorker.Change> changes = new LinkedBlockingQueue<>();

    @BeforeEach
    void pack() throws IOException {
        Path pack = this.folder.resolve("pack/assets/minecraft");
        Files.createDirectories(pack.resolve("blockstates"));
        Files.createDirectories(pack.resolve("models"));
        for (String block : new String[] {"stone", "gold_block", "black_concrete"}) {
            Files.writeString(pack.resolve("blockstates/" + block + ".json"),
                    "{\"variants\":{\"\":{\"model\":\"cube\"}}}");
        }
        Files.writeString(pack.resolve("models/cube.json"), "{\"textures\":{\"a\":\"none\"},\"elements\":[{\"from\":"
                + "[0,0,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#a\"},\"down\":{\"texture\":\"#a\"}}}]}");
    }

    private void run(@NotNull ThrowingBody body) throws IOException, InterruptedException {
        Path out = this.folder.resolve("map");
        try (Assets assets = new Assets(List.of(this.folder.resolve("pack")), Logger.getLogger("test"))) {
            MapWorker worker = new MapWorker(new BlockShapes(assets, name -> Map.of(), ShapeFiles.known(out)),
                    new ShapeFiles(out), () -> false, () -> 100, this.changes::add, Logger.getLogger("test"));
            worker.add(world("one", "region"), out, LiveChunks.NONE, (store, ground) -> { });
            Thread thread = Thread.ofPlatform().start(worker);
            try {
                body.run(worker);
            } finally {
                thread.interrupt();
                thread.join();
            }
        }
    }

    private @NotNull MapWorld world(@NotNull String id, @NotNull String regions) {
        return new MapWorld(id, id, this.folder.resolve(regions), new MapArea(128, 128, 60, 63), WorldKind.LAND);
    }

    @FunctionalInterface
    private interface ThrowingBody {

        void run(@NotNull MapWorker worker) throws IOException, InterruptedException;
    }

    @Test
    void aSecondWorldLeavesTheFirstAlone() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        TestWorld.write(this.folder.resolve("other"), 100, "minecraft:gold_block", "minecraft:stone");
        run(worker -> Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS)));
        byte[] first = Files.readAllBytes(this.folder.resolve("map/list.gz"));
        run(worker -> {
            worker.add(world("two", "other"), this.folder.resolve("map/worlds/two"), LiveChunks.NONE,
                    (store, ground) -> { });
            MapWorker.Change change = this.changes.poll(20, TimeUnit.SECONDS);
            Assertions.assertNotNull(change);
            Assertions.assertEquals("two", change.world());
            Assertions.assertEquals(1, worker.done());
        });
        Assertions.assertArrayEquals(first, Files.readAllBytes(this.folder.resolve("map/list.gz")));
        Assertions.assertTrue(Files.exists(this.folder.resolve("map/worlds/two/list.gz")));
    }

    @Test
    void onlyLandWithOtherBlocksIsDrawnAgain() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        run(worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            Assertions.assertEquals(1, worker.done());
            // Saved again, but nobody built anything
            TestWorld.write(this.folder.resolve("region"), 200, "minecraft:stone", "minecraft:stone");
            Assertions.assertNull(this.changes.poll(7, TimeUnit.SECONDS));
            Assertions.assertEquals(1, worker.done());
            TestWorld.write(this.folder.resolve("region"), 300, "minecraft:stone", "minecraft:gold_block");
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the change");
        });
        // What was built while the map was not running is found as well, and nothing else is drawn
        run(worker -> {
            Assertions.assertNull(this.changes.poll(3, TimeUnit.SECONDS));
            Assertions.assertEquals(0, worker.done());
        });
        TestWorld.write(this.folder.resolve("region"), 400, "minecraft:gold_block", "minecraft:gold_block");
        run(worker -> Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS)));
    }
}
