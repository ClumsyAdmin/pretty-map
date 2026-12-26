package com.minecraftcitiesnetwork.prettymap;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.LoadedModule;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleLifecycleManager;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleLoader;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** The jars in plugins/PrettyMap/modules, which show things of other plugins. Main thread only. */
final class Modules {

    private final PrettyMapPlugin plugin;
    private final Path folder;
    private final ModuleLifecycleManager<PrettyMapPlugin> manager;

    Modules(@NotNull PrettyMapPlugin plugin) {
        this.plugin = plugin;
        this.folder = plugin.getDataFolder().toPath().resolve("modules");
        this.manager = new ModuleLifecycleManager<>(plugin, new ModuleLoader(this.folder));
    }

    /** Reads the jars. They start in the server's first tick: after their commands, and after all plugins. */
    void load() {
        try {
            Files.createDirectories(this.folder);
            if (!Files.isWritable(this.folder)) {
                this.plugin.getLogger().severe("The server may not write into " + this.folder + ", so modules cannot start. "
                        + "Make the folder belong to the user that the server runs as.");
            }
            this.manager.load();
        } catch (IOException | LinkageError ex) {
            // The map is worth more than what a module adds to it
            this.plugin.getLogger().log(Level.SEVERE, "Could not read the modules.", ex);
            return;
        }
        this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
            try {
                this.manager.initializeLoaded();
            } catch (LinkageError ex) {
                this.plugin.getLogger().log(Level.SEVERE, "Could not start the modules.", ex);
            }
        });
    }

    /** Adds what modules have for the command. */
    void addCommands(@NotNull Commands registrar, @NotNull LiteralArgumentBuilder<CommandSourceStack> root) {
        this.manager.declareCommands(registrar, root, (source, name) -> source.getSender().sendMessage(
                Component.text("The module " + name + " is not running. The server's log says why.")));
    }

    /** @param answer hears how it went for each module that has settings, on the main thread */
    void reload(@NotNull Consumer<String> answer) {
        for (LoadedModule<PrettyMapPlugin> module : this.manager.getActiveModules().values()) {
            if (!module.manifest().reloadable()) {
                continue;
            }
            String name = module.manifest().moduleName();
            this.manager.reloadAsync(name).whenCompleteAsync((nothing, problem) -> {
                if (problem == null) {
                    answer.accept("Read the settings of the module " + name + " again.");
                } else {
                    this.plugin.getLogger().log(Level.WARNING, "Could not reload the module " + name + ".", problem);
                    answer.accept("Could not read the settings of the module " + name
                            + ", so the old ones stay. The server's log says why.");
                }
            }, this.plugin.getServer().getScheduler().getMainThreadExecutor(this.plugin));
        }
    }

    void stop() {
        this.manager.stop();
    }
}
