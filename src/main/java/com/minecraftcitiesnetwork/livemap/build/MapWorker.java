package com.minecraftcitiesnetwork.livemap.build;

import com.minecraftcitiesnetwork.livemap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.livemap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.livemap.city.Patch;
import com.minecraftcitiesnetwork.livemap.city.PatchBuilder;
import com.minecraftcitiesnetwork.livemap.shape.BlockShapes;
import com.minecraftcitiesnetwork.livemap.store.GroundMap;
import com.minecraftcitiesnetwork.livemap.store.PieceStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps the map of one world up to date, on one thread of its own. It never asks the server for blocks: it looks which
 * chunks were saved again, reads those from disk, and draws the patches whose blocks are others than before.
 */
public final class MapWorker implements Runnable {

    private static final int CHUNKS = Patch.SIZE / 16;
    private static final int MARGIN = PatchBuilder.MARGIN / 16;
    private static final long LOOK_EVERY = 5_000;
    private static final long SAVE_EVERY = 20_000;
    /** Somebody may be watching a place that changed, so it is shown sooner than new land. */
    private static final long SHOW_CHANGE_WITHIN = 3_000;
    private static final long REST = 1_000;
    private static final long WAIT_WHILE_BUSY = 2_000;
    private static final int TRIES = 3;

    /** What open pages have to hear: which files are different now. */
    public record Change(@NotNull List<PieceStore.Key> files) {
    }

    private final MapArea area;
    private final RegionFolder regions;
    private final Path folder;
    private final BlockShapes shapes;
    private final ShapeFiles shapeFiles;
    private final PieceStore store;
    private final GroundMap ground;
    private final ChunkLedger ledger;
    private final BooleanSupplier isServerBusy;
    private final IntSupplier share;
    private final Consumer<Change> listener;
    private final Logger logger;

    private final Map<ChunkLedger.Place, Long> lastTouched = new HashMap<>();
    private final Map<ChunkLedger.Place, Integer> failed = new HashMap<>();
    /** Cannot be drawn. Left alone until something in them changes. */
    private final Set<ChunkLedger.Place> broken = new HashSet<>();
    private volatile boolean isRedrawWanted;
    private volatile int left;
    private volatile int done;
    private volatile long lastDrawn;
    private long lastLook;
    private long lastSave = System.currentTimeMillis();
    private boolean isUnsaved;
    private PatchBuilder builder;
    private final Set<ChunkLedger.Place> changed = new HashSet<>();
    private final Set<PieceStore.Key> unsent = new HashSet<>();

    public MapWorker(@NotNull MapArea area, @NotNull Path regions, @NotNull Path folder, @NotNull BlockShapes shapes,
                     @NotNull ShapeFiles shapeFiles, @NotNull PieceStore store, @NotNull BooleanSupplier isServerBusy,
                     @NotNull IntSupplier share, @NotNull Consumer<Change> listener, @NotNull Logger logger)
            throws IOException {
        this.area = area;
        this.regions = new RegionFolder(regions);
        this.folder = folder;
        this.shapes = shapes;
        this.shapeFiles = shapeFiles;
        this.store = store;
        this.ground = new GroundMap(folder.resolve("ground.gz"), area.west(), area.north(), area.steps());
        this.ledger = new ChunkLedger(folder.resolve("chunks.gz"));
        this.isServerBusy = isServerBusy;
        this.share = share;
        this.listener = listener;
        this.logger = logger;
    }

    /** Draws everything anew, while the old map stays on show. */
    public void redrawAll() {
        this.isRedrawWanted = true;
    }

    /** Patches that still have to be drawn. */
    public int left() {
        return this.left;
    }

    /** Patches drawn since the start. */
    public int done() {
        return this.done;
    }

    /** When something was last drawn, in milliseconds since 1970, or 0. */
    public long lastDrawn() {
        return this.lastDrawn;
    }

    @Override
    public void run() {
        try {
            if (!this.ledger.load()) {
                this.store.clear();
            }
            if (this.shapeFiles.start(this.shapes)) {
                this.ledger.forget(null);
            }
            while (!Thread.currentThread().isInterrupted()) {
                turn();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.SEVERE, "The map stopped updating.", ex);
        } finally {
            // Whatever is not written down now is only drawn once more after the next start
            boolean wasInterrupted = Thread.interrupted();
            save();
            if (wasInterrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void turn() throws InterruptedException {
        if (this.isRedrawWanted) {
            this.isRedrawWanted = false;
            this.failed.clear();
            this.broken.clear();
            this.ledger.forget(null);
        }
        if (System.currentTimeMillis() - this.lastLook > LOOK_EVERY) {
            look();
            this.lastLook = System.currentTimeMillis();
        }
        ChunkLedger.Place next = next();
        if (next == null) {
            this.changed.clear();
            save();
            Thread.sleep(REST);
            return;
        }
        while (this.isServerBusy.getAsBoolean()) {
            Thread.sleep(WAIT_WHILE_BUSY);
        }
        boolean isChange = this.changed.remove(next);
        long start = System.nanoTime();
        try {
            draw(next);
        } catch (RuntimeException ex) {
            this.broken.add(next);
            this.logger.log(Level.SEVERE, "Could not draw the map at block " + next.x() * Patch.SIZE + ", "
                    + next.z() * Patch.SIZE + ". Drawing the rest without it.", ex);
        }
        long took = (System.nanoTime() - start) / 1_000_000;
        if (System.currentTimeMillis() - this.lastSave > (isChange ? SHOW_CHANGE_WITHIN : SAVE_EVERY)) {
            save();
        }
        int percent = Math.min(100, Math.max(1, this.share.getAsInt()));
        Thread.sleep(took * (100 - percent) / percent);
    }

    /** The patch nearest to the middle that is not drawn yet. */
    private @Nullable ChunkLedger.Place next() {
        List<ChunkLedger.Place> open = patches().stream()
                .filter(patch -> !this.ledger.drawn().contains(patch) && !this.broken.contains(patch)).toList();
        this.left = open.size();
        return open.stream().min(Comparator.comparingDouble(patch -> (this.changed.contains(patch) ? 0
                        : 1 + this.area.distance(patch.x(), patch.z()))
                        + 1000 * this.failed.getOrDefault(patch, 0)))
                .orElse(null);
    }

    private @NotNull List<ChunkLedger.Place> patches() {
        List<ChunkLedger.Place> all = new ArrayList<>();
        int reach = this.area.radius() / Patch.SIZE + 1;
        int x = Math.floorDiv(this.area.middleX(), Patch.SIZE);
        int z = Math.floorDiv(this.area.middleZ(), Patch.SIZE);
        for (int i = z - reach; i <= z + reach; i++) {
            for (int k = x - reach; k <= x + reach; k++) {
                if (this.area.holds(k, i)) {
                    all.add(new ChunkLedger.Place(k, i));
                }
            }
        }
        return all;
    }

    /** Finds the chunks that were saved again with other blocks. */
    private void look() {
        Set<ChunkLedger.Place> places = new HashSet<>();
        for (ChunkLedger.Place patch : patches()) {
            places.add(new ChunkLedger.Place(patch.x() * CHUNKS >> 5, patch.z() * CHUNKS >> 5));
        }
        for (ChunkLedger.Place region : places) {
            try {
                Path file = this.regions.file(region.x(), region.z());
                long touched = Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : 0;
                if (touched == this.lastTouched.getOrDefault(region, -1L)) {
                    continue;
                }
                int[] savedAt = this.regions.savedAt(region.x(), region.z());
                if (savedAt == null || look(region, savedAt)) {
                    this.lastTouched.put(region, touched);
                }
            } catch (IOException ex) {
                this.logger.log(Level.FINE, "Will look at region " + region + " again later", ex);
            }
        }
    }

    private boolean look(@NotNull ChunkLedger.Place region, int @NotNull [] savedAt) {
        boolean isComplete = true;
        for (int i = 0; i < savedAt.length; i++) {
            int x = region.x() * 32 + i % 32;
            int z = region.z() * 32 + i / 32;
            int was = this.ledger.savedAt(x, z);
            ChunkLedger.Place patch = patchOf(x, z);
            if (savedAt[i] == was || !this.ledger.drawn().contains(patch)) {
                continue;
            }
            try {
                int fingerprint = fingerprint(this.regions.chunk(x, z));
                this.isUnsaved = true;
                if (this.ledger.look(x, z, savedAt[i], fingerprint) || was == 0) {
                    this.ledger.forget(patchesAround(x, z));
                    this.changed.addAll(patchesAround(x, z));
                    this.broken.removeAll(patchesAround(x, z));
                }
            } catch (IOException ex) {
                isComplete = false;
                this.logger.log(Level.FINE, "Will look at chunk " + x + ", " + z + " again later", ex);
            }
        }
        return isComplete;
    }

    private static @NotNull ChunkLedger.Place patchOf(int chunkX, int chunkZ) {
        return new ChunkLedger.Place(Math.floorDiv(chunkX, CHUNKS), Math.floorDiv(chunkZ, CHUNKS));
    }

    /** All patches that look at the chunk while they are drawn. */
    private static @NotNull Set<ChunkLedger.Place> patchesAround(int chunkX, int chunkZ) {
        Set<ChunkLedger.Place> around = new HashSet<>();
        for (int z = -MARGIN; z <= MARGIN; z += MARGIN) {
            for (int x = -MARGIN; x <= MARGIN; x += MARGIN) {
                around.add(patchOf(chunkX + x, chunkZ + z));
            }
        }
        return around;
    }

    private static int fingerprint(@Nullable List<ChunkSection> sections) {
        int sum = 1;
        if (sections != null) {
            for (ChunkSection section : sections) {
                sum = sum * 31 + section.fingerprint();
            }
        }
        return sum;
    }

    private void draw(@NotNull ChunkLedger.Place place) {
        int fromX = place.x() * CHUNKS - MARGIN;
        int fromZ = place.z() * CHUNKS - MARGIN;
        int across = CHUNKS + 2 * MARGIN;
        Map<ChunkLedger.Place, int[]> times = new HashMap<>();
        Map<ChunkLedger.Place, List<ChunkSection>> chunks = new HashMap<>();
        Set<ChunkLedger.Place> others = new HashSet<>();
        try {
            for (int i = 0; i < across * across; i++) {
                int x = fromX + i % across;
                int z = fromZ + i / across;
                ChunkLedger.Place region = new ChunkLedger.Place(x >> 5, z >> 5);
                if (!times.containsKey(region)) {
                    times.put(region, this.regions.savedAt(region.x(), region.z()));
                }
                List<ChunkSection> sections = times.get(region) == null ? null : this.regions.chunk(x, z);
                chunks.put(new ChunkLedger.Place(x, z), sections == null ? List.of() : sections);
                int savedAt = times.get(region) == null ? 0 : times.get(region)[(x & 31) + (z & 31) * 32];
                if (this.ledger.look(x, z, savedAt, fingerprint(sections))) {
                    others.addAll(patchesAround(x, z));
                }
            }
        } catch (IOException ex) {
            if (this.failed.merge(place, 1, Integer::sum) < TRIES) {
                return;
            }
            this.logger.log(Level.WARNING, "Drawing the map without some chunks that cannot be read.", ex);
        }
        try {
            // Its large working memory goes away again as soon as there is nothing left to draw
            PatchBuilder builder = this.builder == null ? new PatchBuilder(this.shapes) : this.builder;
            this.builder = builder;
            Patch patch = builder.build(place.x(), place.z(), (x, z) -> chunks.getOrDefault(
                    new ChunkLedger.Place(x, z), List.of()));
            this.shapeFiles.saveIfGrown(this.shapes);
            this.unsent.addAll(this.store.put(place.x(), place.z(), patch));
            this.ground.put(place.x(), place.z(), patch.ground());
            this.ledger.forget(others);
            this.ledger.drawn().add(place);
            this.failed.remove(place);
            this.isUnsaved = true;
            this.done++;
            this.lastDrawn = System.currentTimeMillis();
        } catch (IOException ex) {
            this.failed.merge(place, 1, Integer::sum);
            this.logger.log(Level.WARNING, "Could not write a piece of the map. Trying again later.", ex);
        }
    }

    private void save() {
        this.lastSave = System.currentTimeMillis();
        if (this.left == 0) {
            this.builder = null;
        }
        if (!this.isUnsaved) {
            return;
        }
        try {
            if (!this.unsent.isEmpty()) {
                this.unsent.addAll(this.ground.draw(this.store, this.folder.resolve("tops.gz")));
                this.store.save();
                this.listener.accept(new Change(List.copyOf(this.unsent)));
                this.unsent.clear();
            }
            // Last, so that nothing counts as drawn that the page cannot load yet
            this.ledger.save();
            this.isUnsaved = false;
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not save the map. Trying again later.", ex);
        }
    }
}
