package bep.hax.util;

/**
 * One-shot override of the jump key state applied to the vanilla player input
 * (and therefore to the input packet). Used to reproduce the vanilla double
 * jump release/press sequence when a module starts gliding automatically.
 * null = pass the real keyboard state through.
 */
public final class InputJumpOverride {
    private static Boolean override;

    private InputJumpOverride() {
    }

    public static void set(Boolean value) {
        override = value;
    }

    public static Boolean get() {
        return override;
    }

    public static void clear() {
        override = null;
    }
}
