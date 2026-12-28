package com.minecraftcitiesnetwork.prettymap.web;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Counts how often each visitor asks. Behind a web server on the same computer or network all of them come from its
 * address, so the one that it names counts as well. As anybody can write such a name, it is only believed from there, and
 * all that comes through one web server has a limit too.
 */
final class VisitorLimit {

    static final int ALLOWED = 100;
    static final int ALLOWED_THROUGH_ONE = 3000;
    static final int SECONDS = 10;
    /** Those who come when so many are counted already share one count, so nobody can fill the memory. */
    static final int MOST_VISITORS = 10_000;

    private static final int LONGEST_ADDRESS = 64;
    private static final Visitor OTHERS = new Visitor(-1, false);

    /** @param address its bytes. Of IPv6 only the first half, as everybody has the whole second half to choose from */
    private record Visitor(long address, boolean isWebServer) {
    }

    private final LongSupplier nanos;
    private final Map<Visitor, Integer> counts = new HashMap<>();
    private long since;

    /** @param nanos the time, as {@link System#nanoTime} tells it */
    VisitorLimit(@NotNull LongSupplier nanos) {
        this.nanos = nanos;
        this.since = nanos.getAsLong();
    }

    /**
     * Counts one question.
     *
     * @param from  who is at the other end of the connection, or null when nobody knows
     * @param named what the last X-Forwarded-For says, if there is any
     * @return 0, or for how many seconds the visitor has to wait
     */
    synchronized int count(@Nullable InetAddress from, @Nullable String named) {
        long passed = this.nanos.getAsLong() - this.since;
        if (passed >= TimeUnit.SECONDS.toNanos(SECONDS)) {
            this.counts.clear();
            this.since += passed;
            passed = 0;
        }
        boolean isAllowed;
        if (from == null || isNear(from)) {
            InetAddress visitor = read(named);
            // One visitor who asks too often must not use up what the web server has for all
            isAllowed = (visitor == null || take(new Visitor(numberOf(visitor), false), ALLOWED))
                    && take(new Visitor(from == null ? 0 : numberOf(from), true), ALLOWED_THROUGH_ONE);
        } else {
            isAllowed = take(new Visitor(numberOf(from), false), ALLOWED);
        }
        return isAllowed ? 0 : SECONDS - (int) TimeUnit.NANOSECONDS.toSeconds(passed);
    }

    private boolean take(@NotNull Visitor visitor, int allowed) {
        Visitor counted = this.counts.size() < MOST_VISITORS || this.counts.containsKey(visitor) ? visitor : OTHERS;
        int count = this.counts.getOrDefault(counted, 0);
        if (count >= allowed) {
            return false;
        }
        this.counts.put(counted, count + 1);
        return true;
    }

    /** Whether it is on this computer or in its own network, as a web server in front of the map is. */
    private static boolean isNear(@NotNull InetAddress address) {
        return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                || !(address instanceof Inet4Address) && (address.getAddress()[0] & 0xfe) == 0xfc;
    }

    private static long numberOf(@NotNull InetAddress address) {
        ByteBuffer bytes = ByteBuffer.wrap(address.getAddress());
        return address instanceof Inet4Address ? bytes.getInt() & 0xffffffffL : bytes.getLong();
    }

    /** The last address of the list, which the nearest web server wrote. Null when it is none. Never looks up a name. */
    private static @Nullable InetAddress read(@Nullable String named) {
        if (named == null) {
            return null;
        }
        String last = named.substring(named.lastIndexOf(',') + 1).strip();
        if (last.startsWith("[")) {
            last = last.replaceFirst("^\\[([^]]*)](?::\\d*)?$", "$1");
        } else if (last.indexOf(':') == last.lastIndexOf(':')) {
            last = last.replaceFirst(":\\d*$", "");
        }
        if (last.isEmpty() || last.length() > LONGEST_ADDRESS || last.indexOf('%') >= 0) {
            return null;
        }
        try {
            return InetAddress.ofLiteral(last);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
