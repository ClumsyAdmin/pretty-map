package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonArray;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** Tells open pages who is there when that changes, and otherwise only who moved. */
final class PlayerNews {

    private final LiveFeed feed;
    private List<Spot> last = List.of();

    PlayerNews(@NotNull LiveFeed feed) {
        this.feed = feed;
    }

    void tell(@NotNull List<Spot> now) {
        List<Spot> before = this.last;
        List<Spot> copy = List.copyOf(now);
        this.last = copy;
        if (!isSameGroup(before, now)) {
            this.feed.sendPlayers(everybody(now));
            return;
        }
        JsonArray moved = new JsonArray();
        for (int i = 0; i < now.size(); i++) {
            Spot spot = now.get(i);
            if (!spot.equals(before.get(i))) {
                moved.add(i);
                addPlace(moved, spot);
            }
        }
        if (!moved.isEmpty()) {
            this.feed.sendMoves(moved.toString(), () -> everybody(copy));
        }
    }

    /** Nobody looks: the next page has to hear about everybody. */
    void forget() {
        this.last = List.of();
        this.feed.forgetPlayers();
    }

    private static boolean isSameGroup(@NotNull List<Spot> before, @NotNull List<Spot> now) {
        if (before.size() != now.size()) {
            return false;
        }
        for (int i = 0; i < now.size(); i++) {
            if (!before.get(i).isSamePlayer(now.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static @NotNull String everybody(@NotNull List<Spot> spots) {
        JsonArray all = new JsonArray();
        for (Spot spot : spots) {
            JsonArray one = new JsonArray();
            one.add(spot.id().toString());
            one.add(spot.name());
            addPlace(one, spot);
            if (spot.face() != null) {
                one.add(spot.face());
            }
            all.add(one);
        }
        return all.toString();
    }

    private static void addPlace(@NotNull JsonArray to, @NotNull Spot spot) {
        to.add(spot.x());
        to.add(spot.y());
        to.add(spot.z());
        to.add(spot.turn());
    }
}
