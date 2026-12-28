package com.minecraftcitiesnetwork.prettymap.command;

import com.minecraftcitiesnetwork.prettymap.web.WebAddress;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PrettyMapCommandTest {

    private static final WebAddress EVERYWHERE = new WebAddress("0.0.0.0", 8110, null);

    private static @NotNull InetSocketAddress joined(@NotNull String host) {
        return InetSocketAddress.createUnresolved(host, 25565);
    }

    @Test
    void theNameThatTheOwnerJoinedWithLeadsToTheMap() {
        Assertions.assertEquals("http://play.example.com:8110", PrettyMapCommand.guess(joined("play.example.com"), EVERYWHERE));
        Assertions.assertEquals("http://play.example.com:8110", PrettyMapCommand.guess(joined("play.example.com."), EVERYWHERE));
        Assertions.assertEquals("http://10.0.0.5:8110", PrettyMapCommand.guess(joined("10.0.0.5"), EVERYWHERE));
        Assertions.assertEquals("http://[2001:db8::1]:8110", PrettyMapCommand.guess(joined("2001:db8::1"), EVERYWHERE));
    }

    @Test
    void nothingIsGuessedWhereItWouldBeWrong() {
        Assertions.assertNull(PrettyMapCommand.guess(null, EVERYWHERE));
        Assertions.assertNull(PrettyMapCommand.guess(joined("odd\0name"), EVERYWHERE));
        Assertions.assertNull(PrettyMapCommand.guess(joined("a.example"), new WebAddress("127.0.0.1", 8110, null)));
        Assertions.assertNull(PrettyMapCommand.guess(joined("a.example"), new WebAddress("0.0.0.0", 443,
                new WebAddress.Certificate(Path.of("a"), Path.of("b")))));
    }

    @Test
    void aPlaceIsAddedToTheLink() {
        Assertions.assertEquals("https://map.example.com?at=the_end/-5,12,300",
                PrettyMapCommand.placeOn("https://map.example.com", "the_end", -5, 12));
        Assertions.assertEquals("https://example.com/map/?at=a/0,0,300",
                PrettyMapCommand.placeOn("https://example.com/map/#b/1,2,3", "a", 0, 0));
    }
}
