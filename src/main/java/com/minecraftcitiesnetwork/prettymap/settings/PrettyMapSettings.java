package com.minecraftcitiesnetwork.prettymap.settings;

import com.minecraftcitiesnetwork.prettymap.web.WebAddress;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** What stands in settings.yml. */
@ConfigSerializable
public record PrettyMapSettings(
        @Setting("accept-mojang-download") boolean acceptMojangDownload,
        @Setting("worlds") @Required @NotNull List<WorldSettings> worlds,
        @Setting("title") @Required @NotNull String title,
        @Setting("address") @Required @NotNull String address,
        @Setting("port") int port,
        @Setting("link") @Nullable String link,
        @Setting("link-previews") @Nullable Boolean linkPreviews,
        @Setting("certificate") @Nullable String certificate,
        @Setting("certificate-key") @Nullable String certificateKey,
        @Setting("web-api") boolean webApi,
        @Setting("only-flat") boolean onlyFlat,
        @Setting("time-of-day") @Nullable String timeOfDay,
        @Setting("icon-names") @Nullable String iconNames,
        @Setting("icon-names-side") @Nullable String iconNamesSide,
        @Setting("copy-coordinates-as") @Nullable String copyCoordinatesAs,
        @Setting("core-percent") int corePercent,
        @Setting("resource-packs") @Required @NotNull List<String> resourcePacks,
        @Setting("aliases") @Required @NotNull List<String> aliases
) {

    private static final int DEFAULT_PORT = 8110;
    private static final List<String> TIMES = List.of("day", "night", "world");
    private static final List<String> SIDES = List.of("above", "below", "left", "right");
    private static final String X_AND_Z = "{x} ~ {z}";
    private static final int DEFAULT_PERCENT = 50;
    /** With more than this the one thread that reads and writes for all builders would hold them up. */
    private static final int MOST_PERCENT = 800;

    public PrettyMapSettings {
        // A number that is missing arrives as 0
        port = port <= 0 ? DEFAULT_PORT : port;
        corePercent = corePercent <= 0 ? DEFAULT_PERCENT : Math.min(MOST_PERCENT, corePercent);
        link = fullAddress(link == null ? "" : link, port, word(certificate).isEmpty());
        // Older settings do not have it
        linkPreviews = linkPreviews == null || linkPreviews;
        timeOfDay = TIMES.contains(word(timeOfDay)) ? word(timeOfDay) : TIMES.getFirst();
        iconNames = word(iconNames).equals("always") ? "always" : "hover";
        iconNamesSide = SIDES.contains(word(iconNamesSide)) ? word(iconNamesSide) : SIDES.getFirst();
        // Without both numbers it would not tell a place
        copyCoordinatesAs = copyCoordinatesAs != null && copyCoordinatesAs.contains("{x}") && copyCoordinatesAs.contains("{z}")
                ? copyCoordinatesAs : X_AND_Z;
        worlds = List.copyOf(worlds);
        resourcePacks = List.copyOf(resourcePacks);
        aliases = aliases.stream().map(PrettyMapSettings::commandName)
                .filter(name -> !name.isEmpty()).distinct().toList();
    }

    private static @NotNull String word(@Nullable String written) {
        return written == null ? "" : written.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * People write map.example.com, but a link needs to say how to get there. The map's own port knows no https without a
     * certificate; everything else has a web server in front.
     */
    private static @NotNull String fullAddress(@NotNull String written, int port, boolean isPlain) {
        String address = written.replaceAll("\\s", "");
        if (address.isEmpty() || address.matches("(?i)https?://.*")) {
            return address;
        }
        return (isPlain && address.matches("[^/]*:" + port + "(/.*)?") ? "http://" : "https://") + address;
    }

    /** The same with what the owner chose by command. What stands in the file counts more. */
    public @NotNull PrettyMapSettings with(@NotNull Choices choices) {
        return new PrettyMapSettings(this.acceptMojangDownload || choices.isDownloadAccepted(), this.worlds, this.title,
                this.address, this.port, this.link.isEmpty() ? choices.link() : this.link, this.linkPreviews, this.certificate, this.certificateKey,
                this.webApi, this.onlyFlat, this.timeOfDay, this.iconNames, this.iconNamesSide, this.copyCoordinatesAs, this.corePercent, this.resourcePacks, this.aliases);
    }

    /** What people type after the slash, which some will write as well. A command cannot have spaces. */
    private static @NotNull String commandName(@NotNull String written) {
        return written.replaceAll("^/+|\\s", "").toLowerCase(Locale.ROOT);
    }

    /** Where the map can be opened. Without a certificate that is plain http. */
    public @NotNull WebAddress webAddress() {
        // Files that are not named arrive as null from older settings
        String chain = this.certificate == null ? "" : this.certificate.strip();
        String key = this.certificateKey == null ? "" : this.certificateKey.strip();
        // With only one of them https fails with a message, rather than being plain http without a word
        return new WebAddress(this.address, this.port, chain.isEmpty() && key.isEmpty() ? null
                : new WebAddress.Certificate(Path.of(chain), Path.of(key)));
    }
}
