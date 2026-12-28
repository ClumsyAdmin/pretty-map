package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What stands in water has to say so, or the water beside it ends there with a wall. */
class InWaterTest {

    private static final int FACES_OF_WATER = 6;

    @TempDir
    Path folder;

    @Test
    void kelpAndSoakedBlocksBringTheirWater() throws IOException {
        Path pack = this.folder.resolve("assets/minecraft");
        Files.createDirectories(pack.resolve("blockstates"));
        Files.createDirectories(pack.resolve("models"));
        for (String block : new String[] {"kelp", "fence", "stone"}) {
            Files.writeString(pack.resolve("blockstates/" + block + ".json"),
                    "{\"variants\":{\"\":{\"model\":\"cube\"}}}");
        }
        Files.writeString(pack.resolve("models/cube.json"), "{\"textures\":{\"a\":\"none\"},\"elements\":[{\"from\":"
                + "[4,0,4],\"to\":[12,16,12],\"faces\":{\"up\":{\"texture\":\"#a\"}}}]}");
        try (Assets assets = new Assets(List.of(this.folder), Logger.getLogger("test"))) {
            BlockShapes shapes = new BlockShapes(assets, name -> Map.of(), List.of());
            int kelp = shapes.numberOf("minecraft:kelp");
            int soaked = shapes.numberOf("minecraft:fence[waterlogged=true]");
            int dry = shapes.numberOf("minecraft:fence[waterlogged=false]");
            JsonObject json = JsonParser.parseString(shapes.json()).getAsJsonObject();
            JsonArray fluid = json.getAsJsonArray("fluid");
            JsonArray faces = json.getAsJsonArray("faces");
            Assertions.assertEquals(1, fluid.get(kelp).getAsInt());
            Assertions.assertEquals(1, fluid.get(soaked).getAsInt());
            Assertions.assertEquals(0, fluid.get(dry).getAsInt());
            Assertions.assertEquals(faces.get(dry).getAsInt() + FACES_OF_WATER, faces.get(soaked).getAsInt());
            Assertions.assertEquals(shapes.colour(dry), shapes.colour(soaked), "from afar it looks as before");
            Assertions.assertEquals(shapes.fill(dry), shapes.fill(soaked));
        }
    }
}
