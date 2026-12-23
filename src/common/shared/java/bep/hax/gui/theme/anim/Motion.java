package bep.hax.gui.theme.anim;

public final class Motion {
    private static final double GAP = 0.25;
    private static final double MAX_STEP = 0.05;
    private boolean running;
    private boolean slow;
    private long last;
    private double fadeDt;
    private double moveDt;
    private double wallDt;
    private double now;
    private long frameId;
    private boolean lowDetail;

    public Motion() {
    }

    public void frame(long nanos, Motion.Mode mode, double speed, boolean windowActive, boolean lowPower) {
        double wall = this.running ? (nanos - this.last) / 1.0E9 : 0.0;
        this.running = true;
        this.last = nanos;
        double step = !(wall > 0.0) || !(wall <= 0.25) && !this.slow ? 0.0 : Math.min(wall, 0.05);
        this.slow = wall > 0.25;
        boolean low = lowPower && !windowActive;
        boolean valid = speed > 0.0 && speed != Double.POSITIVE_INFINITY;
        boolean snap = mode == Motion.Mode.Off || low || !valid;
        double scaled = valid ? step * speed : step;
        this.fadeDt = snap ? Double.POSITIVE_INFINITY : scaled;
        this.moveDt = !snap && mode != Motion.Mode.Reduced ? scaled : Double.POSITIVE_INFINITY;
        this.wallDt = step;
        this.now += scaled;
        this.frameId++;
        this.lowDetail = low;
    }

    public double fadeDt() {
        return this.fadeDt;
    }

    public double moveDt() {
        return this.moveDt;
    }

    public double wallDt() {
        return this.wallDt;
    }

    public double now() {
        return this.now;
    }

    public long frameId() {
        return this.frameId;
    }

    public boolean lowDetail() {
        return this.lowDetail;
    }

    public double fade(double start, double delay, double seconds) {
        return this.progress(this.fadeDt, start + delay, seconds);
    }

    public double travel(double start, double delay, double seconds) {
        return this.progress(this.moveDt, start + delay, seconds);
    }

    private double progress(double dt, double from, double seconds) {
        if (dt != Double.POSITIVE_INFINITY && seconds > 0.0) {
            double t = (this.now - from) / seconds;
            return t > 0.0 ? Math.min(t, 1.0) : 0.0;
        } else {
            return 1.0;
        }
    }

    public static enum Mode {
        Full,
        Reduced,
        Off;

        private Mode() {
        }
    }
}
