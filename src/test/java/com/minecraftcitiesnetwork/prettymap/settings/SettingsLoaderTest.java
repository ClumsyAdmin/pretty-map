package com.minecraftcitiesnetwork.prettymap.settings;

import com.minecraftcitiesnetwork.prettymap.web.WebAddress;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsLoaderTest {

    @TempDir
    private Path folder;

    @Test
    void theFileThatComesWithThePluginIsValidAndDownloadsNothing() throws IOException {
        PrettyMapSettings settings = new SettingsLoader(this.folder, Logger.getLogger("test")).load();
        Assertions.assertFalse(settings.acceptMojangDownload());
        Assertions.assertEquals(3000, settings.worlds().getFirst().radius());
        Assertions.assertEquals(new WebAddress("0.0.0.0", 8110, null), settings.webAddress());
        Assertions.assertEquals(List.of(), settings.resourcePacks());
        Assertions.assertEquals(List.of("map"), settings.aliases());
    }

    @Test
    void theFirstFileHasTheWorldOfTheServer() throws IOException {
        SettingsLoader loader = new SettingsLoader(this.folder, Logger.getLogger("test"));
        loader.writeFirst("it's $1", -40, 200, 1500);
        Assertions.assertEquals(List.of(new WorldSettings("it's $1", "Overworld", -40, 200, 1500, 0, null, null)), loader.load().worlds());
        Assertions.assertTrue(Files.readString(this.folder.resolve("settings.yml")).contains("# To show the Nether"));
        loader.writeFirst("other", 0, 0, 10);
        Assertions.assertEquals("it's $1", loader.load().worlds().getFirst().world(), "a file that is there stays");
    }

    @Test
    void aFileFromWhenThereWasOnlyOneWorldStillWorks() throws IOException {
        try (InputStream old = SettingsLoaderTest.class.getResourceAsStream("/settings-one-world.yml")) {
            Files.write(this.folder.resolve("settings.yml"), Objects.requireNonNull(old).readAllBytes());
        }
        List<String> warnings = new ArrayList<>();
        Logger logger = Logger.getAnonymousLogger();
        logger.setFilter(message -> warnings.add(message.getMessage()) && false);
        PrettyMapSettings settings = new SettingsLoader(this.folder, logger).load();
        Assertions.assertEquals(List.of(new WorldSettings("world", null, 0, 0, 3000, 0, null, null)), settings.worlds());
        Assertions.assertNull(settings.webAddress().certificate());
        Assertions.assertEquals(List.of("map"), settings.aliases());
        // Settings that came later may be missed, but nothing about worlds
        Assertions.assertTrue(warnings.stream().noneMatch(warning -> warning.contains("world")), warnings.toString());
    }

    @Test
    void theCommandHasTheNamesTheOwnerWants() throws IOException {
        Assertions.assertEquals(List.of("karte", "worldmap"), aliases("['/Karte', world map, karte, '']"));
        Assertions.assertEquals(List.of(), aliases("[]"));
    }

    @Test
    void startsWithWhatItCameWithWhenTheFolderIsClosed() throws IOException {
        List<String> warnings = new ArrayList<>();
        Logger logger = Logger.getAnonymousLogger();
        logger.setFilter(message -> warnings.add(message.getMessage()) && false);
        Assumptions.assumeTrue(this.folder.toFile().setWritable(false) && !Files.isWritable(this.folder));
        try {
            Assertions.assertEquals(List.of("map"), new SettingsLoader(this.folder, logger).load().aliases());
        } finally {
            Assertions.assertTrue(this.folder.toFile().setWritable(true));
        }
        Assertions.assertTrue(warnings.stream().anyMatch(warning -> warning.contains("may not write")), warnings.toString());
    }

    @Test
    void aFileThatCannotBeReadIsNotReplacedByWhatItCameWith() throws IOException {
        SettingsLoader loader = new SettingsLoader(this.folder, Logger.getLogger("test"));
        loader.load();
        File file = this.folder.resolve("settings.yml").toFile();
        Assumptions.assumeTrue(file.setReadable(false) && !Files.isReadable(file.toPath()));
        Assertions.assertThrows(IOException.class, loader::load);
    }

    private @NotNull List<String> aliases(@NotNull String written) throws IOException {
        SettingsLoader loader = new SettingsLoader(this.folder, Logger.getLogger("test"));
        loader.load();
        Path file = this.folder.resolve("settings.yml");
        Files.writeString(file, Files.readString(file).replaceFirst("(?s)aliases:.*", "aliases: " + written + "\n"));
        return loader.load().aliases();
    }

    @Test
    void theLinkIsWhatABrowserCanOpen() throws IOException {
        SettingsLoader loader = new SettingsLoader(this.folder, Logger.getLogger("test"));
        Assertions.assertEquals("", loader.load().link());
        Path file = this.folder.resolve("settings.yml");
        String own = Files.readString(file);
        Files.writeString(file, own.replace("link: ''", "link: ' map.example.com '"));
        Assertions.assertEquals("https://map.example.com", loader.load().link());
        Files.writeString(file, own.replace("link: ''", "link: http://10.0.0.1:8110"));
        Assertions.assertEquals("http://10.0.0.1:8110", loader.load().link());
        // The map's own port knows no https without a certificate
        Files.writeString(file, own.replace("link: ''", "link: play.example.com:8110"));
        Assertions.assertEquals("http://play.example.com:8110", loader.load().link());
        Files.writeString(file, own.replace("link: ''", "link: play.example.com:8443"));
        Assertions.assertEquals("https://play.example.com:8443", loader.load().link());
        // As in a file from before there was a link
        Files.writeString(file, own.replace("link: ''", ""));
        Assertions.assertEquals("", loader.load().link());
    }

    @Test
    void websitesMayAskOnlyWhenTheOwnerSaysSo() throws IOException {
        SettingsLoader loader = new SettingsLoader(this.folder, Logger.getLogger("test"));
        Assertions.assertFalse(loader.load().webApi());
        Path file = this.folder.resolve("settings.yml");
        String own = Files.readString(file);
        Files.writeString(file, own.replace("web-api: false", "web-api: true"));
        Assertions.assertTrue(loader.load().webApi());
        // As in a file from before there was one
        Files.writeString(file, own.replace("web-api: false", ""));
        Assertions.assertFalse(loader.load().webApi());
    }

    @Test
    void coordinatesAreCopiedAsTheOwnerWantsButNeverWithoutBoth() throws IOException {
        SettingsLoader loader = new SettingsLoader(this.folder, Logger.getLogger("test"));
        Assertions.assertEquals("{x} ~ {z}", loader.load().copyCoordinatesAs());
        Path file = this.folder.resolve("settings.yml");
        String line = "copy-coordinates-as: '{x} ~ {z}'", own = Files.readString(file);
        Files.writeString(file, own.replace(line, "copy-coordinates-as: '{x} {z}'"));
        Assertions.assertEquals("{x} {z}", loader.load().copyCoordinatesAs());
        Files.writeString(file, own.replace(line, "copy-coordinates-as: '{x} ~ {y}'"));
        Assertions.assertEquals("{x} ~ {z}", loader.load().copyCoordinatesAs());
        // As in a file from before there was a choice
        Files.writeString(file, own.replace(line, ""));
        Assertions.assertEquals("{x} ~ {z}", loader.load().copyCoordinatesAs());
    }

    @Test
    void theOwnersFileIsNeverChanged() throws IOException {
        SettingsLoader loader = new SettingsLoader(this.folder, Logger.getLogger("test"));
        loader.load();
        Path file = this.folder.resolve("settings.yml");
        String own = Files.readString(file).replace("radius: 3000", "radius: 500 # mine").replace("title: Map\n", "title: City\n");
        Files.writeString(file, own);
        Assertions.assertEquals(500, loader.load().worlds().getFirst().radius());
        Assertions.assertEquals(own, Files.readString(file));
    }

    @Test
    void onlyKnownGlobesCount() {
        Assertions.assertEquals("whole", new WorldSettings("world", null, 0, 0, 2000, 1000, " Whole", null).globe());
        Assertions.assertNull(new WorldSettings("world", null, 0, 0, 2000, -5, "false", null).globe());
        Assertions.assertEquals(0, new WorldSettings("world", null, 0, 0, 2000, -5, null, null).radiusZ());
    }

    @Test
    void aWorldOpensWhereTheSettingsSay() {
        WorldSettings world = new WorldSettings("world", null, 100, -50, 2000, 0, null, null);
        Assertions.assertArrayEquals(new int[] {100, -50, 4000, 0}, world.start().numbers(world), "all of it from above");
        Assertions.assertArrayEquals(new int[] {0, 7, 600, 72}, new StartSettings(0, 7, 600, "3D").numbers(world));
        Assertions.assertArrayEquals(new int[] {100, -50, 4000, 0}, new StartSettings(null, null, -1, "odd").numbers(world));
    }

    @Test
    void whatWasChosenByCommandStaysAndTheFileCountsMore() throws IOException {
        SettingsLoader loader = new SettingsLoader(this.folder, Logger.getLogger("test"));
        Choices choices = new Choices(this.folder);
        Assertions.assertFalse(loader.load().with(choices).acceptMojangDownload());
        choices.acceptDownload();
        choices.chooseLink("play.example.com:8110");
        PrettyMapSettings now = loader.load().with(new Choices(this.folder));
        Assertions.assertTrue(now.acceptMojangDownload());
        Assertions.assertEquals("http://play.example.com:8110", now.link());
        Path file = this.folder.resolve("settings.yml");
        Files.writeString(file, Files.readString(file).replace("link: ''", "link: map.example.com")
                .replace("only-flat: false", "only-flat: true"));
        Assertions.assertEquals("https://map.example.com", loader.load().with(choices).link());
        Assertions.assertTrue(loader.load().with(choices).onlyFlat(), "whatever has no choice stays as written");
        Assertions.assertEquals("day", loader.load().with(choices).timeOfDay());
        Files.writeString(file, Files.readString(file).replace("time-of-day: day", "time-of-day: World"));
        Assertions.assertEquals("world", loader.load().with(choices).timeOfDay());
        Files.writeString(file, Files.readString(file).replace("time-of-day: World", "time-of-day: noon"));
        Assertions.assertEquals("day", loader.load().with(choices).timeOfDay());
    }
}
