package com.minecraftcitiesnetwork.livemap.command;

import com.minecraftcitiesnetwork.livemap.LiveMap;
import com.minecraftcitiesnetwork.livemap.build.MapWorker;
import com.minecraftcitiesnetwork.livemap.player.HiddenPlayers;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** /livemap: looking after the map for admins, and staying off it for players. */
public final class LiveMapCommand {

    public static final String PERMISSION = "livemap.admin";
    public static final String HIDE_PERMISSION = "livemap.hide";

    private final Supplier<LiveMap> map;
    private final Consumer<Consumer<String>> reload;
    private final HiddenPlayers hidden;

    /** @param reload reads the settings and markers again, and says how that went, maybe in several messages */
    public LiveMapCommand(@NotNull Supplier<LiveMap> map, @NotNull Consumer<Consumer<String>> reload,
                          @NotNull HiddenPlayers hidden) {
        this.map = map;
        this.reload = reload;
        this.hidden = hidden;
    }

    public @NotNull LiteralCommandNode<CommandSourceStack> node() {
        return Commands.literal("livemap")
                .requires(source -> isAdmin(source) || mayHide(source))
                .then(Commands.literal("status").requires(LiveMapCommand::isAdmin)
                        .executes(context -> say(context.getSource(), status(this.map.get()))))
                .then(Commands.literal("redraw").requires(LiveMapCommand::isAdmin)
                        .executes(context -> say(context.getSource(), redraw())))
                .then(Commands.literal("reload").requires(LiveMapCommand::isAdmin)
                        .executes(context -> {
                            this.reload.accept(text -> say(context.getSource(), text));
                            return 1;
                        }))
                .then(Commands.literal("hide").requires(LiveMapCommand::mayHide)
                        .executes(context -> say(context.getSource(), hide((Player) context.getSource().getSender()))))
                .then(Commands.literal("show").requires(LiveMapCommand::mayHide)
                        .executes(context -> say(context.getSource(), show((Player) context.getSource().getSender()))))
                .build();
    }

    private static boolean isAdmin(@NotNull CommandSourceStack source) {
        return source.getSender().hasPermission(PERMISSION);
    }

    private static boolean mayHide(@NotNull CommandSourceStack source) {
        return source.getSender() instanceof Player player && player.hasPermission(HIDE_PERMISSION);
    }

    private @NotNull String hide(@NotNull Player player) {
        this.hidden.hide(player);
        return "You are off the web map until you use /livemap show.";
    }

    private @NotNull String show(@NotNull Player player) {
        this.hidden.show(player);
        return "You are on the web map again.";
    }

    private static int say(@NotNull CommandSourceStack source, @NotNull String text) {
        source.getSender().sendMessage(Component.text(text));
        return 1;
    }

    private @NotNull String redraw() {
        LiveMap now = this.map.get();
        if (now == null) {
            return status(null);
        }
        now.worker().redrawAll();
        return "Drawing the whole map again. The old one stays on show until then.";
    }

    static @NotNull String status(@Nullable LiveMap map) {
        if (map == null) {
            return "The map is not running. The server's log says why.";
        }
        MapWorker worker = map.worker();
        String work = worker.left() == 0 ? "The map is up to date" : "Drawing: " + worker.left() + " patches left";
        return work + ". Drawn since the start: " + worker.done() + ". Open pages: " + map.pages() + ". Port: "
                + map.port() + "."
                + (worker.missed() == 0 ? "" : " Changes that only the saved files showed: " + worker.missed() + ".");
    }
}
