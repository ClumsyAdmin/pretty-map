package com.minecraftcitiesnetwork.livemap.web;

import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Passes news on to every open page. A page that does not keep up is cut off, and comes back by itself. */
public final class LiveFeed {

    static final String END = "";
    private static final String NOBODY = "[]";
    private static final int WAITING = 64;
    private static final int MOST_PAGES = 2000;

    private final Set<BlockingQueue<String>> pages = ConcurrentHashMap.newKeySet();
    /** The list as it is now. Guarded by this, so a new page misses no move after it. */
    private String players = NOBODY;
    /** Which version of the markers there is. Null while nobody has said so. */
    private String markers;

    /** Who is on the map now, for every page. */
    public synchronized void sendPlayers(@NotNull String everybody) {
        this.players = everybody;
        send("players", everybody);
    }

    /** Only the players who moved, by their place in the list that pages already have. New pages get everybody. */
    public synchronized void sendMoves(@NotNull String moved, @NotNull String everybody) {
        this.players = everybody;
        send("moved", moved);
    }

    public synchronized void forgetPlayers() {
        this.players = NOBODY;
    }

    /** @param change what is different, or the same as {@code greeting} when pages have to load all markers anew */
    public synchronized void sendMarkers(@NotNull String greeting, @NotNull String change) {
        this.markers = greeting;
        send("markers", change);
    }

    public void sendChange(@NotNull String json) {
        send("change", json);
    }

    private void send(@NotNull String kind, @NotNull String json) {
        String message = message(kind, json);
        for (BlockingQueue<String> page : this.pages) {
            if (!page.offer(message)) {
                close(page);
            }
        }
    }

    private static @NotNull String message(@NotNull String kind, @NotNull String json) {
        return "event: " + kind + "\ndata: " + json + "\n\n";
    }

    public boolean isWatched() {
        return !this.pages.isEmpty();
    }

    public int pages() {
        return this.pages.size();
    }

    /** Null when there are too many pages already. */
    synchronized @Nullable BlockingQueue<String> open() {
        if (this.pages.size() >= MOST_PAGES) {
            return null;
        }
        BlockingQueue<String> page = new ArrayBlockingQueue<>(WAITING);
        // Also when nobody is there: a page that comes back may still show players from before
        page.add(message("players", this.players));
        if (this.markers != null) {
            page.add(message("markers", this.markers));
        }
        this.pages.add(page);
        return page;
    }

    void close(@NotNull BlockingQueue<String> page) {
        this.pages.remove(page);
        page.clear();
        page.add(END);
    }

    public void closeAll() {
        this.pages.forEach(this::close);
    }
}
