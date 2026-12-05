package bep.hax.gui.theme.layout;

public final class KeyMask {
    private KeyMask() {
    }

    public static boolean only(int mods, int mask, int lockMask) {
        int held = mods & ~lockMask;
        return (held & mask) != 0 && (held & ~mask) == 0;
    }
}
