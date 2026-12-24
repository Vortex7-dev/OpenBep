package bep.hax.util;

import baritone.api.BaritoneAPI;

// Baritone state shared by the flight modules that sync with its elytra process. The presence check
// guards the BaritoneAPI reference so the class still loads when Baritone is not installed.
public final class BaritoneFlight {
    private static final boolean PRESENT = present();

    private BaritoneFlight() {
    }

    private static boolean present() {
        try {
            Class.forName("baritone.api.BaritoneAPI");
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Whether Baritone's elytra process is active; false when Baritone is absent or has none. */
    public static boolean isFlying() {
        if (!PRESENT) {
            return false;
        } else {
            try {
                return BaritoneAPI.getProvider().getPrimaryBaritone().getElytraProcess().isActive();
            } catch (Throwable ignored) {
                return false;
            }
        }
    }
}
