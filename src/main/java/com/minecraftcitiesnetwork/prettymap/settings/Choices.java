package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.jetbrains.annotations.NotNull;

/** What the owner chose with a command. It lies in a file of its own, as nobody but the owner writes to settings.yml. */
public final class Choices {

    private static final String FILE = "by-command.properties";
    private static final String ACCEPTED = "accept-mojang-download";
    private static final String LINK = "link";

    private final Path file;
    private final Properties chosen = new Properties();

    public Choices(@NotNull Path folder) throws IOException {
        this.file = folder.resolve(FILE);
        if (Files.exists(this.file)) {
            try (Reader in = Files.newBufferedReader(this.file)) {
                this.chosen.load(in);
            } catch (IllegalArgumentException ex) {
                throw new IOException("Could not read " + FILE, ex);
            }
        }
    }

    public synchronized boolean isDownloadAccepted() {
        return Boolean.parseBoolean(this.chosen.getProperty(ACCEPTED));
    }

    public void acceptDownload() throws IOException {
        keep(ACCEPTED, "true");
    }

    /** Where players can open the map, or an empty text. */
    public synchronized @NotNull String link() {
        return this.chosen.getProperty(LINK, "");
    }

    public void chooseLink(@NotNull String link) throws IOException {
        keep(LINK, link);
    }

    private synchronized void keep(@NotNull String key, @NotNull String value) throws IOException {
        this.chosen.setProperty(key, value);
        Files.createDirectories(this.file.getParent());
        try (Writer out = Files.newBufferedWriter(this.file)) {
            this.chosen.store(out, "What /prettymap accept and /prettymap link chose. A link in settings.yml counts more.");
        }
    }
}
