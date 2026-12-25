package bep.hax.util.commands;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.TimeUnit;

/** Time formatting shared by the 2b2t API commands. */
public final class ApiTimeFormat {
    private ApiTimeFormat() {
    }

    /**
     * Compact playtime: {@code "0m"} for zero or less, {@code "3d 4h"} with days,
     * {@code "4h"} with hours, {@code "12m"} otherwise.
     */
    public static String formatPlaytime(long seconds) {
        if (seconds <= 0L) {
            return "0m";
        }

        long days = TimeUnit.SECONDS.toDays(seconds);
        long hours = TimeUnit.SECONDS.toHours(seconds) % 24L;
        if (days > 0L) {
            return days + "d " + hours + "h";
        }

        return hours > 0L ? hours + "h" : TimeUnit.SECONDS.toMinutes(seconds) + "m";
    }

    /**
     * Formats an ISO-8601 timestamp in the local zone with {@code formatter}. A missing or
     * unparseable timestamp reads {@code "??:??"}.
     */
    public static String formatTime(String iso, DateTimeFormatter formatter) {
        if (iso == null) {
            return "??:??";
        }

        try {
            return Instant.parse(iso).atZone(ZoneId.systemDefault()).format(formatter);
        } catch (Exception ignored) {
            return "??:??";
        }
    }
}
