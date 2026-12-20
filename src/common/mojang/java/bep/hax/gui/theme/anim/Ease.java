package bep.hax.gui.theme.anim;

public final class Ease {
    private static final double SETTLED = 0.001;
    private static final double SOLVED = 1.0E-7;

    private Ease() {
    }

    public static double apply(Ease.Curve curve, double t) {
        if (!(t > 0.0)) {
            return 0.0;
        } else if (t >= 1.0) {
            return 1.0;
        } else {
            double u = 1.0 - t;

            return switch (curve) {
                case Linear -> t;
                case CubicOut -> 1.0 - u * u * u;
                case QuartOut -> 1.0 - u * u * u * u;
                case QuintOut -> 1.0 - u * u * u * u * u;
                case CubicInOut -> t < 0.5 ? 4.0 * t * t * t : 1.0 - 4.0 * u * u * u;
                case ExpoOut -> 1.0 - Math.pow(2.0, -10.0 * t);
                case Standard -> bezier(0.4, 0.0, 0.2, 1.0, t);
            };
        }
    }

    public static double bezier(double x1, double y1, double x2, double y2, double t) {
        if (!(t > 0.0)) {
            return 0.0;
        } else if (t >= 1.0) {
            return 1.0;
        } else {
            double s = t;

            for (int i = 0; i < 5; i++) {
                double slope = slope(x1, x2, s);
                if (Math.abs(slope) < 1.0E-9) {
                    break;
                }

                s = clamp(s - (cubic(x1, x2, s) - t) / slope);
            }

            if (Math.abs(cubic(x1, x2, s) - t) > 1.0E-7) {
                double lo = 0.0;
                double hi = 1.0;

                for (int i = 0; i < 40; i++) {
                    s = (lo + hi) / 2.0;
                    if (cubic(x1, x2, s) < t) {
                        lo = s;
                    } else {
                        hi = s;
                    }
                }
            }

            return cubic(y1, y2, s);
        }
    }

    public static double approach(double value, double target, double dt, double tau) {
        if (value == target) {
            return value;
        } else if (!(tau > 0.0) || dt == Double.POSITIVE_INFINITY) {
            return target;
        } else if (!(dt > 0.0)) {
            return value;
        } else {
            double next = value + (target - value) * (1.0 - Math.exp(-dt / tau));
            return Math.abs(target - next) < 0.001 ? target : next;
        }
    }

    public static double ramp(double value, double target, double dt, double seconds) {
        if (value == target) {
            return value;
        } else if (!(seconds > 0.0) || dt == Double.POSITIVE_INFINITY) {
            return target;
        } else if (!(dt > 0.0)) {
            return value;
        } else {
            double step = dt / seconds;
            return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
        }
    }

    public static double stagger(double u, double cap) {
        return clamp(u) * cap;
    }

    private static double clamp(double v) {
        return v > 0.0 ? Math.min(v, 1.0) : 0.0;
    }

    private static double cubic(double p1, double p2, double s) {
        double u = 1.0 - s;
        return 3.0 * u * u * s * p1 + 3.0 * u * s * s * p2 + s * s * s;
    }

    private static double slope(double p1, double p2, double s) {
        double u = 1.0 - s;
        return 3.0 * u * u * p1 + 6.0 * u * s * (p2 - p1) + 3.0 * s * s * (1.0 - p2);
    }

    public static enum Curve {
        Linear,
        CubicOut,
        QuartOut,
        QuintOut,
        CubicInOut,
        ExpoOut,
        Standard;

        private Curve() {
        }
    }
}
