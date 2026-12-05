package bep.hax.util.combat;

public final class MaceSmash {
    public static final double SMASH_FALL = 1.5;
    public static final double GLIDE_FALL_CAP = 1.0;
    public static final double GLIDE_CAP_SPEED = -0.5;
    public static final double MACE_ATTACK_SPEED = 0.6;
    private static final int NEVER = 400;

    private MaceSmash() {
    }

    public static boolean smashes(double serverFall, boolean serverGliding) {
        return !serverGliding && serverFall > 1.5;
    }

    public static double bonusDamage(double fall) {
        if (fall <= 0.0) {
            return 0.0;
        } else if (fall <= 3.0) {
            return 4.0 * fall;
        } else {
            return fall <= 8.0 ? 12.0 + 2.0 * (fall - 3.0) : 22.0 + (fall - 8.0);
        }
    }

    public static int critChargeTicks(double attackSpeed) {
        double delay = 20.0 / Math.max(attackSpeed, 0.05);
        return Math.max(0, (int)Math.floor(0.9 * delay - 0.5) + 1);
    }

    public static int ticksToImpact(double distance, double closingSpeed) {
        if (distance <= 0.0) {
            return 0;
        } else {
            return closingSpeed <= 0.05 ? 400 : (int)Math.ceil(distance / closingSpeed);
        }
    }

    public static final class FallLedger {
        private boolean positioned;
        private double lastY;
        private double fall;

        public FallLedger() {
        }

        public void move(double y, boolean onGround, boolean serverGliding, double velocityY) {
            if (this.positioned) {
                double dy = y - this.lastY;
                if (onGround || dy > 0.0) {
                    this.fall = 0.0;
                } else if (dy < 0.0) {
                    this.fall -= dy;
                }

                if (serverGliding && velocityY > -0.5 && this.fall > 1.0) {
                    this.fall = 1.0;
                }
            }

            this.lastY = y;
            this.positioned = true;
        }

        public void reset() {
            this.positioned = false;
            this.fall = 0.0;
        }

        public double distance() {
            return this.fall;
        }
    }
}
