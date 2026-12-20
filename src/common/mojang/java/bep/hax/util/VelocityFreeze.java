package bep.hax.util;

public final class VelocityFreeze {
    private static volatile boolean active;

    private VelocityFreeze() {
    }

    public static void set(boolean value) {
        active = value;
    }

    public static boolean isActive() {
        return active;
    }
}
