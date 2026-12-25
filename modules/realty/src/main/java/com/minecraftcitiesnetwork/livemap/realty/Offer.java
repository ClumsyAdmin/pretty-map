package com.minecraftcitiesnetwork.livemap.realty;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What somebody who wants a plot has to know. It never says whose the plot is. */
record Offer(boolean isRent, @NotNull String text) {

    /** Takes what Realty would write on the sign of a plot. Null when the plot cannot be bought. */
    static @Nullable Offer sale(@NotNull Map<String, String> sign) {
        if ("true".equals(sign.get("has_auction"))) {
            return new Offer(false, "**Up for auction**");
        }
        String price = sign.getOrDefault("price", "");
        return price.isEmpty() ? null : new Offer(false, "**For sale:** $" + withoutZeros(price));
    }

    static @NotNull Offer rent(double price, long seconds) {
        // To cents, as Realty rounds as well
        BigDecimal rounded = BigDecimal.valueOf(price).setScale(2, RoundingMode.HALF_EVEN);
        String amount = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(rounded);
        return new Offer(true, "**For rent:** $" + withoutZeros(amount) + " for " + time(Duration.ofSeconds(seconds)));
    }

    private static @NotNull String withoutZeros(@NotNull String amount) {
        return amount.endsWith(".00") ? amount.substring(0, amount.length() - 3) : amount;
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
