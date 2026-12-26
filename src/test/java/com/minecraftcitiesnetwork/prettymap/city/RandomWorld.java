package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/** A small made-up city in memory, in which random things are built and torn down. */
public final class RandomWorld implements PatchBuilder.Chunks {

    /** Air stands first, and its number is 0. */
    public static final List<String> KINDS = List.of("minecraft:air", "minecraft:stone", "minecraft:glass",
            "minecraft:water", "minecraft:fern", "minecraft:oak_leaves", "minecraft:oak_slab", "minecraft:bricks",
            "minecraft:black_concrete");
    private static final int STONE = 1;
    private static final int GLASS = 2;
    private static final int WATER = 3;
    private static final int BRICKS = 7;
    private static final int SECTIONS = 24;
    private static final int GROUND = 40;

    private final Random random;
    /** Blocks from west to east, then north to south, then up, as numbers of {@link #KINDS}. */
    private final Map<ChunkPlace, byte[][]> chunks = new HashMap<>();
    private final Set<ChunkPlace> built = new HashSet<>();

    /** All chunks from one to another, both included. */
    public RandomWorld(@NotNull Random random, @NotNull ChunkPlace from, @NotNull ChunkPlace to) {
        this.random = random;
        for (int z = from.z(); z <= to.z(); z++) {
            for (int x = from.x(); x <= to.x(); x++) {
                this.chunks.put(new ChunkPlace(x, z), new byte[SECTIONS][]);
            }
        }
        fill(from.x() * 16, 0, from.z() * 16, to.x() * 16 + 15, GROUND, to.z() * 16 + 15, STONE);
        int size = (to.x() - from.x() + 1) * (to.z() - from.z() + 1);
        for (int i = 0; i < size; i++) {
            house(from.x() * 16 + random.nextInt((to.x() - from.x() + 1) * 16),
                    from.z() * 16 + random.nextInt((to.z() - from.z() + 1) * 16));
        }
        this.built.clear();
    }

    private void house(int x, int z) {
        int wide = 4 + this.random.nextInt(30);
        int deep = 4 + this.random.nextInt(30);
        int from = GROUND - this.random.nextInt(12);
        int to = GROUND + 3 + this.random.nextInt(24);
        fill(x, from, z, x + wide, to, z + deep, this.random.nextBoolean() ? BRICKS : STONE);
        fill(x + 1, from + 1, z + 1, x + wide - 1, to - 1, z + deep - 1, this.random.nextInt(8) == 0 ? WATER : 0);
        // A window, a door, or a hole in the roof
        switch (this.random.nextInt(4)) {
            case 0 -> fill(x, to - 3, z + 1, x, to - 2, z + deep - 1, GLASS);
            case 1 -> fill(x + 2, GROUND + 1, z, x + 2, GROUND + 2, z, 0);
            case 2 -> fill(x + 2, to, z + 2, x + 3, to, z + 3, this.random.nextBoolean() ? GLASS : 0);
            default -> fill(x, from, z + 2, x + wide, from + 2, z + 3, 0);
        }
    }

    /** Builds or tears down something near a block. */
    public void change(int x, int z) {
        int kind = this.random.nextInt(3) == 0 ? 0 : this.random.nextInt(KINDS.size());
        int y = this.random.nextInt(12) == 0 ? this.random.nextInt(SECTIONS * 16) : GROUND - 14 + this.random.nextInt(44);
        switch (this.random.nextInt(10)) {
            case 0 -> fill(x, y, z, x + this.random.nextInt(24), y + this.random.nextInt(8),
                    z + this.random.nextInt(24), kind);
            case 1 -> house(x, z);
            // A shaft or a mast, up to the top of the world
            case 2 -> fill(x, y, z, x, this.random.nextInt(3) == 0 ? SECTIONS * 16 - 1 : y + 20, z, kind);
            // Nothing is left, not even the ground
            case 3 -> fill(x, 0, z, x + this.random.nextInt(4), SECTIONS * 16 - 1, z + this.random.nextInt(4), 0);
            default -> fill(x, y, z, x, y, z, kind);
        }
    }

    /** Heights are counted from the bottom of the world. */
    public void fill(int fromX, int fromY, int fromZ, int toX, int toY, int toZ, int kind) {
        for (int z = fromZ; z <= toZ; z++) {
            for (int x = fromX; x <= toX; x++) {
                ChunkPlace place = new ChunkPlace(x >> 4, z >> 4);
                byte[][] sections = this.chunks.get(place);
                for (int y = fromY; sections != null && y <= Math.min(toY, SECTIONS * 16 - 1); y++) {
                    if (sections[y >> 4] == null) {
                        sections[y >> 4] = new byte[4096];
                    }
                    byte[] section = sections[y >> 4];
                    int at = (y & 15) << 8 | (z & 15) << 4 | x & 15;
                    if (section[at] != kind) {
                        section[at] = (byte) kind;
                        this.built.add(place);
                    }
                }
            }
        }
    }

    /** Everything as it is now, to go back to. */
    public @NotNull Map<ChunkPlace, byte[][]> copy() {
        Map<ChunkPlace, byte[][]> copy = new HashMap<>();
        this.chunks.forEach((place, sections) -> {
            byte[][] all = new byte[SECTIONS][];
            for (int i = 0; i < SECTIONS; i++) {
                all[i] = sections[i] == null ? null : sections[i].clone();
            }
            copy.put(place, all);
        });
        return copy;
    }

    /** Goes back to how everything was, as after a crash. */
    public void restore(@NotNull Map<ChunkPlace, byte[][]> copy) {
        this.chunks.clear();
        this.chunks.putAll(copy);
        this.built.clear();
    }

    /** The chunks that are different since this was last asked. */
    public @NotNull Set<ChunkPlace> built() {
        Set<ChunkPlace> built = Set.copyOf(this.built);
        this.built.clear();
        return built;
    }

    public @NotNull Set<ChunkPlace> all() {
        return this.chunks.keySet();
    }

    @Override
    public @NotNull List<ChunkSection> at(int chunkX, int chunkZ) {
        byte[][] sections = this.chunks.get(new ChunkPlace(chunkX, chunkZ));
        List<ChunkSection> out = new ArrayList<>();
        for (int y = 0; sections != null && y < SECTIONS; y++) {
            out.add(section(y - 4, sections[y]));
        }
        return out;
    }

    /** As Minecraft writes it: only the kinds that are there, in the order in which they are met. */
    private static @NotNull ChunkSection section(int y, byte[] blocks) {
        if (blocks == null) {
            return new ChunkSection(y, new String[] {KINDS.getFirst()}, null);
        }
        List<String> kinds = new ArrayList<>();
        int[] places = new int[KINDS.size()];
        long[] data = new long[256];
        for (int i = 0; i < blocks.length; i++) {
            int kind = blocks[i];
            if (places[kind] == 0) {
                kinds.add(KINDS.get(kind));
                places[kind] = kinds.size();
            }
            data[i / 16] |= (long) (places[kind] - 1) << i % 16 * 4;
        }
        if (kinds.size() == 1) {
            return new ChunkSection(y, kinds.toArray(String[]::new), null);
        }
        return new ChunkSection(y, kinds.toArray(String[]::new), data);
    }

    /** What the kinds look like. */
    public static final class KnownLooks implements Looks {

        private static final int[] COLOURS = {0, 0x808080, 0xddeeff, 0x3050c0, 0x40a030, 0x207018, 0xa08050, 0x903020,
                0x101010};
        private static final float[] FILLS = {0, 1, 1, 1, 0, 1, .6f, 1, 1};

        @Override
        public int numberOf(@NotNull String state) {
            return KINDS.indexOf(state);
        }

        @Override
        public boolean isSolid(int state) {
            return state == STONE || state >= BRICKS && state < ROOM;
        }

        @Override
        public boolean isGlass(int state) {
            return state == GLASS;
        }

        @Override
        public boolean isWater(int state) {
            return state == WATER;
        }

        @Override
        public int colour(int state) {
            return COLOURS[state];
        }

        @Override
        public float fill(int state) {
            return FILLS[state];
        }
    }
}
