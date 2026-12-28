package com.minecraftcitiesnetwork.prettymap.shape;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.IntBinaryOperator;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** How much of what lies below them blocks hide in the coarse map. */
class FromAfarTest {

    private static final int RED = 0xffff0000;
    private static final String CROSS = """
            {"from": [0, 0, 8], "to": [16, 16, 8], "faces": {"south": {"texture": "#a"}}},
            {"from": [8, 0, 0], "to": [8, 16, 16], "faces": {"east": {"texture": "#a"}}}""";

    @TempDir
    Path folder;
    private ShownBlocks blocks;

    @BeforeEach
    void pack() {
        this.blocks = new ShownBlocks(this.folder);
    }

    private float cover(@NotNull String block, @NotNull String elements, @NotNull IntBinaryOperator picture) throws IOException {
        this.blocks.block(block, elements);
        this.blocks.picture(block, 16, 16, picture);
        BlockShapes shapes = this.blocks.shapes();
        return shapes.cover(shapes.numberOf("minecraft:" + block));
    }

    @Test
    void mushroomsHideLittleAndGrassMore() throws IOException {
        float mushroom = cover("brown_mushroom", CROSS, (x, y) -> x > 5 && x < 10 && y > 9 ? RED : 0);
        float grass = cover("short_grass", CROSS, (x, y) -> y > 2 && (x + y) % 2 == 0 ? RED : 0);
        Assertions.assertTrue(mushroom > 0 && mushroom < .2, "a mushroom hides " + mushroom);
        Assertions.assertTrue(grass > .4 && grass <= .65, "grass hides " + grass);
    }

    @Test
    void whatHangsOnAWallHidesNothing() throws IOException {
        Assertions.assertEquals(0, cover("vine", """
                {"from": [0, 0, 1], "to": [16, 16, 1], "faces": {"south": {"texture": "#a"}}}""", (x, y) -> RED), .01);
    }

    @Test
    void iceShowsWhatLiesBelowAndStoneDoesNot() throws IOException {
        String whole = "{\"from\": [0, 0, 0], \"to\": [16, 16, 16], \"faces\": {\"up\": {\"texture\": \"#a\"}}}";
        this.blocks.block("ice", whole);
        this.blocks.picture("ice", 16, 16, (x, y) -> 0x99a0c0ff);
        this.blocks.block("stone", whole);
        this.blocks.picture("stone", 16, 16, (x, y) -> 0xff808080);
        BlockShapes shapes = this.blocks.shapes();
        Assertions.assertEquals(.6, shapes.dense(shapes.numberOf("minecraft:ice")), .01);
        Assertions.assertEquals(1, shapes.dense(shapes.numberOf("minecraft:stone")));
    }
}
