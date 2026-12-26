package com.minecraftcitiesnetwork.prettymap.marker;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.web.FeedPage;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.stream.IntStream;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MarkerNewsTest {

    private static final Key CITY = Key.key("overworld");
    private static final Key NETHER = Key.key("the_nether");

    private final MarkerBook book = new MarkerBook();
    private final MarkerNews news = new MarkerNews(this.book, Logger.getLogger("test"));
    private final LiveFeed feed = new LiveFeed();
    private final FeedPage page = new FeedPage(this.feed);
    private MarkerLayer shops;

    private static @NotNull Marker marker(double x) {
        return Marker.point(x, 64, 0).label("Shop").build();
    }

    @BeforeEach
    void open() {
        this.news.open("overworld", this.feed);
        this.shops = this.book.layer("test:shops", "Shops");
        this.shops.put(CITY, "a", marker(1));
        this.news.run();
        this.page.heard();
    }

    /** The changes since the last time. */
    private @NotNull List<JsonObject> changes() {
        this.news.run();
        return this.page.heard().stream().map(text -> JsonParser.parseString(text.substring("markers ".length()))
                .getAsJsonObject()).toList();
    }

    private static @NotNull List<String> ids(@NotNull JsonObject layer, @NotNull String list) {
        JsonArray all = layer.getAsJsonArray(list);
        return all.asList().stream().map(one -> one.isJsonObject() ? one.getAsJsonObject().get("id").getAsString()
                : one.getAsString()).sorted().toList();
    }

    private static @NotNull JsonObject onlyLayer(@NotNull JsonObject change) {
        Assertions.assertEquals(1, change.getAsJsonArray("layers").size());
        return change.getAsJsonArray("layers").get(0).getAsJsonObject();
    }

    @Test
    void onlyWhatIsDifferentIsSent() {
        this.shops.put(CITY, "a", marker(1));
        Assertions.assertEquals(List.of(), changes(), "the same marker again");
        this.shops.put(CITY, "b", marker(2));
        this.shops.put(CITY, "b", marker(3));
        List<JsonObject> changes = changes();
        Assertions.assertEquals(1, changes.size());
        Assertions.assertEquals(List.of("b"), ids(onlyLayer(changes.getFirst()), "put"));
        Assertions.assertTrue(changes.getFirst().toString().contains("[3,64,0]"));
        this.shops.replaceAll(CITY, Map.of("b", marker(3), "c", marker(4)));
        JsonObject layer = onlyLayer(changes().getFirst());
        Assertions.assertEquals(List.of("c"), ids(layer, "put"));
        Assertions.assertEquals(List.of("a"), ids(layer, "gone"));
    }

    @Test
    void everyChangeFollowsTheOneBefore() {
        this.shops.remove(CITY, "a");
        JsonObject first = changes().getFirst();
        this.shops.setOrder(3);
        Assertions.assertEquals(List.of(), changes(), "nobody sees an empty layer");
        this.shops.put(CITY, "a", marker(1));
        JsonObject second = changes().getFirst();
        Assertions.assertEquals(first.get("to"), second.get("from"));
        Assertions.assertEquals(3, onlyLayer(second).get("order").getAsInt());
    }

    @Test
    void otherWorldsHearNothing() {
        this.shops.put(NETHER, "a", marker(1));
        Assertions.assertEquals(List.of(), changes());
    }

    @Test
    void aDeletedLayerTakesItsMarkersWithIt() {
        this.book.deleteLayers(id -> id.startsWith("test:"));
        JsonObject change = changes().getFirst();
        Assertions.assertEquals(List.of("test:shops"), ids(change, "goneLayers"));
        this.shops.put(CITY, "late", marker(1));
        Assertions.assertEquals(List.of(), changes());
        // The same id again is a new layer, even within the same second
        this.book.layer("test:shops", "Shops").put(CITY, "b", marker(1));
        changes();
        this.book.deleteLayers(id -> true);
        this.book.layer("test:shops", "Shops").put(CITY, "c", marker(1));
        change = changes().getFirst();
        Assertions.assertEquals(List.of("test:shops"), ids(change, "goneLayers"));
        Assertions.assertEquals(List.of("c"), ids(onlyLayer(change), "put"));
    }

    @Test
    void newPagesLoadEverything() throws IOException {
        this.shops.put(CITY, "b", marker(2));
        this.news.run();
        String greeting = new FeedPage(this.feed).heard().getLast();
        JsonObject all = JsonParser.parseString(new String(Pack.unzip(this.news.all("overworld")),
                StandardCharsets.UTF_8)).getAsJsonObject();
        Assertions.assertEquals("markers {\"to\":" + all.get("to") + "}", greeting);
        Assertions.assertEquals(List.of("a", "b"), ids(onlyLayer(all), "put"));
        Assertions.assertTrue(new String(Pack.unzip(this.news.all("other")), StandardCharsets.UTF_8)
                .contains("\"layers\":[]"));
    }

    @Test
    void aCrowdOfChangesIsLoadedAndNotSent() {
        IntStream.range(0, 2_000).forEach(i -> this.shops.put(CITY, "m" + i, marker(i)));
        Assertions.assertFalse(changes().getFirst().has("layers"));
    }
}
