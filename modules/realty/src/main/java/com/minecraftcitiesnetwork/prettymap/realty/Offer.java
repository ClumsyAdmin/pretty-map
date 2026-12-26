package com.minecraftcitiesnetwork.prettymap.realty;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What somebody who wants a plot has to know. It never says whose the plot is. */
record Offer(boolean isRent, @NotNull String text) {

    /** Null when the plot cannot be bought. */
    static @Nullable Offer sale(@Nullable Double price, boolean isAuction) {
        if (isAuction) {
            return new Offer(false, "**Up for auction**");
        }
        return price == null ? null : new Offer(false, "**For sale:** " + money(price));
    }

    static @NotNull Offer rent(double price, long seconds) {
        return new Offer(true, "**For rent:** " + money(price) + " for " + time(Duration.ofSeconds(seconds)));
    }

    private static @NotNull String money(double price) {
        // To cents, as Realty rounds as well
        BigDecimal rounded = BigDecimal.valueOf(price).setScale(2, RoundingMode.HALF_EVEN);
        String amount = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(rounded);
        return "$" + (amount.endsWith(".00") ? amount.substring(0, amount.length() - 3) : amount);
    }

    private static @NotNull String time(@NotNull Duration time) {
        if (time.toDays() > 0 && time.toHoursPart() == 0) {
            return count(time.toDays(), "day");
        }
        return time.toHours() > 0 ? count(time.toHours(), "hour") : count(Math.max(1, time.toMinutes()), "minute");
    }

    private static @NotNull String count(long number, @NotNull String word) {
        return number + " " + word + (number == 1 ? "" : "s");
    }
}
