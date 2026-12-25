package com.minecraftcitiesnetwork.livemap.build;

import com.minecraftcitiesnetwork.livemap.city.PatchBuilder;
import com.minecraftcitiesnetwork.livemap.shape.BlockShapes;
import com.minecraftcitiesnetwork.livemap.store.PieceStore;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps the maps of all worlds up to date, on one thread of its own. So however many worlds there are, drawing never
 * takes more than one share of one processor core.
 */
public final class MapWorker implements Runnable {

    private static final long LOOK_EVERY = 5_000;
    private static final long REST = 1_000;
    private static final long WAIT_WHILE_BUSY = 2_000;

    /** What open pages have to hear: which files of a world are different now. */
    public record Change(@NotNull String world, @NotNull List<PieceStore.State> files) {
    }

    private final BlockShapes shapes;
    private final ShapeFiles shapeFiles;
    private final BooleanSupplier isServerBusy;
    private final IntSupplier share;
    private final Consumer<Change> listener;
    private final Logger logger;

    /** @param folder where its map lies */
    private record Added(@NotNull MapWorld world, @NotNull Path folder) {
    }

    private final Queue<Added> added = new ConcurrentLinkedQueue<>();
    private final List<WorldDrawing> worlds = new ArrayList<>();
    private boolean isRedrawnAll;
    private volatile boolean isRedrawWanted;
    private volatile int left;
    private volatile int done;
    private long lastLook;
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
    }

    /** Takes one more world on, whose map lies in the folder. Any thread may call this. */
    public void add(@NotNull MapWorld world, @NotNull Path folder) {
        this.added.add(new Added(world, folder));
    }

    /** Draws everything anew, while the old map stays on show. */
    public void redrawAll() {
        this.isRedrawWanted = true;
    }

    /** Patches of all worlds that still have to be drawn. */
    public int left() {
        return this.left;
    }

    /** Patches drawn since the start. */
    public int done() {
        return this.done;
    }

    @Override
    public void run() {
        try {
            this.isRedrawnAll = this.shapeFiles.start(this.shapes);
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
            this.worlds.forEach(this::save);
            if (wasInterrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void turn() throws InterruptedException {
        openAdded();
        if (this.isRedrawWanted) {
            this.isRedrawWanted = false;
            this.worlds.forEach(WorldDrawing::redraw);
        }
        if (System.currentTimeMillis() - this.lastLook > LOOK_EVERY) {
            this.worlds.forEach(WorldDrawing::look);
            this.lastLook = System.currentTimeMillis();
        }
        // Every world grows from its middle outwards, so that none has to wait for another to be finished
        WorldDrawing.Task next = this.worlds.stream().map(WorldDrawing::next).filter(Objects::nonNull)
                .min(Comparator.comparingDouble(WorldDrawing.Task::rank)).orElse(null);
        this.left = this.worlds.stream().mapToInt(WorldDrawing::left).sum();
        if (next == null) {
            // Its large working memory is not needed while there is nothing to draw
            this.builder = null;
            this.worlds.forEach(this::save);
            Thread.sleep(REST);
            return;
        }
        while (this.isServerBusy.getAsBoolean()) {
            Thread.sleep(WAIT_WHILE_BUSY);
        }
        long start = System.nanoTime();
        if (this.builder == null) {
            this.builder = new PatchBuilder(this.shapes);
        }
        if (next.world().draw(next.place(), this.builder, () -> this.shapeFiles.saveIfGrown(this.shapes))) {
            this.done++;
        }
        long took = (System.nanoTime() - start) / 1_000_000;
        this.worlds.stream().filter(WorldDrawing::isSaveDue).forEach(this::save);
        int percent = Math.min(100, Math.max(1, this.share.getAsInt()));
        Thread.sleep(took * (100 - percent) / percent);
    }

    private void openAdded() {
        for (Added next = this.added.poll(); next != null; next = this.added.poll()) {
            try {
                WorldDrawing drawing = new WorldDrawing(next.world, next.folder, this.logger);
                if (this.isRedrawnAll) {
                    drawing.redraw();
                }
                this.worlds.add(drawing);
                this.lastLook = 0;
            } catch (IOException | RuntimeException ex) {
                this.logger.log(Level.SEVERE, "The map of " + next.world.id() + " cannot be read and stays as it is.", ex);
            }
        }
    }

    private void save(@NotNull WorldDrawing world) {
        Change change = world.save();
        if (change != null) {
            this.listener.accept(change);
        }
    }
}
