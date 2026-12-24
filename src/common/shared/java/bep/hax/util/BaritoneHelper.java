package bep.hax.util;

import baritone.api.BaritoneAPI;

public class BaritoneHelper {
    private static Boolean available;
    private static Boolean elytraProcess;

    public BaritoneHelper() {
    }

    /** The primary Baritone's custom-goal process, or null when Baritone is absent. */
    public static baritone.api.process.ICustomGoalProcess goalProcess() {
        return isAvailable() ? BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess() : null;
    }

    public static boolean isAvailable() {
        if (available == null) {
            try {
                Class.forName("baritone.api.BaritoneAPI");
                available = true;
            } catch (ClassNotFoundException ignored) {
                available = false;
            }
        }

        return available;
    }

    public static void runCommand(String command) {
        if (isAvailable()) {
            BaritoneAPI.getProvider().getPrimaryBaritone().getCommandManager().execute(command);
        }
    }

    public static boolean hasElytraProcess() {
        if (elytraProcess == null) {
            if (!isAvailable()) {
                elytraProcess = false;
            } else {
                try {
                    Class.forName("baritone.api.IBaritone").getMethod("getElytraProcess");
                    elytraProcess = true;
                } catch (Exception ignored) {
                    elytraProcess = false;
                }
            }
        }

        return elytraProcess;
    }
}
