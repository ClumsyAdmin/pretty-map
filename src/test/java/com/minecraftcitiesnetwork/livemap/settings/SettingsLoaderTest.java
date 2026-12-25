package com.minecraftcitiesnetwork.livemap.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsLoaderTest {

    @TempDir
    private Path folder;

    @Test
    void theFileThatComesWithThePluginIsValidAndDownloadsNothing() throws IOException {
        LiveMapSettings settings = new SettingsLoader(this.folder, Logger.getLogger("test")).load();
        Assertions.assertFalse(settings.acceptMojangDownload());
        Assertions.assertEquals(3000, settings.radius());
        Assertions.assertEquals(8110, settings.port());
        Assertions.assertEquals(1, settings.resourcePacks().size());
        Assertions.assertTrue(settings.showPlayers());
        Assertions.assertTrue(settings.playerFaces());
    }

    @Test
    void theOwnersFileIsNeverChanged() throws IOException {
        SettingsLoader loader = new SettingsLoader(this.folder, Logger.getLogger("test"));
        loader.load();
        Path file = this.folder.resolve("settings.yml");
        String own = Files.readString(file).replace("radius: 3000", "radius: 500 # mine").replace("title: Map\n", "title: City\n");
        Files.writeString(file, own);
        Assertions.assertEquals(500, loader.load().radius());
        Assertions.assertEquals(own, Files.readString(file));
    }
}
