package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.anvil.FreshSaves;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.build.LiveChunks;
import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/** Finds out what is being built in a world, long before the server saves it. */
public final class WorldWatch {

    /** For trying out what happens on a server whose insides are others: {@code -Dprettymap.api-only=true}. */
    private static final String API_ONLY = "prettymap.api-only";

    private WorldWatch() {
    }

    /** Main thread only. */
    public static @NotNull LiveChunks start(@NotNull Plugin plugin, @NotNull World world, @NotNull MapWorld shown) {
        MapArea area = shown.area();
        Map<String, Map<String, String>> known = new HashMap<>();
        BlockNames names = new BlockNames(block -> known.computeIfAbsent(block, WorldWatch::defaults));
        if (!Boolean.getBoolean(API_ONLY)) {
            try {
                MemoryWatch watch = new MemoryWatch(world, area, ServerSections.find(chunkClass()), names,
                        new FreshSaves(new RegionFolder(shown.regions())));
                watch.start();
                plugin.getServer().getPluginManager().registerEvents(watch, plugin);
                return watch;
            } catch (ReflectiveOperationException | RuntimeException ex) {
                plugin.getLogger().log(Level.INFO, "This server keeps its chunks in a way that the map does not know."
                        + " Changes by commands and some plugins show later.", ex);
            }
        }
        EventWatch watch = new EventWatch(world, area, names);
        plugin.getServer().getPluginManager().registerEvents(watch, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, watch, 1, 1);
        return watch;
    }

    private static @NotNull Class<?> chunkClass() throws ClassNotFoundException {
        String server = Bukkit.getServer().getClass().getPackageName();
        return Class.forName(server + ".CraftChunk", true, Bukkit.getServer().getClass().getClassLoader())
                .asSubclass(Chunk.class);
    }

    private static @NotNull Map<String, String> defaults(@NotNull String block) {
        BlockData data = Bukkit.createBlockData(block);
        String all = data.getAsString(false);
        int from = all.indexOf('[');
        return from < 0 ? Map.of() : BlockNames.properties(all.substring(from + 1, all.length() - 1));
    }
}
