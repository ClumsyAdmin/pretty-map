package com.minecraftcitiesnetwork.prettymap.shape;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/** Which resource packs the map goes by. Others may come while it runs. */
public final class Packs {

    private final List<Path> own;
    private final Function<String, Map<String, String>> defaults;
    private final Map<String, Climate> biomes;
    private final Logger logger;
    // Guarded by this
    private List<Path> added = List.of();
    private boolean isOther = true;

    /**
     * @param own      those that are always there, the winning one first
     * @param defaults the properties a block has when nothing else is said, by its name
     * @param biomes   those that the server has, by their names
     */
    public Packs(@NotNull List<Path> own, @NotNull Function<String, Map<String, String>> defaults,
                 @NotNull Map<String, Climate> biomes, @NotNull Logger logger) {
        this.own = List.copyOf(own);
        this.defaults = defaults;
        this.biomes = biomes;
        this.logger = logger;
    }

    /** Lays these before the others. They are read again also when they have the same names as before. */
    public synchronized void add(@NotNull List<Path> packs) {
        this.added = List.copyOf(packs);
        this.isOther = true;
    }

    /** Whether nobody has opened them yet as they are now. */
    public synchronized boolean isOther() {
        return this.isOther;
    }

    public @NotNull Assets open() throws IOException {
        List<Path> all;
        synchronized (this) {
            this.isOther = false;
            all = new ArrayList<>(this.added);
        }
        all.addAll(this.own);
        try {
            return new Assets(all, this.logger);
        } catch (IOException | RuntimeException ex) {
            if (all.size() == this.own.size()) {
                throw ex;
            }
            this.logger.log(Level.WARNING, "Drawing without the resource packs of modules, as one cannot be read.", ex);
            return new Assets(this.own, this.logger);
        }
    }

    /** @param known the kinds of block met before, in the order of their numbers */
    public @NotNull BlockShapes shapes(@NotNull Assets assets, @NotNull List<String> known) {
        return new BlockShapes(assets, this.defaults, this.biomes, known);
    }
}
