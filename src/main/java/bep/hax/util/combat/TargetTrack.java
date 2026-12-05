package bep.hax.util.combat;

public final class TargetTrack {
    static final int WINDOW = 6;
    static final int STILL_TICKS = 3;
    static final double TELEPORT = 8.0;
    static final double MAX_SPEED = 4.0;
    static final double DRAWN_LAG = 2.0;
    private static final int CAPACITY = 16;
    private final int[] ticks = new int[16];
    private final double[] xs = new double[16];
    private final double[] ys = new double[16];
    private final double[] zs = new double[16];
    private int size;
    private int newest = -1;
    private int entityId = -1;
    private int lastSampleTick;
    private double vx;
    private double vy;
    private double vz;
    private double fitLag;
    private boolean fitted;
    private double stepSumX;
    private double stepSumY;
    private double stepSumZ;
    private int steps;
    private boolean jumped;
    private TargetTrack.Motion motion = TargetTrack.Motion.GROUND;

    public TargetTrack() {
    }

    public void reset() {
        this.size = 0;
        this.newest = -1;
        this.entityId = -1;
        this.vx = this.vy = this.vz = 0.0;
        this.fitLag = 0.0;
        this.fitted = false;
        this.stepSumX = this.stepSumY = this.stepSumZ = 0.0;
        this.steps = 0;
        this.jumped = false;
        this.motion = TargetTrack.Motion.GROUND;
    }

    public void observe(
        int entityId, int tick, double sx, double sy, double sz, double fallbackX, double fallbackY, double fallbackZ, TargetTrack.Motion motion
    ) {
        if (entityId != this.entityId) {
            this.reset();
            this.entityId = entityId;
        }

        this.motion = motion;
        if (this.size > 0) {
            double dx = sx - this.xs[this.newest];
            double dy = sy - this.ys[this.newest];
            double dz = sz - this.zs[this.newest];
            double moved = dx * dx + dy * dy + dz * dz;
            if (moved > 64.0) {
                this.size = 0;
                this.newest = -1;
                this.jumped = true;
                this.record(tick, sx, sy, sz);
            } else if (moved > 1.0E-12 || tick - this.lastSampleTick >= 3) {
                this.record(tick, sx, sy, sz);
            }
        } else {
            this.record(tick, sx, sy, sz);
        }

        this.stepSumX += fallbackX;
        this.stepSumY += fallbackY;
        this.stepSumZ += fallbackZ;
        this.steps++;
        this.fit(tick);
        if (!this.fitted) {
            this.vx = this.jumped ? 0.0 : this.stepSumX / this.steps;
            this.vy = this.jumped ? 0.0 : this.stepSumY / this.steps;
            this.vz = this.jumped ? 0.0 : this.stepSumZ / this.steps;
            this.fitLag = 2.0;
        }

        double speed = Math.sqrt(this.vx * this.vx + this.vy * this.vy + this.vz * this.vz);
        if (speed > 4.0) {
            double scale = 4.0 / speed;
            this.vx *= scale;
            this.vy *= scale;
            this.vz *= scale;
        }
    }

    private void record(int tick, double x, double y, double z) {
        this.newest = (this.newest + 1) % 16;
        this.ticks[this.newest] = tick;
        this.xs[this.newest] = x;
        this.ys[this.newest] = y;
        this.zs[this.newest] = z;
        if (this.size < 16) {
            this.size++;
        }

        this.lastSampleTick = tick;
    }

    private void fit(int tick) {
        this.fitted = false;
        int n = 0;
        double sumT = 0.0;
        double sumX = 0.0;
        double sumY = 0.0;
        double sumZ = 0.0;
        int minT = Integer.MAX_VALUE;
        int maxT = Integer.MIN_VALUE;

        for (int i = 0; i < this.size; i++) {
            int index = (this.newest - i + 16) % 16;
            if (tick - this.ticks[index] > 6) {
                break;
            }

            n++;
            sumT += this.ticks[index];
            sumX += this.xs[index];
            sumY += this.ys[index];
            sumZ += this.zs[index];
            minT = Math.min(minT, this.ticks[index]);
            maxT = Math.max(maxT, this.ticks[index]);
        }

        if (n >= 2 && maxT - minT >= 2) {
            double meanT = sumT / n;
            double meanX = sumX / n;
            double meanY = sumY / n;
            double meanZ = sumZ / n;
            double tt = 0.0;
            double tx = 0.0;
            double ty = 0.0;
            double tz = 0.0;

            for (int i = 0; i < n; i++) {
                int index = (this.newest - i + 16) % 16;
                double t = this.ticks[index] - meanT;
                tt += t * t;
                tx += t * (this.xs[index] - meanX);
                ty += t * (this.ys[index] - meanY);
                tz += t * (this.zs[index] - meanZ);
            }

            this.vx = tx / tt;
            this.vy = ty / tt;
            this.vz = tz / tt;
            this.fitLag = this.ticks[this.newest] - meanT;
            this.fitted = true;
        }
    }

    public TargetTrack.Motion motion() {
        return this.motion;
    }

    public double speed() {
        return Math.sqrt(this.vx * this.vx + this.vy * this.vy + this.vz * this.vz);
    }

    public DivePlanner.Box[] predict(DivePlanner.Box now, int horizon, double gravity, double groundY, float yaw, float pitch, int rocketTicks) {
        DivePlanner.Box[] out = new DivePlanner.Box[horizon + 1];
        out[0] = now;
        TargetTrack.Motion m = this.motion;
        double[] v = new double[]{this.vx, m == TargetTrack.Motion.AIR ? this.vy - gravity * (this.fitLag - 2.0) : this.vy, this.vz};
        double[] look = DivePlanner.look(yaw, pitch);
        double dx = 0.0;
        double dy = 0.0;
        double dz = 0.0;

        for (int k = 1; k <= horizon; k++) {
            switch (m) {
                case GROUND:
                    dx += v[0];
                    dz += v[2];
                    break;
                case AIR:
                    dx += v[0];
                    dy += v[1];
                    dz += v[2];
                    v[1] = (v[1] - gravity) * 0.98;
                    break;
                case GLIDE:
                    if (k <= rocketTicks) {
                        DivePlanner.rocket(v, look);
                    }

                    DivePlanner.glide(v, look, pitch, gravity);
                    dx += v[0];
                    dy += v[1];
                    dz += v[2];
                    break;
                case OTHER:
                    dx += v[0];
                    dy += v[1];
                    dz += v[2];
            }

            if ((m == TargetTrack.Motion.AIR || m == TargetTrack.Motion.GLIDE) && now.minY() + dy <= groundY) {
                dy = groundY - now.minY();
                v[1] = 0.0;
                m = TargetTrack.Motion.GROUND;
            }

            out[k] = now.move(dx, dy, dz);
        }

        return out;
    }

    public static double deviation(TargetTrack.Motion motion, boolean rocket, int ticks) {
        double accel = switch (motion) {
            case GROUND -> 0.13;
            case AIR -> 0.03;
            case GLIDE -> rocket ? 0.4 : 0.1;
            case OTHER -> 0.1;
        };
        return Math.clamp(0.5 * accel * ticks * ticks, 0.25, 1.5);
    }

    public static enum Motion {
        GROUND,
        AIR,
        GLIDE,
        OTHER;

        private Motion() {
        }
    }
}
