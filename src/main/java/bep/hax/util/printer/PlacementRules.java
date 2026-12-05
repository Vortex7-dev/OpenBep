package bep.hax.util.printer;

public final class PlacementRules {
    private PlacementRules() {
    }

    public static boolean allowsLattice(int k, boolean sprinting, boolean slow) {
        return (!slow || (k & 1) == 0) && (!sprinting || Math.abs(k) <= 1);
    }

    static boolean sameCursorHalf(double packetY, double rayY) {
        return Double.isFinite(packetY)
            && Double.isFinite(rayY)
            && Math.abs(packetY - 0.5) > 1.0E-5
            && Math.abs(rayY - 0.5) > 1.0E-5
            && packetY > 0.5 == rayY > 0.5;
    }

    public static boolean materialReady(
        int expectedSlot, int serverSlot, int visibleSlot, boolean ownedAtSelection, boolean holding, boolean matches, int count
    ) {
        return expectedSlot >= 0
            && expectedSlot < 9
            && expectedSlot == serverSlot
            && matches
            && count > 0
            && (holding || !ownedAtSelection && expectedSlot == visibleSlot);
    }
}
