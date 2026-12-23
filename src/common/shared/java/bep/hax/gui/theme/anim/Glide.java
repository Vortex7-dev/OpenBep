package bep.hax.gui.theme.anim;

public final class Glide {
    private static final double REST = 0.25;
    public boolean placed;
    private final Spring low = new Spring(0.25);
    private final Spring high = new Spring(0.25);
    private double targetA;
    private double targetB;
    private boolean forward;

    public Glide() {
    }

    public void to(double a, double b, double dt, double lead, double trail, double zeta) {
        if (this.placed && lead > 0.0 && dt != Double.POSITIVE_INFINITY) {
            if (a != this.targetA || b != this.targetB) {
                this.forward = a + b >= this.low.x + this.high.x;
                this.targetA = a;
                this.targetB = b;
            }

            this.low.step(a, dt, this.forward ? trail : lead, zeta);
            this.high.step(b, dt, this.forward ? lead : trail, zeta);
        } else {
            this.low.set(a);
            this.high.set(b);
            this.targetA = a;
            this.targetB = b;
            this.placed = true;
        }
    }

    public double a() {
        return this.low.x;
    }

    public double b() {
        return this.high.x;
    }

    public void reset() {
        this.placed = false;
    }
}
