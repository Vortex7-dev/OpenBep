package bep.hax.util;

public final class GhostLanding {
    private static final double GRAVITY = 0.08;
    private static final double DRAG = 0.98;
    private static final double REACHED = 0.001;
    private static final double UNDER = -1.0E-4;

    private GhostLanding() {
    }

    public static double maxFall(double vy) {
        return (vy - 0.08) * 0.98;
    }

    public static GhostLanding.Phase phase(double height, double vy) {
        if (height < -1.0E-4) {
            return GhostLanding.Phase.FREE;
        } else {
            double d1 = maxFall(vy);
            double d2 = maxFall(d1);
            double d3 = maxFall(d2);
            if (height + d1 <= 0.001) {
                return GhostLanding.Phase.NOW;
            } else if (height + d1 + d2 <= 0.001) {
                return GhostLanding.Phase.AHEAD;
            } else {
                return height + d1 + d2 + d3 <= 0.001 ? GhostLanding.Phase.AIM : GhostLanding.Phase.FREE;
            }
        }
    }

    public static enum Phase {
        FREE,
        AIM,
        AHEAD,
        NOW;

        private Phase() {
        }
    }
}
