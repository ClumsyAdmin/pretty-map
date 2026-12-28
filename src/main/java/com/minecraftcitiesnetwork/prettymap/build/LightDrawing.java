package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.LitSection;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.city.LampLight;
import com.minecraftcitiesnetwork.prettymap.city.Looks;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.store.LightFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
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
 * Finds out where lamps shine at night, in a world under an open sky. It reads chunks only from the files that the server has
 * saved, and only while there is nothing to draw: one region file after the other, a few chunks at a time.
 */
final class LightDrawing {

    /** How often to look for chunks that were saved again. */
    private static final long LOOK_EVERY = 60_000;
    /** So many chunks take less than a hundredth of a second, so that a change need not wait for them. */
    private static final int AT_ONCE = 50;
    private static final int REGION = 32;
    private static final int PATCH = Patch.SIZE / 16;
    private static final int CHUNK = 16;

    /** Which part of the world is on the map. */
    interface Shown {

        /** Another number for each other part of a patch. */
        int cut(int patchX, int patchZ);

        boolean holds(int blockX, int blockZ);
    }

    /** A region file that is just being read. The first number of its note is for what is on the map of it. */
    private static final class Work {

        private final ChunkPlace region;
        private final long touched;
        private final Deque<Integer> chunks = new ArrayDeque<>();
        private final int[] savedAt;
        private int[] note;
        private char[] cells;
        private byte[][] boxes;
        private boolean hasFailed;

        private Work(@NotNull ChunkPlace region, long touched, int @NotNull [] savedAt) {
            this.region = region;
            this.touched = touched;
            this.savedAt = savedAt;
        }
    }

    private final RegionFolder regions;
    private final LightFiles files;
    private final Shown shown;
    private final Logger logger;
    private final Map<ChunkPlace, Set<ChunkLedger.Place>> patches = new HashMap<>();
    private final Map<ChunkPlace, Long> lastTouched = new HashMap<>();
    private final Deque<ChunkPlace> open = new ArrayDeque<>();
    private @Nullable LampLight light;
    private @Nullable Work work;
    private long lastLook = -LOOK_EVERY;

    /** @param patches all that may be on the map */
    LightDrawing(@NotNull Path regions, @NotNull Path folder, @NotNull List<ChunkLedger.Place> patches, @NotNull Shown shown,
                 @NotNull Logger logger) throws IOException {
        this.regions = new RegionFolder(regions);
        this.files = new LightFiles(folder);
        this.shown = shown;
        this.logger = logger;
        for (ChunkLedger.Place patch : patches) {
            this.patches.computeIfAbsent(new ChunkPlace(patch.x() * PATCH >> 5, patch.z() * PATCH >> 5), region -> new HashSet<>())
                    .add(patch);
        }
    }

    void showLooks(@NotNull Looks looks) {
        this.light = new LampLight(looks);
    }

    /** Another part of the world is on the map now. */
    void lookAgain() {
        this.work = null;
        this.lastTouched.clear();
        this.lastLook = -LOOK_EVERY;
    }

    /** Goes on for a moment. Returns whether there was anything to do. */
    boolean goOn(long now) {
        if (this.light == null) {
            return false;
        }
        if (this.work == null && this.open.isEmpty() && now - this.lastLook >= LOOK_EVERY) {
            this.lastLook = now;
            this.patches.keySet().stream().filter(region -> touchedAt(region) != this.lastTouched.getOrDefault(region, 0L))
                    .forEach(this.open::add);
        }
        if (this.work == null && this.open.isEmpty()) {
            return false;
        }
        ChunkPlace region = this.work == null ? this.open.poll() : this.work.region;
        try {
            if (this.work == null) {
                this.work = start(region);
            }
            if (this.work != null) {
                read(this.work);
            }
        } catch (IOException | RuntimeException ex) {
            // The next look finds it again
            this.work = null;
            this.logger.log(Level.FINE, "Will look for lamps in region " + region + " again later", ex);
        } finally {
            close();
        }
        return true;
    }

    /** 0 when there is no such file. */
    private long touchedAt(@NotNull ChunkPlace region) {
        return this.regions.file(region.x(), region.z()).toFile().lastModified();
    }

    private @Nullable Work start(@NotNull ChunkPlace region) throws IOException {
        // Before the file is read, so that whatever is saved meanwhile counts as new
        long touched = touchedAt(region);
        int[] savedAt = this.regions.savedAt(region.x(), region.z());
        if (savedAt == null) {
            return null;
        }
        Work work = new Work(region, touched, savedAt);
        int cut = 0;
        for (int i = 0; i < REGION * REGION / PATCH / PATCH; i++) {
            int x = region.x() * REGION / PATCH + i % (REGION / PATCH);
            int z = region.z() * REGION / PATCH + i / (REGION / PATCH);
            cut = cut * 31 + (isOnMap(region, x, z) ? this.shown.cut(x, z) : LandCut.NOTHING);
        }
        int[] note = this.files.note(region.x(), region.z());
        if (note == null || note.length != RegionFolder.CHUNKS + 1 || note[0] != cut) {
            note = new int[RegionFolder.CHUNKS + 1];
            note[0] = cut;
            work.cells = new char[LightFiles.WIDE * LightFiles.WIDE];
            work.boxes = new byte[LightFiles.CHUNKS][];
        }
        work.note = note;
        for (int i = 0; i < RegionFolder.CHUNKS; i++) {
            if (savedAt[i] != note[i + 1]
                    && isOnMap(region, Math.floorDiv(region.x() * REGION + i % REGION, PATCH),
                    Math.floorDiv(region.z() * REGION + i / REGION, PATCH))) {
                work.chunks.add(i);
            }
        }
        return work;
    }

    private boolean isOnMap(@NotNull ChunkPlace region, int patchX, int patchZ) {
        return this.patches.get(region).contains(new ChunkLedger.Place(patchX, patchZ));
    }

    private void read(@NotNull Work work) throws IOException {
        if (work.cells == null && !work.chunks.isEmpty()) {
            work.cells = this.files.cells(work.region.x(), work.region.z());
            work.boxes = this.files.boxes(work.region.x(), work.region.z());
        }
        for (int i = 0; i < AT_ONCE && !work.chunks.isEmpty(); i++) {
            int chunk = work.chunks.poll();
            try {
                read(work, chunk);
                work.note[chunk + 1] = work.savedAt[chunk];
            } catch (IOException ex) {
                work.hasFailed = true;
                this.logger.log(Level.FINE, "Will look for lamps in chunk " + chunk + " of region " + work.region + " again later", ex);
            }
        }
        if (!work.chunks.isEmpty()) {
            return;
        }
        if (work.cells != null) {
            this.files.put(work.region.x(), work.region.z(), work.cells);
            this.files.putBoxes(work.region.x(), work.region.z(), work.boxes);
            this.files.saveList();
            // Last, so that nothing counts as read that is not on disk yet
            this.files.saveNote(work.region.x(), work.region.z(), work.note);
        }
        if (!work.hasFailed) {
            this.lastTouched.put(work.region, work.touched);
        }
        this.work = null;
    }

    private void read(@NotNull Work work, int chunk) throws IOException {
        int x = work.region.x() * REGION + chunk % REGION;
        int z = work.region.z() * REGION + chunk / REGION;
        int cut = this.shown.cut(Math.floorDiv(x, PATCH), Math.floorDiv(z, PATCH));
        List<LitSection> sections = cut == LandCut.NOTHING ? null : this.regions.litChunk(x, z);
        char[] cells = new char[LampLight.CELLS * LampLight.CELLS];
        work.boxes[chunk] = null;
        if (sections != null) {
            LampLight.Lit lit = this.light.find(sections, (column, row) -> cut == LandCut.WHOLE
                    || this.shown.holds(x * CHUNK + column, z * CHUNK + row));
            cells = lit.cells();
            work.boxes[chunk] = lit.boxes();
        }
        int corner = (chunk / REGION * LightFiles.WIDE + chunk % REGION) * LampLight.CELLS;
        for (int row = 0; row < LampLight.CELLS; row++) {
            System.arraycopy(cells, row * LampLight.CELLS, work.cells, corner + row * LightFiles.WIDE, LampLight.CELLS);
        }
    }

    private void close() {
        try {
            this.regions.close();
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Could not close a file of the world", ex);
        }
    }
}
