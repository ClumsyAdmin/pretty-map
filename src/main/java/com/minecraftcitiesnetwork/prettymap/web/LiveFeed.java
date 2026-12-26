package com.minecraftcitiesnetwork.prettymap.web;

import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Passes news on to every open page. A page that does not keep up is cut off, and comes back by itself. */
public final class LiveFeed {

    static final String END = "";
    private static final Supplier<String> NOBODY = () -> "[]";
    private static final int WAITING = 64;
    private static final int MOST_PAGES = 2000;

    private final Set<BlockingQueue<String>> pages = ConcurrentHashMap.newKeySet();
    /** Writes the list as it is now, for new pages. Guarded by this, so a new page misses no move after it. */
    private Supplier<String> players = NOBODY;
    /** Which version of the markers there is. Null while nobody has said so. */
    private String markers;
    /** The highest version of any file that pages were told about. */
    private int version;

    /** Who is on the map now, for every page. */
    public synchronized void sendPlayers(@NotNull String everybody) {
        this.players = () -> everybody;
        send("players", everybody);
    }

    /**
     * Only the players who moved, by their place in the list that pages already have.
     *
     * @param everybody writes the whole list. It is only asked when a new page comes, on that page's thread
     */
    public synchronized void sendMoves(@NotNull String moved, @NotNull Supplier<String> everybody) {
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

    /**
     * Only one thread may call this, so that changes stay in order.
     *
     * @param json    writes what is different, if any page is open. That may take long, and nobody else waits for it.
     *                When it throws, it is as if this was never called
     * @param version the highest version that any file of the map has now
     */
    public void sendChange(@NotNull Supplier<String> json, int version) {
        synchronized (this) {
            if (!isWatched()) {
                this.version = version;
                return;
            }
        }
        String change = json.get();
        synchronized (this) {
            // A page that came in the meantime was told the version before, and hears of this change like the others
            this.version = version;
            send("change", change);
        }
    }

    /** Which version the map had before anything new was drawn. */
    public synchronized void startAt(int version) {
        this.version = Math.max(this.version, version);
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
        String now = this.players.get();
        // Written once, however many pages come at the same time
        this.players = () -> now;
        page.add(message("players", now));
        // The page may have loaded the list of files just before the last change
        page.add(message("version", String.valueOf(this.version)));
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
