package bep.hax.util;

public final class BundlePreviewOrder {
    private BundlePreviewOrder() {
    }

    public static int selectedIndex(int index, int shown) {
        return index >= 0 && index < shown ? shown - 1 - index : -1;
    }
}
