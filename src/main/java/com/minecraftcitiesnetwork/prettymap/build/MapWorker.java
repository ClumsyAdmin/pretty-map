package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import com.minecraftcitiesnetwork.prettymap.store.GroundMap;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps the maps of all worlds up to date, on one thread of its own. So however many worlds there are, drawing never
 * takes more than its share of the processor. When that is more than one core, others read chunks for it.
 */
public final class MapWorker implements Runnable {

    /** How often to ask the server what is different in its memory. */
    private static final long NOTICE_EVERY = 200;
    /** How often to look for chunks that were saved again. */
    private static final long LOOK_EVERY = 5_000;
    /** While the server is busy, changes may take this share of the time in percent, and new land none. */
    private static final int SHARE_WHILE_BUSY = 5;
    private static final int ONE_CORE = 100;
    /** After something went wrong that nobody expected. */
    private static final long TRY_AGAIN = 1_000;
    /** The builder's large working memory goes when there was nothing to draw for so long. */
    private static final long KEEP_BUILDER = 60_000;

    /**
     * What open pages have to hear.
     *
     * @param files   those that are different now
     * @param tops    the place in tops.gz and the new number for each height that is another one now
     * @param version the highest version that any file has now
     */
    public record Change(@NotNull String world, @NotNull List<PieceStore.State> files, @NotNull List<int[]> tops,
                         int version) {
    }

    private final BlockShapes shapes;
    private final ShapeFiles shapeFiles;
    private final BooleanSupplier isServerBusy;
    private final IntSupplier share;
    private final Consumer<Change> listener;
    private final Logger logger;
    private final Troubles troubles;

    /** @param folder where its map lies */
    private record Added(@NotNull MapWorld world, @NotNull Path folder, @NotNull LiveChunks live,
                         @NotNull BiConsumer<PieceStore, GroundMap> whenOpen) {
    }

    private final Queue<Added> added = new ConcurrentLinkedQueue<>();
    private final List<WorldDrawing> worlds = new ArrayList<>();
    private final ReadThreads readers = new ReadThreads();
    private final ThreadMXBean clock = ManagementFactory.getThreadMXBean();
    private long readersWorked;
    private final CountDownLatch stop = new CountDownLatch(1);
    private boolean isRedrawnAll;
    private volatile boolean isRedrawWanted;
    private volatile int left;
    private volatile int done;
    private volatile int missed;
    private volatile boolean hasEnded;
    private long lastLook;
    private long lastNotice;
    private long lastDraw;
    private PatchBuilder builder;

    public MapWorker(@NotNull BlockShapes shapes, @NotNull ShapeFiles shapeFiles,
                     @NotNull BooleanSupplier isServerBusy, @NotNull IntSupplier share,
                     @NotNull Consumer<Change> listener, @NotNull Logger logger) {
        this.shapes = shapes;
        this.shapeFiles = shapeFiles;
        this.isServerBusy = isServerBusy;
        this.share = share;
        this.listener = listener;
        this.logger = logger;
        this.troubles = new Troubles(logger);
    }

    /**
     * Takes one more world on. Any thread may call this.
     *
     * @param folder   where its map lies
     * @param whenOpen gets the files of the map, before anything is drawn
     */
    public void add(@NotNull MapWorld world, @NotNull Path folder, @NotNull LiveChunks live,
             @NotNull BiConsumer<PieceStore, GroundMap> whenOpen) {
        this.added.add(new Added(world, folder, live, whenOpen));
    }

    /** Draws everything anew, while the old map stays on show. */
    public void redrawAll() {
        this.isRedrawWanted = true;
    }

    /**
     * Ends the drawing at the next chunk, and then writes down what is only in memory. Interrupting the thread instead
     * would shut whatever file it has open, down to the models of blocks. Any thread may call this.
     */
    public void stop() {
        this.stop.countDown();
    }

    private boolean isStopped() {
        return this.stop.getCount() == 0;
    }

    /** Patches of all worlds that still have to be drawn. */
    public int left() {
        return this.left;
    }

    /** Whether nothing is drawn any more until the next start: the map was stopped, or could not go on. */
    public boolean hasEnded() {
        return this.hasEnded;
    }

    /** Whether something went wrong in the last minute that is tried again. */
    public boolean isInTrouble() {
        return this.troubles.isRecent(System.currentTimeMillis());
    }

    /** Changes that were only found after the server had saved them. */
    public int missed() {
        return this.missed;
    }

    /** Patches drawn since the start. */
    public int done() {
        return this.done;
    }

    @Override
    public void run() {
        try {
            this.isRedrawnAll = this.shapeFiles.start(this.shapes);
            while (!isStopped()) {
                try {
                    turn();
                } catch (RuntimeException ex) {
                    this.troubles.note("The map could not go on.", ex, System.currentTimeMillis());
                    rest(TRY_AGAIN);
                }
            }
        } catch (InterruptedException ex) {
            // Not marked again, as that would keep the last files from being written. The thread ends here anyway
            this.logger.log(Level.FINE, "The map was interrupted", ex);
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.SEVERE, "The map stopped updating.", ex);
        } finally {
            this.hasEnded = true;
            // The next start works out the shapes of blocks anyway, so the server need not wait for those
            saveWorlds();
            this.readers.close();
        }
    }

    private void turn() throws InterruptedException {
        openAdded();
        if (this.isRedrawWanted) {
            this.isRedrawWanted = false;
            this.worlds.forEach(WorldDrawing::redraw);
        }
        long now = System.currentTimeMillis();
        if (now - this.lastNotice >= NOTICE_EVERY) {
            this.lastNotice = now;
            each("look for changes in", world -> world.notice(now));
        }
        if (now - this.lastLook >= LOOK_EVERY) {
            this.lastLook = now;
            each("look at the saved files of", world -> world.look(now));
        }
        // Every world grows from its middle outwards, so that none has to wait for another to be finished
        WorldDrawing.Task next = this.worlds.stream().map(world -> world.next(now)).filter(Objects::nonNull)
                .min(Comparator.comparingDouble(WorldDrawing.Task::rank)).orElse(null);
        this.left = this.worlds.stream().mapToInt(WorldDrawing::left).sum();
        this.missed = this.worlds.stream().mapToInt(WorldDrawing::missed).sum();
        boolean isBusy = this.isServerBusy.getAsBoolean();
        if (next == null || isBusy && !next.isChange()) {
            show();
            if (this.worlds.stream().anyMatch(world -> world.isSaveDue(now))) {
                saveAll();
            }
            if (this.builder != null && now - this.lastDraw > KEEP_BUILDER) {
                this.builder = null;
                this.worlds.forEach(WorldDrawing::relax);
            }
            long due = this.worlds.stream().mapToLong(WorldDrawing::nextDue).min().orElse(Long.MAX_VALUE);
            rest(Math.clamp(Math.min(due, this.lastNotice + NOTICE_EVERY) - System.currentTimeMillis(), 1,
                    NOTICE_EVERY));
            return;
        }
        int percent = Math.clamp(this.share.getAsInt(), 1, isBusy ? SHARE_WHILE_BUSY : Integer.MAX_VALUE);
        long start = System.nanoTime();
        long worked = this.clock.getCurrentThreadCpuTime();
        if (this.builder == null) {
            this.builder = new PatchBuilder(this.shapes);
        }
        if (next.world().draw(next, this.builder, () -> this.shapeFiles.noteNames(this.shapes),
                percent > ONE_CORE)) {
            this.done++;
        }
        show();
        if (this.worlds.stream().anyMatch(world -> world.isSaveDue(now))) {
            saveAll();
        }
        this.lastDraw = System.currentTimeMillis();
        long byReaders = this.readers.worked();
        long work = this.clock.getCurrentThreadCpuTime() - worked + byReaders - this.readersWorked;
        this.readersWorked = byReaders;
        rest(Math.max(0, work * ONE_CORE / percent - (System.nanoTime() - start)) / 1_000_000);
    }

    /** Ends early when the map is stopped. */
    private void rest(long millis) throws InterruptedException {
        this.stop.await(millis, TimeUnit.MILLISECONDS);
    }

    private void openAdded() {
        for (Added next = this.added.poll(); next != null; next = this.added.poll()) {
            try {
                WorldDrawing drawing = new WorldDrawing(next.world, next.folder, next.live, this.readers,
                        this::isStopped, this.logger);
                if (this.isRedrawnAll) {
                    drawing.redraw();
                }
                this.worlds.add(drawing);
                next.whenOpen.accept(drawing.store(), drawing.ground());
                this.lastLook = 0;
            } catch (IOException | RuntimeException ex) {
                this.logger.log(Level.SEVERE, "The map of " + next.world.id() + " cannot be read and stays as it is.", ex);
            }
        }
    }

    /** Tells pages what is new. */
    private void show() {
        long now = System.currentTimeMillis();
        each("show what is new in", world -> world.show(now, this.listener));
    }

    private void saveAll() {
        try {
            this.shapeFiles.save(this.shapes);
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.WARNING, "Could not save the shapes of blocks. Trying again later.", ex);
        }
        saveWorlds();
    }

    private void saveWorlds() {
        long now = System.currentTimeMillis();
        each("save the map of", world -> world.save(now));
    }

    /**
     * Does something for every world. When that goes wrong for one of them, the others go on, and it is tried again when
     * it is due the next time.
     */
    private void each(@NotNull String what, @NotNull Consumer<WorldDrawing> work) {
        for (WorldDrawing world : this.worlds) {
            try {
                work.accept(world);
            } catch (RuntimeException ex) {
                this.troubles.note("Could not " + what + " " + world.id() + ".", ex, System.currentTimeMillis());
            }
        }
    }
}
