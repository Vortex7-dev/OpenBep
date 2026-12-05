package bep.hax.gui.theme.anim;

public final class Spring {
    public double x;
    public double v;
    private final double restEpsilon;

    public Spring(double restEpsilon) {
        this.restEpsilon = restEpsilon;
    }

    public void set(double x) {
        this.x = x;
        this.v = 0.0;
    }

    public double step(double target, double dt, double response, double zeta) {
        double x0 = this.x - target;
        if (response > 0.0 && dt != Double.POSITIVE_INFINITY && (!(Math.abs(x0) < this.restEpsilon) || !(Math.abs(this.v) < 4.0 * this.restEpsilon))) {
            if (!(dt > 0.0)) {
                return this.x;
            } else {
                double w = (Math.PI * 2) / response;
                double under = 1.0 - zeta * zeta;
                double v0 = this.v;
                if (under > 1.0E-9) {
                    double wd = w * Math.sqrt(under);
                    double s = zeta * w;
                    double e = Math.exp(-s * dt);
                    double cos = Math.cos(wd * dt);
                    double sin = Math.sin(wd * dt);
                    this.x = target + e * (x0 * cos + (v0 + s * x0) / wd * sin);
                    this.v = e * (v0 * cos - (s * v0 + w * w * x0) / wd * sin);
                } else {
                    double e = Math.exp(-w * dt);
                    double b = v0 + w * x0;
                    this.x = target + e * (x0 + b * dt);
                    this.v = e * (v0 - w * b * dt);
                }

                return this.x;
            }
        } else {
            this.x = target;
            this.v = 0.0;
            return this.x;
        }
    }
}
