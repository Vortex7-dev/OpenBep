package bep.hax.modules;

import net.minecraft.util.math.MathHelper;

final class ScaffoldPlacementRules {
    private ScaffoldPlacementRules() {
    }

    static int tickBudget(int requested, int remaining) {
        return Math.max(0, Math.min(requested, remaining));
    }

    static double reach(double requested, double attribute) {
        return Double.isFinite(requested) && Double.isFinite(attribute) ? Math.max(0.0, Math.min(requested, attribute)) : 0.0;
    }

    static boolean sameLook(float yaw, float pitch, float sentYaw, float sentPitch) {
        return Float.isFinite(yaw)
            && Float.isFinite(pitch)
            && Float.isFinite(sentYaw)
            && pitch == sentPitch
            && MathHelper.wrapDegrees(yaw) == MathHelper.wrapDegrees(sentYaw);
    }

    static boolean suppressesBlockUse(boolean secondaryUse, boolean mainEmpty, boolean offhandEmpty) {
        return secondaryUse && (!mainEmpty || !offhandEmpty);
    }

    static boolean anchorMaySetSpawn(int charges, boolean mainFuel, boolean offhandFuel) {
        return charges > 0 && (charges >= 4 || !mainFuel && !offhandFuel);
    }

    static boolean ignitionGeometry(double eyeY, double supportTop, double distanceSquared, double reach) {
        return Double.isFinite(eyeY)
            && Double.isFinite(supportTop)
            && Double.isFinite(distanceSquared)
            && Double.isFinite(reach)
            && reach > 0.0
            && distanceSquared >= 0.0
            && eyeY > supportTop
            && distanceSquared <= reach * reach;
    }
}
