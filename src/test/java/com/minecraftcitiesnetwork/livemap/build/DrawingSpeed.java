package com.minecraftcitiesnetwork.livemap.build;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.livemap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.livemap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.livemap.city.Patch;
import com.minecraftcitiesnetwork.livemap.city.PatchBuilder;
import com.minecraftcitiesnetwork.livemap.city.WorldKind;
import com.minecraftcitiesnetwork.livemap.shape.Assets;
import com.minecraftcitiesnetwork.livemap.shape.BlockShapes;
import com.minecraftcitiesnetwork.livemap.store.PieceStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** How long each step of drawing takes on a real city. Needs LIVEMAP_KNOWN and LIVEMAP_WORLD. */
@EnabledIfEnvironmentVariable(named = "LIVEMAP_SPEED", matches = ".+")
class DrawingSpeed {

    private static final Path KNOWN = Path.of(String.valueOf(System.getenv("LIVEMAP_KNOWN")));
    private static final int[] PATCHES = {11, 16, 12, 16, 10, 15, 13, 14, 7, 7, 8, 7, 5, 12, 16, 9, 4, 18, 18, 18, 12, 4,
            14, 20};

    @TempDir
    private Path folder;

    @Test
    void measure() throws IOException {
        JsonObject report = JsonParser.parseString(Files.readString(
                KNOWN.resolve("reports/generated/reports/blocks.json"))).getAsJsonObject();
        RegionFolder regions = new RegionFolder(Path.of(System.getenv("LIVEMAP_WORLD")));
        try (Assets assets = new Assets(List.of(KNOWN.resolve("assets/nexo"), KNOWN.resolve("assets/vanilla")),
                Logger.getLogger("test"))) {
            BlockShapes shapes = new BlockShapes(assets, name -> defaults(report, name), List.of());
            PatchBuilder builder = new PatchBuilder(shapes);
            StringBuilder out = new StringBuilder();
            for (int round = 0; round < 3; round++) {
                PieceStore store = new PieceStore(this.folder.resolve("round" + round));
                long[] spent = new long[3];
                for (int i = 0; i < PATCHES.length; i += 2) {
                    long start = System.nanoTime();
                    Map<Long, List<ChunkSection>> chunks = new HashMap<>();
                    for (int z = PATCHES[i + 1] * 16 - 2; z < PATCHES[i + 1] * 16 + 18; z++) {
                        for (int x = PATCHES[i] * 16 - 2; x < PATCHES[i] * 16 + 18; x++) {
                            List<ChunkSection> chunk = regions.chunk(x, z);
                            chunks.put((long) x << 32 | z, chunk == null ? List.of() : chunk);
                        }
                    }
                    long read = System.nanoTime();
                    Patch patch = builder.build(PATCHES[i], PATCHES[i + 1], WorldKind.LAND, (x, z) -> chunks.get((long) x << 32 | z));
                    long built = System.nanoTime();
                    store.put(PATCHES[i], PATCHES[i + 1], patch);
                    spent[0] += read - start;
                    spent[1] += built - read;
                    spent[2] += System.nanoTime() - built;
                }
                out.append(String.format("round %d, ms per patch: read %d, build %d, pack and write %d%n", round,
                        spent[0] / 12_000_000, spent[1] / 12_000_000, spent[2] / 12_000_000));
            }
            Files.writeString(Path.of("build/speed.txt"), out);
        }
    }

    private static @NotNull Map<String, String> defaults(@NotNull JsonObject report, @NotNull String name) {
        Map<String, String> out = new HashMap<>();
        if (report.has(name)) {
            for (JsonElement state : report.getAsJsonObject(name).getAsJsonArray("states")) {
                JsonObject one = state.getAsJsonObject();
                if (one.has("default") && one.has("properties")) {
                    one.getAsJsonObject("properties").asMap().forEach((k, v) -> out.put(k, v.getAsString()));
                }
            }
        }
        return out;
    }
}
