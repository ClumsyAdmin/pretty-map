package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gets the blocks of chunks for one drawing, from the server's memory or else from its files, and writes into the
 * ledger what it got. Chunks that are not as the ledger said are remembered, as other patches were drawn without that.
 */
final class ChunkReader {

    private static final int SECOND = 1000;

    private final RegionFolder regions;
    private final ReadAhead ahead;
    private final LiveChunks live;
    private final ChunkLedger ledger;
    /** When the chunks of each region were saved, as of the start of this drawing. */
    private final Map<ChunkPlace, int[]> savedAt = new HashMap<>();
    private final Set<ChunkPlace> changed = new HashSet<>();
    private IOException failure;

    /** @param ahead has some chunks already. Null: there is nothing like that */
    ChunkReader(@NotNull RegionFolder regions, @Nullable ReadAhead ahead, @NotNull LiveChunks live,
                @NotNull ChunkLedger ledger) {
        this.regions = regions;
        this.ahead = ahead;
        this.live = live;
        this.ledger = ledger;
    }

    /** Empty when there is no such chunk, or when it cannot be read. */
    @NotNull List<ChunkSection> read(int x, int z) {
        try {
            ChunkPlace chunk = new ChunkPlace(x, z);
            List<ChunkSection> sections = this.live.blocks(chunk);
            int savedAt = -(int) (System.currentTimeMillis() / SECOND);
            if (sections == null) {
                ReadAhead.Saved saved = this.ahead == null ? null : this.ahead.take(chunk);
                savedAt = saved == null ? savedAt(x, z) : saved.savedAt();
                sections = saved != null ? saved.sections() : savedAt == 0 ? null : this.regions.chunk(x, z);
            }
            if (this.ledger.look(x, z, savedAt, fingerprint(sections))) {
                this.changed.add(chunk);
            }
            return sections == null ? List.of() : sections;
        } catch (IOException ex) {
            this.failure = ex;
            return List.of();
        }
    }

    private int savedAt(int x, int z) throws IOException {
        ChunkPlace region = new ChunkPlace(x >> 5, z >> 5);
        if (!this.savedAt.containsKey(region)) {
            this.savedAt.put(region, this.regions.savedAt(region.x(), region.z()));
        }
        int[] times = this.savedAt.get(region);
        return times == null ? 0 : times[(x & 31) + (z & 31) * 32];
    }

    static int fingerprint(@Nullable List<ChunkSection> sections) {
        int sum = 1;
        if (sections != null) {
            for (ChunkSection section : sections) {
                sum = sum * 31 + section.fingerprint();
            }
        }
        return sum;
    }

    /** The chunks that are others than the ledger said. */
    @NotNull Set<ChunkPlace> changed() {
        return this.changed;
    }

    /** Null when everything could be read. */
    @Nullable IOException failure() {
        return this.failure;
    }
}
