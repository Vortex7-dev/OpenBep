package bep.hax.util;

import bep.hax.config.BepSettings;

public final class TickPacer {
    private static final int MAX_TICKS = 3;
    private static final long WINDOW_NANOS = 60000000L;
    private static final long ARM_NANOS = 10000000000L;
    private static final long[] recent = new long[3];
    private static int head;
    private static long armedUntil = System.nanoTime();
    private static int deferred;
    private static int carried;
    private static int clientTicks;

    private TickPacer() {
    }

    public static void arm() {
        armedUntil = System.nanoTime() + 10000000000L;
    }

    public static boolean isArmed() {
        return BepSettings.catchUpPacing() && System.nanoTime() - armedUntil < 0L;
    }

    public static void onTick() {
        clientTicks++;
        recent[head] = System.nanoTime();
        head = (head + 1) % 3;
    }

    public static int clientTick() {
        return clientTicks;
    }

    public static int allow(int wanted) {
        if (wanted > 0 && isArmed()) {
            long now = System.nanoTime();
            int inWindow = 0;

            for (long t : recent) {
                if (t != 0L && now - t < 60000000L) {
                    inWindow++;
                }
            }

            int allowed = Math.max(0, Math.min(wanted, 3 - inWindow));
            deferred = deferred + Math.max(0, wanted - Math.max(allowed, carried));
            carried = wanted - allowed;
            return allowed;
        } else {
            carried = 0;
            return wanted;
        }
    }

    public static int takeDeferred() {
        int d = deferred;
        deferred = 0;
        return d;
    }
}
