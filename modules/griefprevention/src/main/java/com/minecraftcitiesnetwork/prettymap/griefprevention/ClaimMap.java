package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import me.ryanhamshire.GriefPrevention.events.ClaimChangeEvent;
import me.ryanhamshire.GriefPrevention.events.ClaimCreatedEvent;
import me.ryanhamshire.GriefPrevention.events.ClaimDeletedEvent;
import me.ryanhamshire.GriefPrevention.events.ClaimTransferEvent;
import me.ryanhamshire.GriefPrevention.events.TrustChangedEvent;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

/** GriefPrevention's claims on the map, from {@link #start} until {@link #close}. Main thread only. */
final class ClaimMap implements AutoCloseable {

    private static final long TICKS_BETWEEN_LOOKS = 20;
    /** Whatever happens to a claim, one of these is told. A changed size is a kind of the first. */
    private static final List<Class<? extends Event>> CHANGES = List.of(ClaimChangeEvent.class, ClaimCreatedEvent.class,
            ClaimDeletedEvent.class, ClaimTransferEvent.class, TrustChangedEvent.class);

    private final Server server;
    private final Logger logger;
    private final ExecutorService worker;
    private final MarkerLayer layer;
    private final ClaimReader reader;
    private final ClaimMarkers markers;
    private final int looksBetweenAll;
    private final Listener changes = new Listener() {
    };
    private final BukkitTask looks;
    private boolean isChanged = true;
    private int looksSinceAll;

    private ClaimMap(@NotNull Plugin plugin, @NotNull PrettyMapApi map, @NotNull ClaimSettings settings) {
        this.server = plugin.getServer();
        this.logger = plugin.getLogger();
        // One thread, so that older claims never overwrite newer ones
        this.worker = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().daemon().name("PrettyMap griefprevention").factory());
        this.layer = map.layer(plugin, "griefprevention.claims", settings.name());
        this.layer.setShownAtFirst(settings.isShownAtFirst());
        this.reader = new ClaimReader(settings);
        this.markers = new ClaimMarkers(settings, new Names(id -> this.server.getOfflinePlayer(id).getName()));
        this.looksBetweenAll = settings.secondsBetweenAll();
        for (Class<? extends Event> kind : CHANGES) {
            this.server.getPluginManager().registerEvent(kind, this.changes, EventPriority.MONITOR,
                    (ignored, event) -> this.isChanged = true, plugin);
        }
        this.looks = this.server.getScheduler().runTaskTimer(plugin, this::look, 0, TICKS_BETWEEN_LOOKS);
    }

    static @NotNull ClaimMap start(@NotNull Plugin plugin, @NotNull ClaimSettings settings) {
        // All that may fail comes first, as nobody would clean up after it
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        Objects.requireNonNull(GriefPrevention.instance.dataStore, "GriefPrevention has not read its claims");
        return new ClaimMap(plugin, map, settings);
    }

    /**
     * GriefPrevention tells of most changes before it makes them, so the claims are read a little later. It does not tell
     * when a command deletes the claims of a world, or when another plugin changes the size of one.
     */
    private void look() {
        if (!this.isChanged && ++this.looksSinceAll < this.looksBetweenAll) {
            return;
        }
        this.isChanged = false;
        this.looksSinceAll = 0;
        Map<World, List<Land>> claims = this.reader.read(this.server.getWorlds());
        this.worker.execute(() -> show(claims));
    }

    private void show(@NotNull Map<World, List<Land>> claims) {
        try {
            claims.forEach((world, ofWorld) -> this.layer.replaceAll(world,
                    this.markers.of(List.of(world.getName(), world.getKey().toString()), ofWorld)));
        } catch (RuntimeException ex) {
            this.logger.log(Level.WARNING, "Could not show the claims of GriefPrevention. The map keeps those it has.", ex);
        }
    }

    @Override
    public void close() {
        this.looks.cancel();
        HandlerList.unregisterAll(this.changes);
        this.worker.shutdownNow();
        this.layer.delete();
    }
}
