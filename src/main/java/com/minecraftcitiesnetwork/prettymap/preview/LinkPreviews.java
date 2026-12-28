package com.minecraftcitiesnetwork.prettymap.preview;

import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What chats show below a link to the map: a picture of the place, drawn when they ask for it. It is never on the disk, and
 * stays in memory for a minute, as a chat with many readers may ask more than once.
 */
public final class LinkPreviews {

    /** Nobody looks from farther away. */
    private static final double FARTHEST = 30_000;
    /** The lens takes in so many blocks from top to bottom for each block of distance. */
    private static final double SEEN = 2 * Math.tan(.42);
    private static final Pattern PLACE = Pattern.compile("(?:([a-z0-9_][a-z0-9_.-]{0,130})(?:/|$))?"
            + "(?:(-?\\d{1,8}),(-?\\d{1,8}),(\\d{1,6})(?:,-?\\d{1,9}){0,2})?");
    /** So many pictures are drawn in a minute, whoever asks, and so many wait for their turn. */
    private static final int MOST_IN_A_MINUTE = 60;
    private static final int MOST_WAITING = 4;
    private static final int KEPT = 12;
    private static final long MINUTE = TimeUnit.MINUTES.toNanos(1);

    /**
     * A world as previews need it.
     *
     * @param home x and z of what it shows at first, and how many blocks fit from top to bottom
     */
    public record World(@NotNull String id, @NotNull String title, @NotNull WorldKind kind, int @NotNull [] home, @NotNull Files files) {
    }

    /** Where the files of a world come from. */
    @FunctionalInterface
    public interface Files {

        /** Null when there is no such file. */
        @Nullable MapFile read(int level, int x, int z) throws IOException;
    }

    /**
     * What a link shows.
     *
     * @param isHome whether the link names no place, so that there is no need to tell the coordinates
     */
    public record Place(@NotNull World world, int x, int z, double blocksHigh, boolean isHome) {
    }

    /** Too many ask at once. */
    public static final class BusyException extends Exception {

        private static final long serialVersionUID = 1;
    }

    /** @param type png or jpeg */
    public record Preview(byte @NotNull [] content, @NotNull String type) {
    }

    private record Key(@NotNull String world, int x, int z, @NotNull PlacePicture.Scale scale) {
    }

    private final Function<String, World> worlds;
    private final BooleanSupplier isOn;
    private final LongSupplier clock;
    private final Executor afterAMinute;
    private final Map<Key, Preview> kept = new LinkedHashMap<>();
    private final long[] drawnAt = new long[MOST_IN_A_MINUTE];
    private int drawn;
    private final Semaphore waiting = new Semaphore(MOST_WAITING);

    /** @param worlds finds a world by its name, and the first one without a name. Null: there is none */
    public LinkPreviews(@NotNull Function<String, World> worlds, @NotNull BooleanSupplier isOn) {
        this(worlds, isOn, System::nanoTime, CompletableFuture.delayedExecutor(1, TimeUnit.MINUTES));
    }

    LinkPreviews(@NotNull Function<String, World> worlds, @NotNull BooleanSupplier isOn, @NotNull LongSupplier clock,
                 @NotNull Executor afterAMinute) {
        this.worlds = worlds;
        this.isOn = isOn;
        this.clock = clock;
        this.afterAMinute = afterAMinute;
        Arrays.fill(this.drawnAt, clock.getAsLong() - MINUTE);
    }

    /** The place that an address names, as readAddress in worlds.js reads it. Null when it names none, or previews are off. */
    public @Nullable Place find(@NotNull String address) {
        Matcher named = PLACE.matcher(address);
        if (!this.isOn.getAsBoolean() || !named.matches()) {
            return null;
        }
        World world = this.worlds.apply(named.group(1) == null ? "" : named.group(1));
        if (world == null) {
            return null;
        }
        if (named.group(2) == null) {
            return new Place(world, world.home[0], world.home[1], world.home[2], true);
        }
        double distance = Math.clamp(Double.parseDouble(named.group(4)), 1, FARTHEST);
        return new Place(world, Integer.parseInt(named.group(2)), Integer.parseInt(named.group(3)), distance * SEEN, false);
    }

    /** The picture of a place. One is drawn at a time. */
    public @NotNull Preview draw(@NotNull Place place) throws IOException, BusyException {
        if (!this.waiting.tryAcquire()) {
            throw new BusyException();
        }
        try {
            return drawNext(new Key(place.world.id, place.x, place.z, PlacePicture.Scale.of(place.blocksHigh)), place.world);
        } finally {
            this.waiting.release();
        }
    }

    private synchronized @NotNull Preview drawNext(@NotNull Key key, @NotNull World world) throws IOException, BusyException {
        Preview before = this.kept.get(key);
        if (before != null) {
            return before;
        }
        long now = this.clock.getAsLong();
        if (now - this.drawnAt[this.drawn % MOST_IN_A_MINUTE] < MINUTE) {
            throw new BusyException();
        }
        this.drawnAt[this.drawn++ % MOST_IN_A_MINUTE] = now;
        char[] dots = PlacePicture.draw(world.files::read, world.kind, key.x, key.z, key.scale);
        Preview preview = key.scale.isOfSquares() ? new Preview(PictureFile.png(dots, PlacePicture.WIDTH), "png")
                : new Preview(PictureFile.jpeg(dots, PlacePicture.WIDTH), "jpeg");
        if (this.kept.size() >= KEPT) {
            this.kept.remove(this.kept.keySet().iterator().next());
        }
        this.kept.put(key, preview);
        this.afterAMinute.execute(() -> forget(key, preview));
        return preview;
    }

    private synchronized void forget(@NotNull Key key, @NotNull Preview preview) {
        this.kept.remove(key, preview);
    }

    /**
     * What index.html tells chats about a place.
     *
     * @param title   the name of the map
     * @param address the page, from outside, with a slash at its end
     * @param asked   what the link says after at=
     */
    public static @NotNull String tags(@NotNull Place place, @NotNull String title, @NotNull String address, @NotNull String asked) {
        String name = place.world.title.equals(title) ? title : title + ": " + place.world.title;
        String text = place.isHome ? "Open the map" : "X " + place.x + "  Z " + place.z;
        return tag("og:type", "website") + tag("og:title", name) + tag("og:description", text)
                + tag("og:image", address + "preview?at=" + asked) + tag("og:image:width", "" + PlacePicture.WIDTH)
                + tag("og:image:height", "" + PlacePicture.HEIGHT)
                + "<meta name=\"twitter:card\" content=\"summary_large_image\">\n";
    }

    private static @NotNull String tag(@NotNull String name, @NotNull String content) {
        return "<meta property=\"" + name + "\" content=\"" + content.replace("&", "&amp;").replace("\"", "&quot;")
                .replace("<", "&lt;").replace(">", "&gt;") + "\">\n";
    }
}
