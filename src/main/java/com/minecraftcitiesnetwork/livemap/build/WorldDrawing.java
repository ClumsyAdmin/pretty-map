package com.minecraftcitiesnetwork.livemap.build;

import com.minecraftcitiesnetwork.livemap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.livemap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.livemap.city.Patch;
import com.minecraftcitiesnetwork.livemap.city.PatchBuilder;
import com.minecraftcitiesnetwork.livemap.city.PatchView;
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
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The map of one world: which chunks were saved again, which patches have to be drawn, and how to draw one. It never
 * asks the server for blocks, but reads them from disk. Only the thread of {@link MapWorker} may use it.
 */
final class WorldDrawing {

    private static final int CHUNKS = Patch.SIZE / 16;
    private static final int MARGIN = PatchBuilder.MARGIN / 16;
    private static final long SAVE_EVERY = 20_000;
    /** Somebody may be watching a place that changed, so it is shown sooner than new land. */
    private static final long SHOW_CHANGE_WITHIN = 3_000;
    private static final int TRIES = 3;

    /** A patch to draw. The one with the lowest rank comes first. */
    record Task(@NotNull WorldDrawing world, @NotNull ChunkLedger.Place place, double rank) {
    }

    private final MapWorld world;
    private final MapArea area;
    private final RegionFolder regions;
    private final Path folder;
    private final PieceStore store;
    private final GroundMap ground;
    private final ChunkLedger ledger;
    private final Logger logger;

    private final Map<ChunkLedger.Place, Long> lastTouched = new HashMap<>();
    private final Map<ChunkLedger.Place, Integer> failed = new HashMap<>();
    /** Cannot be drawn. Left alone until something in them changes. */
    private final Set<ChunkLedger.Place> broken = new HashSet<>();
    private final Set<ChunkLedger.Place> changed = new HashSet<>();
    private final Set<PieceStore.Key> unsent = new HashSet<>();
    private int left;
    private long lastSave = System.currentTimeMillis();
    private boolean isUnsaved;
    private boolean isChangeUnsaved;

    WorldDrawing(@NotNull MapWorld world, @NotNull Path folder, @NotNull Logger logger) throws IOException {
        this.world = world;
        this.area = world.area();
        this.regions = new RegionFolder(world.regions());
        this.folder = folder;
        this.store = new PieceStore(folder);
        this.ground = new GroundMap(folder.resolve("ground.gz"), this.area.west(), this.area.north(),
                this.area.steps());
        this.ledger = new ChunkLedger(folder.resolve("chunks.gz"));
        this.logger = logger;
        if (!this.ledger.load()) {
            this.store.clear();
        }
    }

    /** Draws everything anew, while the old map stays on show. */
    void redraw() {
        this.failed.clear();
        this.broken.clear();
        this.ledger.forget(null);
    }

    /** Patches that still have to be drawn, as of the last {@link #next()}. */
    int left() {
        return this.left;
    }

    /** What changed comes first, then what is nearest to the middle. Null when everything is drawn. */
    @Nullable Task next() {
        List<ChunkLedger.Place> open = patches().stream()
                .filter(patch -> !this.ledger.drawn().contains(patch) && !this.broken.contains(patch)).toList();
        this.left = open.size();
        if (open.isEmpty()) {
            this.changed.clear();
        }
        return open.stream().map(patch -> new Task(this, patch, rank(patch)))
                .min(Comparator.comparingDouble(Task::rank)).orElse(null);
    }

    private double rank(@NotNull ChunkLedger.Place patch) {
        return (this.changed.contains(patch) ? 0 : 1 + this.area.distance(patch.x(), patch.z()))
                + 1000 * this.failed.getOrDefault(patch, 0);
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
    void look() {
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

    /** Returns whether the patch is drawn now. */
    boolean draw(@NotNull ChunkLedger.Place place, @NotNull PatchBuilder builder, @NotNull Shapes shapes) {
        this.isChangeUnsaved |= this.changed.remove(place);
        try {
            return drawPatch(place, builder, shapes);
        } catch (RuntimeException ex) {
            this.broken.add(place);
            this.logger.log(Level.SEVERE, "Could not draw " + this.world.id() + " at block " + place.x() * Patch.SIZE
                    + ", " + place.z() * Patch.SIZE + ". Drawing the rest without it.", ex);
            return false;
        }
    }

    private boolean drawPatch(@NotNull ChunkLedger.Place place, @NotNull PatchBuilder builder,
                              @NotNull Shapes shapes) {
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
                return false;
            }
            this.logger.log(Level.WARNING, "Drawing the map without some chunks that cannot be read.", ex);
        }
        try {
            Patch patch = builder.build(new PatchView(place.x(), place.z(), this.world.kind()), (x, z) -> chunks.getOrDefault(
                    new ChunkLedger.Place(x, z), List.of()));
            shapes.saveIfGrown();
            this.unsent.addAll(this.store.put(patch.pieces()));
            patch.ground().forEach(ground -> this.ground.put(place.x(), place.z(), ground));
            this.ledger.forget(others);
            this.ledger.drawn().add(place);
            this.failed.remove(place);
            this.isUnsaved = true;
            return true;
        } catch (IOException ex) {
            this.failed.merge(place, 1, Integer::sum);
            this.logger.log(Level.WARNING, "Could not write a piece of the map. Trying again later.", ex);
            return false;
        }
    }

    /** Has to come before pieces with new kinds of block are written. */
    @FunctionalInterface
    interface Shapes {

        void saveIfGrown() throws IOException;
    }

    boolean isSaveDue() {
        return this.isUnsaved && System.currentTimeMillis() - this.lastSave
                > (this.isChangeUnsaved ? SHOW_CHANGE_WITHIN : SAVE_EVERY);
    }

    /** Shows what was drawn since the last time. Returns the files that are different now, or null. */
    @Nullable MapWorker.Change save() {
        this.lastSave = System.currentTimeMillis();
        if (!this.isUnsaved) {
            return null;
        }
        MapWorker.Change change = null;
        try {
            if (!this.unsent.isEmpty()) {
                this.unsent.addAll(this.ground.draw(this.store, this.folder.resolve("tops.gz")));
                this.store.save();
                change = new MapWorker.Change(this.world.id(), this.unsent.stream().map(this.store::stateOf).toList());
                this.unsent.clear();
            }
            // Last, so that nothing counts as drawn that the page cannot load yet
            this.ledger.save();
            this.isUnsaved = false;
            this.isChangeUnsaved = false;
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not save the map. Trying again later.", ex);
        }
        return change;
    }
}
