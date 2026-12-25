package com.minecraftcitiesnetwork.livemap.command;

import com.minecraftcitiesnetwork.livemap.LiveMap;
import com.minecraftcitiesnetwork.livemap.build.MapWorker;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** /livemap, for admins. */
public final class LiveMapCommand {

    public static final String PERMISSION = "livemap.admin";

    private final Supplier<LiveMap> map;
    private final Supplier<String> reload;

    /** @param reload reads the settings again and says how that went */
    public LiveMapCommand(@NotNull Supplier<LiveMap> map, @NotNull Supplier<String> reload) {
        this.map = map;
        this.reload = reload;
    }

    public @NotNull LiteralCommandNode<CommandSourceStack> node() {
        return Commands.literal("livemap")
                .requires(source -> source.getSender().hasPermission(PERMISSION))
                .then(Commands.literal("status").executes(context -> say(context.getSource(), status(this.map.get()))))
                .then(Commands.literal("redraw").executes(context -> say(context.getSource(), redraw())))
                .then(Commands.literal("reload").executes(context -> say(context.getSource(), this.reload.get())))
                .build();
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
        return work + ". Drawn since the start: " + worker.done() + ". Open pages: " + map.feed().pages() + ". Port: "
                + map.port() + ".";
    }
}
