package bep.hax.modules.chesttracker;

final class ChestTrackerOpenState {
    private int settledTicks;
    private int aimedTicks;

    ChestTrackerOpenState() {
    }

    boolean settle(boolean clean) {
        if (!clean) {
            this.reset();
            return false;
        } else {
            return ++this.settledTicks >= 2;
        }
    }

    boolean aim(boolean cameraAndSentRayHit) {
        if (this.settledTicks >= 2 && cameraAndSentRayHit) {
            return this.aimedTicks++ >= 1;
        } else {
            this.aimedTicks = 0;
            return false;
        }
    }

    void reset() {
        this.settledTicks = 0;
        this.aimedTicks = 0;
    }

    static double cubeDistance(double eyeX, double eyeY, double eyeZ, int x, int y, int z) {
        double dx = Math.max(Math.max(x - eyeX, 0.0), eyeX - (x + 1));
        double dy = Math.max(Math.max(y - eyeY, 0.0), eyeY - (y + 1));
        double dz = Math.max(Math.max(z - eyeZ, 0.0), eyeZ - (z + 1));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    static double reach(double configured, double attribute) {
        return Double.isFinite(configured) && Double.isFinite(attribute) ? Math.max(0.0, Math.min(configured, attribute)) : 0.0;
    }
}
