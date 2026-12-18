package bep.hax.util;

public final class ScreenFade {
    // Depth counter, not a flag: a nested screen render must not end the outer capture,
    // and a RETURN inject without a matching HEAD must not leave the state stuck.
    private static int depth;
    private static float alpha = 1.0F;

    private ScreenFade() {
    }

    public static void begin(float fadeAlpha) {
        alpha = fadeAlpha;
        depth++;
    }

    public static void end() {
        if (depth > 0) {
            depth--;
        }
    }

    public static boolean capturing() {
        return depth > 0;
    }

    public static float alpha() {
        return alpha;
    }
}
