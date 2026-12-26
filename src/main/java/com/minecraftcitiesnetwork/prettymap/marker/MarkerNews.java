package com.minecraftcitiesnetwork.prettymap.marker;

import com.google.gson.stream.JsonWriter;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Knows which markers pages have, and tells them what is different. Runs once a second on a thread of its own. Each
 * world has a version that goes up with every change: pages load everything once and follow the changes from there.
 */
public final class MarkerNews implements Runnable {

    /** Above so many markers in one change it is quicker for pages to load everything anew, as that comes packed. */
    private static final int MOST_AT_ONCE = 1_000;

    /** A layer as pages know it, with its markers by world and id. */
    private static final class Known {

        private NotedLayer layer;
        private NotedLayer.Head head;
        private final Map<String, Map<String, Marker>> worlds = new HashMap<>();
    }

    /** What is different about a layer in one world. */
    private record Difference(@NotNull NotedLayer.Head head, @NotNull Map<String, Marker> put,
                              @NotNull Set<String> gone) {
    }

    /** What is different in one world. */
    private static final class Change {

        private final Set<String> goneLayers = new HashSet<>();
        private final List<Difference> layers = new ArrayList<>();
    }

    private static final class World {

        private long version;
        private LiveFeed feed;
        /** Everything as pages load it, or null when it has to be written anew. */
        private byte[] all;
    }

    private final MarkerBook book;
    private final Logger logger;
    private final Map<String, Known> layers = new LinkedHashMap<>();
    private final Map<String, World> worlds = new HashMap<>();
    /** Later than any version from before a restart, so that no page takes old markers for new ones. */
    private final long firstVersion = System.currentTimeMillis();

    public MarkerNews(@NotNull MarkerBook book, @NotNull Logger logger) {
        this.book = book;
        this.logger = logger;
    }

    private @NotNull World world(@NotNull String id) {
        return this.worlds.computeIfAbsent(id, key -> new World());
    }

    /** From now on the pages of this world hear about its markers. */
    public synchronized void open(@NotNull String worldId, @NotNull LiveFeed feed) {
        World world = world(worldId);
        world.feed = feed;
        feed.sendMarkers(newVersion(world.version), newVersion(world.version));
    }

    /** Everything there is in a world, as packed JSON. */
    public synchronized byte @NotNull [] all(@NotNull String worldId) throws IOException {
        World world = this.worlds.getOrDefault(worldId, new World());
        if (world.all == null) {
            Change everything = new Change();
            for (Known known : this.layers.values()) {
                Map<String, Marker> markers = known.worlds.getOrDefault(worldId, Map.of());
                if (!markers.isEmpty()) {
                    everything.layers.add(new Difference(known.head, markers, Set.of()));
                }
            }
            world.all = Pack.zip(json(0, world.version, everything).getBytes(StandardCharsets.UTF_8));
        }
        return world.all;
    }

    @Override
    public void run() {
        try {
            List<NotedLayer.Notes> notes = this.book.takeNotes();
            if (notes != null) {
                tell(notes);
            }
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.SEVERE, "Could not tell pages about a change of the markers.", ex);
        }
    }

    private synchronized void tell(@NotNull List<NotedLayer.Notes> notes) throws IOException {
        Map<String, Change> changes = new TreeMap<>();
        Set<NotedLayer> there = new HashSet<>();
        notes.forEach(note -> there.add(note.layer()));
        this.layers.values().removeIf(known -> {
            boolean isGone = !there.contains(known.layer);
            if (isGone) {
                known.worlds.keySet().forEach(world -> change(changes, world).goneLayers.add(known.head.id()));
            }
            return isGone;
        });
        for (NotedLayer.Notes note : notes) {
            compare(note, changes);
        }
        for (Map.Entry<String, Change> entry : changes.entrySet()) {
            World world = world(entry.getKey());
            long before = world.version;
            world.version = Math.max(this.firstVersion, before + 1);
            world.all = null;
            if (world.feed != null) {
                int size = entry.getValue().layers.stream().mapToInt(layer -> layer.put.size()).sum();
                world.feed.sendMarkers(newVersion(world.version), size > MOST_AT_ONCE ? newVersion(world.version)
                        : json(before, world.version, entry.getValue()));
            }
        }
    }

    private static @NotNull Change change(@NotNull Map<String, Change> changes, @NotNull String world) {
        return changes.computeIfAbsent(world, id -> new Change());
    }

    /** Takes over what was noted about a layer, and finds out what of it is really different. */
    private void compare(@NotNull NotedLayer.Notes notes, @NotNull Map<String, Change> changes) {
        Known known = this.layers.computeIfAbsent(notes.head().id(), id -> new Known());
        known.layer = notes.layer();
        boolean isOtherHead = !notes.head().equals(known.head);
        known.head = notes.head();
        Map<String, Difference> differences = new HashMap<>();
        for (String world : notes.emptied() == null ? known.worlds.keySet() : notes.emptied()) {
            Map<String, Marker> markers = known.worlds.getOrDefault(world, Map.of());
            for (String id : List.copyOf(markers.keySet())) {
                if (!notes.touched().containsKey(new NotedLayer.Place(world, id))) {
                    markers.remove(id);
                    difference(differences, world, known).gone.add(id);
                }
            }
        }
        notes.touched().forEach((place, marker) -> {
            Map<String, Marker> markers = known.worlds.computeIfAbsent(place.world(), id -> new LinkedHashMap<>());
            Marker before = marker == null ? markers.remove(place.id()) : markers.put(place.id(), marker);
            if (marker != null && !Objects.equals(before, marker)) {
                difference(differences, place.world(), known).put.put(place.id(), marker);
            } else if (marker == null && before != null) {
                difference(differences, place.world(), known).gone.add(place.id());
            }
        });
        known.worlds.values().removeIf(Map::isEmpty);
        if (isOtherHead) {
            known.worlds.keySet().forEach(world -> difference(differences, world, known));
        }
        differences.forEach((world, difference) -> change(changes, world).layers.add(difference));
    }

    private static @NotNull Difference difference(@NotNull Map<String, Difference> differences, @NotNull String world,
                                                  @NotNull Known known) {
        return differences.computeIfAbsent(world, id -> new Difference(known.head, new LinkedHashMap<>(),
                new HashSet<>()));
    }

    /** Only says that there is something new. The page loads everything unless it has this version. */
    private static @NotNull String newVersion(long version) {
        return "{\"to\":" + version + "}";
    }

    private static @NotNull String json(long from, long to, @NotNull Change change) throws IOException {
        StringWriter text = new StringWriter();
        try (JsonWriter json = new JsonWriter(text)) {
            json.beginObject().name("from").value(from).name("to").value(to);
            json.name("goneLayers").beginArray();
            for (String layer : change.goneLayers) {
                json.value(layer);
            }
            json.endArray().name("layers").beginArray();
            for (Difference layer : change.layers) {
                json.beginObject().name("id").value(layer.head.id()).name("name").value(layer.head.name());
                json.name("order").value(layer.head.order()).name("shown").value(layer.head.isShown());
                json.name("gone").beginArray();
                for (String id : layer.gone) {
                    json.value(id);
                }
                json.endArray().name("put").beginArray();
                for (Map.Entry<String, Marker> marker : layer.put.entrySet()) {
                    MarkerJson.write(json, marker.getKey(), marker.getValue());
                }
                json.endArray().endObject();
            }
            json.endArray().endObject();
        }
        return text.toString();
    }
}
