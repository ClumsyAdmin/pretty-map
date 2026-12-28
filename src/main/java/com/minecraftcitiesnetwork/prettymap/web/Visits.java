package com.minecraftcitiesnetwork.prettymap.web;

import java.net.InetAddress;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Whether anybody could open the page since the start, and from where. It keeps no addresses. */
public final class Visits {

    private volatile boolean fromInside;
    private volatile boolean fromOutside;

    /**
     * Somebody opened the page.
     *
     * @param from      the other end of the connection
     * @param forwarded who a web server in front says it was, or null
     */
    void add(@Nullable InetAddress from, @Nullable String forwarded) {
        if (isOutside(from) || isOutside(first(forwarded))) {
            this.fromOutside = true;
        } else {
            this.fromInside = true;
        }
    }

    /** For the owner of the server. */
    public @NotNull String describe() {
        if (this.fromOutside) {
            return "It was opened from outside.";
        }
        return this.fromInside ? "So far only its own network has opened it."
                : "Nobody has opened it since the start. On a rented server, your host may have to give you a port for it.";
    }

    private static @Nullable InetAddress first(@Nullable String forwarded) {
        if (forwarded == null) {
            return null;
        }
        try {
            // Never a name, as looking that up would ask others
            return InetAddress.ofLiteral(forwarded.split(",", 2)[0].strip());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** Whether it is neither on this computer nor in its own network. */
    static boolean isOutside(@Nullable InetAddress address) {
        if (address == null || address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                || address.isAnyLocalAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        // Private networks that Java does not know as such: fc00::/7 and 100.64.0.0/10
        return bytes.length == 4 ? bytes[0] != 100 || (bytes[1] & 0xC0) != 64 : (bytes[0] & 0xFE) != 0xFC;
    }
}
