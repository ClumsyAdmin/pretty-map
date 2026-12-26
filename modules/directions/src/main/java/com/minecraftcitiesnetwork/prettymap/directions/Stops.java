package com.minecraftcitiesnetwork.prettymap.directions;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.directions.DirectionsMap.Place;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Puts stops on the map, in one layer for each kind of transport. Lines are left out: Directions knows only their stops, and
 * straight from one to the next they would cross the whole city.
 */
final class Stops {

    private static final String TRAIN = "train";
    private static final double FARTHEST_STATION = 8000;
    private static final double FARTHEST_STOP = 2000;

    /** Makes a layer from its id and its name. */
    private final BiFunction<String, String, MarkerLayer> layers;
    private final Function<String, String> icons;
    private final Map<String, String> iconOf = new HashMap<>();
    private final Map<String, MarkerLayer> shown = new HashMap<>();

    Stops(@NotNull BiFunction<String, String, MarkerLayer> layers, @NotNull Function<String, String> icons) {
        this.layers = layers;
        this.icons = icons;
    }

    void show(@NotNull Network network, @NotNull Function<String, @Nullable Place> places, @NotNull List<World> worlds) {
        Map<String, Map<World, Map<String, Marker>>> all = new HashMap<>();
        network.lines().stream().collect(Collectors.groupingBy(Network.Line::kind))
                .forEach((kind, lines) -> all.put(kind, stops(kind, lines, places)));
        // What is no longer in the files goes
        this.shown.keySet().stream().filter(id -> !all.containsKey(id)).toList().forEach(id -> this.shown.remove(id).delete());
        all.forEach((id, markers) -> {
            MarkerLayer layer = this.shown.computeIfAbsent(id, this::makeLayer);
            worlds.forEach(world -> layer.replaceAll(world, markers.getOrDefault(world, Map.of())));
        });
    }

    void close() {
        this.shown.values().forEach(MarkerLayer::delete);
        this.shown.clear();
    }

    private @NotNull MarkerLayer makeLayer(@NotNull String kind) {
        return this.layers.apply(kind.replaceAll("[^a-z0-9._-]", "-"), switch (kind) {
            case TRAIN -> "Stations";
            case "bus" -> "Bus stops";
            case "" -> "Stops";
            default -> kind.substring(0, 1).toUpperCase() + kind.substring(1) + " stops";
        });
    }

    private @NotNull Map<World, Map<String, Marker>> stops(@NotNull String kind, @NotNull List<Network.Line> lines,
                                                           @NotNull Function<String, @Nullable Place> places) {
        Map<Network.Stop, List<String>> served = new LinkedHashMap<>();
        lines.forEach(line -> line.stops()
                .forEach(stop -> served.computeIfAbsent(stop, key -> new ArrayList<>()).add(line.name())));
        String icon = this.iconOf.computeIfAbsent(kind, this.icons);
        boolean isTrain = kind.equals(TRAIN);
        Map<World, Map<String, Marker>> all = new HashMap<>();
        served.forEach((stop, names) -> {
            Place at = places.apply(stop.regionId());
            if (at == null) {
                return;
            }
            Marker marker = Marker.point(at.x(), at.y(), at.z()).label(stop.name()).icon(icon)
                    .detail(names.stream().distinct().map(Marker::plain).collect(Collectors.joining("\n")))
                    .importance(isTrain ? 2 : 1).distance(0, isTrain ? FARTHEST_STATION : FARTHEST_STOP).build();
            all.computeIfAbsent(at.world(), key -> new HashMap<>()).put(stop.regionId(), marker);
        });
        return all;
    }
}
