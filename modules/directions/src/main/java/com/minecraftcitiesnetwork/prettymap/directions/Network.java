package com.minecraftcitiesnetwork.prettymap.directions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The lines in the files of Directions, which has no other way to ask for them. They are only read, so Bukkit's own
 * reader is enough and no library has to come along.
 */
record Network(@NotNull List<Line> lines) {

    private static final int GREY = 0x495057;

    /**
     * @param kind such as {@code bus} or {@code train}
     */
    record Line(@NotNull String id, @NotNull String kind, @NotNull String name, int colour, @NotNull List<Stop> stops) {
    }

    /** @param regionId the WorldGuard region it is in */
    record Stop(@NotNull String regionId, @NotNull String name) {
    }

    static @NotNull Network read(@NotNull Path folder) throws IOException, InvalidConfigurationException {
        ConfigurationSection all = load(folder.resolve("config.yml")).getConfigurationSection("lines");
        YamlConfiguration names = Files.exists(folder.resolve("names.yml")) ? load(folder.resolve("names.yml"))
                : new YamlConfiguration();
        List<Line> lines = new ArrayList<>();
        for (String id : all == null ? List.<String>of() : all.getKeys(false)) {
            Component name = name(names, "line-display-names", id);
            List<Stop> stops = all.getStringList(id + ".stops").stream()
                    .map(stop -> new Stop(stop, plain(name(names, "stop-display-names", stop)))).toList();
            lines.add(new Line(id, all.getString(id + ".type", "").toLowerCase(Locale.ROOT), plain(name), colour(name), stops));
        }
        return new Network(lines);
    }

    private static @NotNull YamlConfiguration load(@NotNull Path file) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(Files.readString(file));
        return yaml;
    }

    private static @NotNull Component name(@NotNull YamlConfiguration names, @NotNull String section, @NotNull String id) {
        return MiniMessage.miniMessage().deserialize(names.getString(section + "." + id, id));
    }

    private static @NotNull String plain(@NotNull Component name) {
        return PlainTextComponentSerializer.plainText().serialize(name).strip();
    }

    private static int colour(@NotNull Component name) {
        TextColor found = firstColour(name);
        return found == null ? GREY : found.value();
    }

    private static @Nullable TextColor firstColour(@NotNull Component text) {
        if (text.color() != null) {
            return text.color();
        }
        for (Component part : text.children()) {
            TextColor found = firstColour(part);
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}
