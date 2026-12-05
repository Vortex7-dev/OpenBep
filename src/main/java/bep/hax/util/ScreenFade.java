package bep.hax.util;

public final class ScreenFade {
    private static boolean capturing;
    private static float alpha = 1.0F;

    private ScreenFade() {
    }

    public static void begin(float fadeAlpha) {
        alpha = fadeAlpha;
        capturing = true;
    }

    public static void end() {
        capturing = false;
    }

    public static boolean capturing() {
        return capturing;
    }

    public static float alpha() {
        return alpha;
    }
}
