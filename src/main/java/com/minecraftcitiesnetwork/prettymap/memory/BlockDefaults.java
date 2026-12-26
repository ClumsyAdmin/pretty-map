package com.minecraftcitiesnetwork.prettymap.memory;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.Registry;
import org.bukkit.block.BlockType;
import org.jetbrains.annotations.NotNull;

/**
 * The properties that each kind of block has when nothing else is said. All of them are worked out at once on the main
 * thread, as Bukkit does not promise that others may ask: Paper keeps such answers in a way that is not made for
 * several threads. After that any thread may use them.
 */
public final class BlockDefaults implements Function<String, Map<String, String>> {

    private final Map<String, Map<String, String>> known;

    private BlockDefaults(@NotNull Map<String, Map<String, String>> known) {
        this.known = known;
    }

    /** Main thread only. Takes about a tenth of a second, so once at the start is enough. */
    public static @NotNull BlockDefaults ofServer() {
        return of(Registry.BLOCK.stream().map(BlockType::createBlockData).map(data -> data.getAsString(false)));
    }

    /** @param blocks as {@code minecraft:lever[face=wall,powered=false]}, or the bare name */
    static @NotNull BlockDefaults of(@NotNull Stream<String> blocks) {
        return new BlockDefaults(blocks.collect(Collectors.toUnmodifiableMap(BlockDefaults::name, BlockDefaults::properties)));
    }

    private static @NotNull String name(@NotNull String block) {
        int from = block.indexOf('[');
        return from < 0 ? block : block.substring(0, from);
    }

    private static @NotNull Map<String, String> properties(@NotNull String block) {
        int from = block.indexOf('[');
        return from < 0 ? Map.of() : Map.copyOf(BlockNames.properties(block.substring(from + 1, block.length() - 1)));
    }

    /**
     * Empty when this version of Minecraft does not know the block: it is drawn from the pack, or not at all.
     *
     * @param block its name. Without a namespace it is one of Minecraft's own, as in Minecraft itself
     */
    @Override
    public @NotNull Map<String, String> apply(@NotNull String block) {
        return this.known.getOrDefault(block.indexOf(':') < 0 ? "minecraft:" + block : block, Map.of());
    }
}
