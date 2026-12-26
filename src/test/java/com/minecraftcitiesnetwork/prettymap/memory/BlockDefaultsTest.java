package com.minecraftcitiesnetwork.prettymap.memory;

import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class BlockDefaultsTest {

    private final BlockDefaults defaults = BlockDefaults.of(Stream.of("minecraft:stone",
            "minecraft:lever[face=wall,facing=north,powered=false]"));

    @Test
    void theyAreFoundByTheBareName() {
        Assertions.assertEquals(Map.of("face", "wall", "facing", "north", "powered", "false"),
                this.defaults.apply("minecraft:lever"));
        Assertions.assertEquals(Map.of(), this.defaults.apply("minecraft:stone"));
    }

    @Test
    void aNameWithoutNamespaceIsOneOfMinecraft() {
        Assertions.assertEquals(this.defaults.apply("minecraft:lever"), this.defaults.apply("lever"));
        Assertions.assertEquals(Map.of(), this.defaults.apply("other:lever"));
    }

    @Test
    void aBlockThatNobodyKnowsHasNone() {
        Assertions.assertEquals(Map.of(), this.defaults.apply("minecraft:gone"));
    }

    @Test
    void namesAreShortWhenABlockIsAsUsual() {
        BlockNames names = new BlockNames(this.defaults);
        Assertions.assertEquals("minecraft:lever", names.saved("minecraft:lever", "powered=false,facing=north,face=wall"));
        Assertions.assertEquals("minecraft:lever[face=wall,facing=north,powered=true]",
                names.saved("minecraft:lever", "powered=true,facing=north,face=wall"));
    }
}
