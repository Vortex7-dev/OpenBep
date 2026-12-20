package bep.hax.util;

public final class HighwayCentering {
    private static final double POSITION_TOLERANCE = 0.08;
    private static final double DRIFT_TOLERANCE = 0.025;

    private HighwayCentering() {
    }

    public static HighwayCentering.Keys steer(
        int dx, int dz, double x, double z, double vx, double vz, double laneX, double laneZ, float yaw, boolean advancing
    ) {
        double length = Math.hypot(dx, dz);
        double error = ((x - laneX) * dz - (z - laneZ) * dx) / length;
        double drift = (vx * dz - vz * dx) / length;
        if (Math.abs(error) <= 0.08 && Math.abs(drift) <= 0.025) {
            return null;
        } else {
            double correction = -Math.signum(error + drift * 2.0);
            double worldX = ((advancing ? dx : 0) + correction * dz) / length;
            double worldZ = ((advancing ? dz : 0) - correction * dx) / length;
            double radians = Math.toRadians(yaw);
            double sideways = worldX * Math.cos(radians) + worldZ * Math.sin(radians);
            double forward = worldZ * Math.cos(radians) - worldX * Math.sin(radians);
            if (Math.hypot(sideways, forward) < 1.0E-6) {
                return new HighwayCentering.Keys(0, 0);
            } else {
                double angle = Math.atan2(sideways, forward);
                int octant = Math.floorMod((int)Math.round(angle / (Math.PI / 4)), 8);

                return switch (octant) {
                    case 0 -> new HighwayCentering.Keys(1, 0);
                    case 1 -> new HighwayCentering.Keys(1, 1);
                    case 2 -> new HighwayCentering.Keys(0, 1);
                    case 3 -> new HighwayCentering.Keys(-1, 1);
                    case 4 -> new HighwayCentering.Keys(-1, 0);
                    case 5 -> new HighwayCentering.Keys(-1, -1);
                    case 6 -> new HighwayCentering.Keys(0, -1);
                    default -> new HighwayCentering.Keys(1, -1);
                };
            }
        }
    }

    public record Keys(int forward, int sideways) {
    }
}
