package com.minecraftcitiesnetwork.prettymap.web;

import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;

/**
 * Tells open pages what time it is in a world. They let their own clock run after that, so they only hear of it again when
 * that would be wrong: somebody slept or set the time, it stands still, or the server is slow.
 */
public final class WorldClock {

    /** No module can have this name for its part. */
    private static final String PART = ":time";
    private static final long DAY = 24_000;
    private static final long TICK = TimeUnit.MILLISECONDS.toNanos(50);
    /** Nobody sees on the map that it is so many ticks later. */
    private static final long UNSEEN = 100;

    private long last = -1;
    private long told;
    private long toldAt;
    private boolean isRunning = true;

    /**
     * Call this about once a second, always on the same thread.
     *
     * @param time  the time of day, in ticks
     * @param nanos a clock that never jumps
     */
    public void hear(long time, long nanos, @NotNull LiveFeed feed) {
        boolean isFirst = this.last < 0;
        boolean runs = isFirst || time != this.last;
        long expected = this.told + (this.isRunning ? (nanos - this.toldAt) / TICK : 0);
        long off = Math.floorMod(time - expected, DAY);
        this.last = time;
        if (isFirst || runs != this.isRunning || Math.min(off, DAY - off) > UNSEEN) {
            this.told = time;
            this.toldAt = nanos;
            this.isRunning = runs;
            feed.send(PART, news(time, runs), () -> news(time, runs));
        } else {
            // Whoever comes now shall not hear what time it was a while ago
            feed.greet(PART, () -> news(time, runs));
        }
    }

    private static @NotNull String news(long time, boolean isRunning) {
        return "{\"time\":" + time + ",\"runs\":" + isRunning + "}";
    }
}
