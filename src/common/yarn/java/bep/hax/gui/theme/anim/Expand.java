package bep.hax.gui.theme.anim;

public final class Expand {
    public static final double STOCK_RATE = 14.0;
    public double p = -1.0;

    public Expand() {
    }

    public void prime(boolean expanded, boolean fromZero) {
        if (this.p < 0.0) {
            this.p = expanded && !fromZero ? 1.0 : 0.0;
        }
    }

    public boolean resting(boolean expanded) {
        return this.p == (expanded ? 1 : 0);
    }

    public void step(boolean expanded, double dt, double seconds) {
        this.prime(expanded, false);
        this.p = Ease.ramp(this.p, expanded ? 1.0 : 0.0, dt, seconds);
    }

    public static double drive(double eased, boolean expanded, double delta) {
        if (expanded) {
            return eased >= 1.0 ? 1.0 : eased - delta * 14.0;
        } else {
            return eased <= 0.0 ? 0.0 : eased + delta * 14.0;
        }
    }
}
