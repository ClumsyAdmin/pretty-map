package com.minecraftcitiesnetwork.prettymap.command;

import com.minecraftcitiesnetwork.prettymap.PrettyMap;
import com.minecraftcitiesnetwork.prettymap.build.MapWorker;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** /prettymap: a link to the map, and looking after it. Modules add more to it. */
public final class PrettyMapCommand {

    public static final String PERMISSION = "prettymap.admin";

    private final Supplier<PrettyMap> map;
    private final Supplier<String> link;
    private final Consumer<Consumer<String>> reload;

    /**
     * @param link   where players can open the map; empty when nobody has said
     * @param reload reads the settings and markers again, and says how that went, maybe in several messages
     */
    public PrettyMapCommand(@NotNull Supplier<PrettyMap> map, @NotNull Supplier<String> link,
                            @NotNull Consumer<Consumer<String>> reload) {
        this.map = map;
        this.link = link;
        this.reload = reload;
    }

    public @NotNull LiteralArgumentBuilder<CommandSourceStack> root() {
        return Commands.literal("prettymap")
                .executes(context -> {
                    context.getSource().getSender().sendMessage(open(this.link.get(), isAdmin(context.getSource())));
                    return 1;
                })
                .then(Commands.literal("status").requires(PrettyMapCommand::isAdmin)
                        .executes(context -> say(context.getSource(), status(this.map.get()))))
                .then(Commands.literal("redraw").requires(PrettyMapCommand::isAdmin)
                        .executes(context -> say(context.getSource(), redraw())))
                .then(Commands.literal("reload").requires(PrettyMapCommand::isAdmin)
                        .executes(context -> {
                            this.reload.accept(text -> say(context.getSource(), text));
                            return 1;
                        }));
    }

    /** The address itself is what to click on, so that the console and people on a phone can read it as well. */
    static @NotNull Component open(@NotNull String link, boolean isAdmin) {
        if (link.isEmpty()) {
            return Component.text(isAdmin ? "Set link in plugins/PrettyMap/settings.yml to the address of your map, and use"
                    + " /prettymap reload. Then this command gives players a link to it."
                    : "This server has not said where its map is.");
        }
        return Component.text("Map: ").append(Component.text(link, NamedTextColor.AQUA, TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.openUrl(link)));
    }

    private static boolean isAdmin(@NotNull CommandSourceStack source) {
        return source.getSender().hasPermission(PERMISSION);
    }

    private static int say(@NotNull CommandSourceStack source, @NotNull String text) {
        source.getSender().sendMessage(Component.text(text));
        return 1;
    }

    private @NotNull String redraw() {
        PrettyMap now = this.map.get();
        if (now == null || now.worker().hasEnded()) {
            return status(now);
        }
        now.worker().redrawAll();
        return "Drawing the whole map again. The old one stays on show until then.";
    }

    static @NotNull String status(@Nullable PrettyMap map) {
        if (map == null) {
            return "The map is not running. The server's log says why.";
        }
        MapWorker worker = map.worker();
        return progress(worker) + " Drawn since the start: " + worker.done() + ". Open pages: " + map.pages() + ". "
                + (map.port() < 0 ? "Nobody can open it: the server's log says why." : "Port: " + map.port() + ".")
                + (worker.missed() == 0 ? "" : " Changes that only the saved files showed: " + worker.missed() + ".");
    }

    static @NotNull String progress(@NotNull MapWorker worker) {
        if (worker.hasEnded()) {
            return "The map does not change any more until the server restarts. The server's log says why.";
        }
        return (worker.left() == 0 ? "The map is up to date." : "Drawing: " + worker.left() + " patches left.")
                + (worker.isInTrouble() ? " Something keeps going wrong. The server's log says what." : "");
    }
}
