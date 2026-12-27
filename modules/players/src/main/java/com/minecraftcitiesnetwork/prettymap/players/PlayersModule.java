package com.minecraftcitiesnetwork.prettymap.players;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleCommandRegistrar;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleCommandRoot;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.SettingsFile;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import com.minecraftcitiesnetwork.prettymap.web.PagePart;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/** Shows players on the map, and lets them stay off it. */
public final class PlayersModule extends SimplePluginModule<PrettyMapPlugin> {

    private static final String HIDE = "prettymap.hide";

    private volatile boolean hasFaces;
    private PlayerMap shown;

    public PlayersModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.hasFaces = read(plugin, dataFolder);
        PlayerMap map = new PlayerMap(plugin, dataFolder.resolve("faces"), () -> this.hasFaces);
        try {
            plugin.addPart(new PagePart(PlayerNews.PART, PlayersModule.class, map::face), map::open);
        } catch (IOException ex) {
            map.close();
            throw new UncheckedIOException("Could not add players to the page", ex);
        } catch (RuntimeException ex) {
            map.close();
            throw ex;
        }
        this.shown = map;
        PluginManager permissions = plugin.getServer().getPluginManager();
        if (permissions.getPermission(HIDE) == null) {
            permissions.addPermission(new Permission(HIDE, "Allows players to take themselves off the web map with"
                    + " /prettymap hide, and to come back", PermissionDefault.TRUE));
        }
    }

    @Override
    public void declareCommands(@NotNull ModuleCommandRoot root, @NotNull ModuleCommandRegistrar registrar) {
        root.then(command("hide", player -> {
            new HiddenPlayers(plugin()).hide(player);
            player.sendMessage(Component.text("You are off the web map until you use /prettymap show."));
        }));
        root.then(command("show", player -> {
            new HiddenPlayers(plugin()).show(player);
            player.sendMessage(Component.text("You are on the web map again."));
        }));
    }

    private static @NotNull LiteralArgumentBuilder<CommandSourceStack> command(@NotNull String name,
                                                                               @NotNull Consumer<Player> work) {
        return Commands.literal(name)
                .requires(source -> source.getSender() instanceof Player player && player.hasPermission(HIDE))
                .executes(context -> {
                    work.accept((Player) context.getSource().getSender());
                    return 1;
                });
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull PrettyMapPlugin plugin) {
        Path folder = dataFolder();
        BukkitScheduler scheduler = plugin.getServer().getScheduler();
        return CompletableFuture.runAsync(() -> this.hasFaces = read(plugin, folder),
                work -> scheduler.runTaskAsynchronously(plugin, work));
    }

    private static boolean read(@NotNull PrettyMapPlugin plugin, @NotNull Path folder) {
        try {
            return new SettingsFile(folder, "config.yml", () -> PlayersModule.class.getResourceAsStream("/config.yml"),
                    plugin.getLogger()).read().node("faces").getBoolean(true);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the module's config.yml", ex);
        }
    }

    @Override
    public void shutdown(@NotNull PrettyMapPlugin plugin) {
        plugin.removePart(PlayerNews.PART);
        plugin.getServer().getPluginManager().removePermission(HIDE);
        this.shown.close();
        super.shutdown(plugin);
    }
}
