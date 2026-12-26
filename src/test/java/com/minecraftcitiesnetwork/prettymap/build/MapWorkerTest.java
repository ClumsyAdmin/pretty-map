package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.shape.Packs;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

@Timeout(60)
@Isolated("It waits for a thread that works against the clock")
class MapWorkerTest {

    @TempDir
    private Path folder;
    private final BlockingQueue<MapWorker.Change> changes = new LinkedBlockingQueue<>();
    private final TroublesTest.Log log = new TroublesTest.Log();
    /** So many times nobody can be told what is new. */
    private final AtomicInteger deaf = new AtomicInteger();

    private void hear(@NotNull MapWorker.Change change) {
        if (this.deaf.getAndDecrement() > 0) {
            throw new IllegalStateException("made up by a test");
        }
        this.changes.add(change);
    }

    /** What the server has in memory: nothing, until the test puts it there. */
    private static class Memory implements LiveChunks {

        final Map<ChunkPlace, List<ChunkSection>> chunks = new ConcurrentHashMap<>();
        final Queue<ChunkPlace> built = new ConcurrentLinkedQueue<>();

        void build(@NotNull ChunkPlace chunk, @NotNull String kind) {
            this.chunks.put(chunk, List.of(new ChunkSection(4, new String[] {kind}, null)));
            this.built.add(chunk);
        }

        @Override
        public @NotNull Collection<ChunkPlace> changed() {
            List<ChunkPlace> changed = new ArrayList<>();
            for (ChunkPlace next = this.built.poll(); next != null; next = this.built.poll()) {
                changed.add(next);
            }
            return changed;
        }

        @Override
        public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
            return this.chunks.get(chunk);
        }

        @Override
        public boolean holds(@NotNull ChunkPlace chunk) {
            return this.chunks.containsKey(chunk);
        }
    }

    private Packs packs;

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
        run(world("one", "region"), LiveChunks.NONE, 100, body);
    }

    private void run(@NotNull MapWorld world, @NotNull LiveChunks live, int percent, @NotNull ThrowingBody body)
            throws IOException, InterruptedException {
        Path out = this.folder.resolve("map");
        Files.createDirectories(out);
        this.packs = new Packs(List.of(this.folder.resolve("pack")), name -> Map.of(), Logger.getLogger("test"));
        MapWorker worker = new MapWorker(this.packs, new ShapeFiles(out), new PropFiles(out), () -> false, () -> percent,
                this::hear, this.log.logger());
        worker.add(world, out, live, (store, ground) -> { });
        Thread thread = Thread.ofPlatform().start(worker);
        try {
            body.run(worker);
        } finally {
            worker.stop();
            thread.join();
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

    @Test
    void anotherPackIsUsedWithoutARestart() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        run(worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            Path other = this.folder.resolve("other-pack/assets/minecraft");
            Files.createDirectories(other.resolve("models"));
            this.packs.add(List.of(this.folder.resolve("other-pack")));
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "pages load the shapes again");
            Assertions.assertEquals(1, worker.done(), "but nothing looks different");
            // With all six sides stone fills more of its place
            String sides = Stream.of("up", "down", "north", "south", "west", "east")
                    .map(side -> "\"" + side + "\":{\"texture\":\"#a\"}").collect(Collectors.joining(","));
            Files.writeString(other.resolve("models/cube.json"), "{\"textures\":{\"a\":\"none\"},\"elements\":["
                    + "{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{" + sides + "}}]}");
            this.packs.add(List.of(this.folder.resolve("other-pack")));
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS));
            for (int i = 0; i < 100 && worker.done() < 2; i++) {
                Thread.sleep(50);
            }
            Assertions.assertEquals(2, worker.done(), "drawn anew");
        });
    }

    @Test
    void aWorldThatFailsLeavesTheOthersAlone() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        TestWorld.write(this.folder.resolve("other"), 100, "minecraft:gold_block", "minecraft:stone");
        Memory broken = new Memory() {

            @Override
            public @NotNull Collection<ChunkPlace> changed() {
                throw new IllegalStateException("made up by a test");
            }
        };
        Memory fine = new Memory();
        run(world("one", "region"), broken, 100, worker -> {
            worker.add(world("two", "other"), this.folder.resolve("map/worlds/two"), fine, (store, ground) -> { });
            // Both are drawn, also the one that cannot say what is new
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS));
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS));
            fine.build(new ChunkPlace(7, 7), "minecraft:stone");
            MapWorker.Change change = this.changes.poll(20, TimeUnit.SECONDS);
            Assertions.assertNotNull(change, "the other world goes on");
            Assertions.assertEquals("two", change.world());
            Thread.sleep(1000);
            Assertions.assertFalse(worker.hasEnded());
            Assertions.assertTrue(worker.isInTrouble());
            Assertions.assertEquals(1, this.log.count("Could not look for changes in one"));
        });
    }

    @Test
    void whatCouldNotBeToldIsToldLater() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        Memory live = new Memory();
        run(world("one", "region"), live, 100, worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            this.deaf.set(3);
            live.build(new ChunkPlace(7, 7), "minecraft:gold_block");
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the change");
            Assertions.assertEquals(2, worker.done());
            Assertions.assertEquals(1, this.log.count("Could not show what is new in one"));
        });
    }

    @Test
    void aChunkThatCannotBeReadDoesNotLoseTheOthers() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        AtomicInteger failures = new AtomicInteger(3);
        ChunkPlace bad = new ChunkPlace(6, 6);
        Memory live = new Memory() {

            @Override
            public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
                if (chunk.equals(bad) && holds(bad) && failures.getAndDecrement() > 0) {
                    throw new IllegalStateException("made up by a test");
                }
                return super.blocks(chunk);
            }
        };
        run(world("one", "region"), live, 100, worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            live.build(bad, "minecraft:gold_block");
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the change that failed at first");
            Assertions.assertTrue(failures.get() < 0);
        });
    }

    @Test
    void itIsKnownWhenTheThreadHasEnded() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        Files.createDirectories(this.folder.resolve("map"));
        Files.writeString(this.folder.resolve("map/looks.txt"), "not\na number");
        run(worker -> {
            for (int i = 0; i < 500 && !worker.hasEnded(); i++) {
                Thread.sleep(10);
            }
            Assertions.assertTrue(worker.hasEnded());
            Assertions.assertEquals(1, this.log.count("The map stopped updating."));
        });
    }

    /** With a share of one percent, drawing rests for a hundred times as long as it works. */
    @Test
    void changesAreFoundAndShownWhileNewLandHasToWait() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        List<Long> asked = new CopyOnWriteArrayList<>();
        Memory live = new Memory() {

            @Override
            public @NotNull Collection<ChunkPlace> changed() {
                asked.add(System.nanoTime());
                return super.changed();
            }
        };
        MapWorld large = new MapWorld("one", "one", this.folder.resolve("region"), new MapArea(128, 128, 1000, 63),
                WorldKind.LAND);
        run(large, live, 1, worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            // The place that was just drawn has its rest first, which is up to four seconds
            Thread.sleep(4500);
            int done = worker.done();
            Assertions.assertTrue(worker.left() > 20, "new land waits: " + worker.left() + " left");
            asked.clear();
            long start = System.nanoTime();
            live.build(new ChunkPlace(7, 7), "minecraft:gold_block");
            Assertions.assertNotNull(this.changes.poll(3, TimeUnit.SECONDS), "the change");
            Thread.sleep(Math.max(0, 3000 - (System.nanoTime() - start) / 1_000_000));
            Assertions.assertTrue(asked.size() >= 8, "asked " + asked.size() + " times in three seconds");
            Assertions.assertTrue(worker.done() - done < 6, "drew " + (worker.done() - done) + " in three seconds");
        });
    }
}
