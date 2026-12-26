package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The chunks that the server has in memory, which are newer than its files. Only the thread of the map asks. */
public interface LiveChunks {

    /** For when there is no server: everything comes from the files. */
    LiveChunks NONE = new LiveChunks() {

        @Override
        public @NotNull Collection<ChunkPlace> changed() {
            return List.of();
        }

        @Override
        public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
            return null;
        }

        @Override
        public boolean holds(@NotNull ChunkPlace chunk) {
            return false;
        }
    };

    /** The chunks whose blocks may be others than when this was last asked. May name some that are not. */
    @NotNull Collection<ChunkPlace> changed();

    /**
     * The blocks of a chunk as they are now, in the same form as in the files. Null when only the file knows.
     *
     * @throws IOException when it changed in just this moment. Asking again a little later helps
     */
    @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) throws IOException;

    /** Whether {@link #blocks} knows this chunk, so that nobody needs to read it from the file. */
    boolean holds(@NotNull ChunkPlace chunk);
}
