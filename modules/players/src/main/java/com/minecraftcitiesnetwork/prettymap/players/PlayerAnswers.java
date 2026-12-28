package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;

/**
 * What websites hear when they ask for players: the same as pages. They ask from any thread, and the main thread answers
 * when it has looked the next time.
 */
final class PlayerAnswers {

    private static final double TENTHS = 10;

    /** Null while nobody waits. */
    private final AtomicReference<CompletableFuture<List<Spot>>> asked = new AtomicReference<>();

    @NotNull CompletableFuture<JsonElement> ask() {
        CompletableFuture<List<Spot>> next = this.asked.updateAndGet(
                waiting -> waiting == null ? new CompletableFuture<>() : waiting);
        // Not on the main thread, which only hands over what it saw
        return next.thenApplyAsync(PlayerAnswers::json);
    }

    boolean isAsked() {
        return this.asked.get() != null;
    }

    void tell(@NotNull List<Spot> now) {
        CompletableFuture<List<Spot>> waiting = this.asked.getAndSet(null);
        if (waiting != null) {
            waiting.complete(List.copyOf(now));
        }
    }

    private static @NotNull JsonElement json(@NotNull List<Spot> spots) {
        JsonArray all = new JsonArray(spots.size());
        for (Spot spot : spots) {
            JsonObject one = new JsonObject();
            one.addProperty("id", spot.id().toString());
            one.addProperty("name", spot.name());
            one.addProperty("x", spot.x() / TENTHS);
            one.addProperty("y", spot.y() / TENTHS);
            one.addProperty("z", spot.z() / TENTHS);
            if (spot.doing() != Doing.UNTOLD) {
                one.addProperty("turn", spot.turn());
                one.addProperty("doing", spot.doing().name().toLowerCase(Locale.ROOT).replace('_', '-'));
            }
            if (spot.face() != null && !spot.face().isEmpty()) {
                one.addProperty("face", "data/parts/" + PlayerNews.PART + "/" + spot.face() + ".png");
            }
            all.add(one);
        }
        return all;
    }
}
