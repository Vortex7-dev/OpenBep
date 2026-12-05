package bep.hax.util.combat;

public final class DivePlanner {
    static final float MIN_PITCH = -20.0F;
    static final float MAX_PITCH = 89.0F;
    static final float PITCH_STEP = 2.0F;
    public static final double REACH_MARGIN = 0.05;
    static final double WINDOW_WEIGHT = 0.35;
    static final int WINDOW_CAP = 4;
    private static final double[] AIM_DEPTHS = new double[]{0.5, 0.25, 0.05};
    static final float[] PITCHES = pitches();

    private DivePlanner() {
    }

    private static float[] pitches() {
        int n = 55;
        float[] out = new float[n + 1];

        for (int i = 0; i < n; i++) {
            out[i] = -20.0F + i * 2.0F;
        }

        out[n] = 89.0F;
        return out;
    }

    public static DivePlanner.Plan plan(DivePlanner.PlayerInput in) {
        float bestPitch = 0.0F;
        DivePlanner.Outcome best = null;

        for (float pitch : PITCHES) {
            DivePlanner.Outcome outcome = simulate(in, pitch);
            if (best == null || better(outcome, best)) {
                best = outcome;
                bestPitch = pitch;
            }
        }

        DivePlanner.Box next = trackAt(in, 1);
        float yaw = yawTo(in.x, in.z, next.centerX(), next.centerZ(), in.vx, in.vz);
        return new DivePlanner.Plan(yaw, bestPitch, best.firstInReach, best.closest, best.window);
    }

    private static boolean better(DivePlanner.Outcome outcome, DivePlanner.Outcome best) {
        if (outcome.valid() != best.valid()) {
            return outcome.valid();
        } else if (!outcome.valid()) {
            return outcome.closest < best.closest - 1.0E-6;
        } else {
            double a = score(outcome);
            double b = score(best);
            return Math.abs(a - b) > 1.0E-6 ? a < b : outcome.firstInReach < best.firstInReach;
        }
    }

    static double score(DivePlanner.Outcome outcome) {
        return outcome.closest - 0.35 * (Math.min(outcome.window, 4) - 1);
    }

    static DivePlanner.Outcome simulate(DivePlanner.PlayerInput in, float pitchDeg) {
        double px = in.x;
        double py = in.y;
        double pz = in.z;
        double[] v = new double[]{in.vx, in.vy, in.vz};
        double fall = in.fall;
        int from = Math.max(1, in.strikeFrom);
        double closest = Double.MAX_VALUE;
        double anyClosest = Double.MAX_VALUE;
        int first = -1;
        int window = 0;
        boolean open = false;

        for (int k = 1; k <= in.horizon; k++) {
            double lastY = py;
            boolean gliding = k <= in.glideTicks;
            if (gliding) {
                DivePlanner.Box aim = trackAt(in, k);
                float yaw = yawTo(px, pz, aim.centerX(), aim.centerZ(), v[0], v[2]);
                double[] look = look(yaw, pitchDeg);
                if (k <= in.rocketTicks) {
                    rocket(v, look);
                }

                glide(v, look, pitchDeg, effectiveGravity(in, v[1]));
                px += v[0];
                py += v[1];
                pz += v[2];
            } else {
                px += v[0];
                py += v[1];
                pz += v[2];
                fall(v, effectiveGravity(in, v[1]));
            }

            if (py < in.groundY) {
                return outcome(first, closest, anyClosest, window, k);
            }

            double dy = py - lastY;
            if (dy > 0.0) {
                fall = 0.0;
            } else {
                fall -= dy;
            }

            if (k - 1 < in.serverDownTick && v[1] > -0.5 && fall > 1.0) {
                fall = 1.0;
            }

            if (k >= from) {
                double d = closestEye(trackAt(in, k), px, py, pz, in.eyeHeights);
                anyClosest = Math.min(anyClosest, d);
                if (d <= in.reach - 0.05 && fall >= in.minFall) {
                    if (first < 0) {
                        first = k;
                        open = true;
                    }

                    if (open) {
                        window++;
                    }

                    closest = Math.min(closest, d);
                } else {
                    open = false;
                }
            }
        }

        return outcome(first, closest, anyClosest, window, -1);
    }

    private static DivePlanner.Outcome outcome(int first, double closest, double anyClosest, int window, int crashTick) {
        return new DivePlanner.Outcome(first, first > 0 ? closest : anyClosest, window, crashTick);
    }

    public static DivePlanner.Box trackAt(DivePlanner.PlayerInput in, int k) {
        return in.track[Math.min(k, in.track.length - 1)];
    }

    public static double[] nextPosition(DivePlanner.PlayerInput in, float yaw, float pitch) {
        double[] v = new double[]{in.vx, in.vy, in.vz};
        if (in.glideTicks >= 1) {
            double[] look = look(yaw, pitch);
            if (in.rocketTicks >= 1) {
                rocket(v, look);
            }

            glide(v, look, pitch, effectiveGravity(in, v[1]));
        }

        return new double[]{in.x + v[0], in.y + v[1], in.z + v[2]};
    }

    public static float[] preAim(DivePlanner.PlayerInput in, float yaw, float pitch) {
        DivePlanner.Box box = trackAt(in, 1);
        float[] look = new float[]{yaw, pitch};

        for (int i = 0; i < 3; i++) {
            double[] p = nextPosition(in, look[0], look[1]);
            float[] aim = aimInto(box, p[0], p[1], p[2], in.eyeHeights, in.reach);
            if (aim == null) {
                return null;
            }

            look = aim;
        }

        double[] p = nextPosition(in, look[0], look[1]);
        return rayHits(box, p[0], p[1], p[2], look[0], look[1], in.reach, in.eyeHeights) ? look : null;
    }

    public static float[] aimInto(DivePlanner.Box box, double feetX, double feetY, double feetZ, double[] eyeHeights, double reach) {
        double eyeY = feetY + eyeHeights[0];
        double bestDistance = Double.MAX_VALUE;

        for (double h : eyeHeights) {
            double d = box.distanceTo(feetX, feetY + h, feetZ);
            if (d < bestDistance) {
                bestDistance = d;
                eyeY = feetY + h;
            }
        }

        if (bestDistance > reach) {
            return null;
        } else {
            double cx = Math.clamp(feetX, box.minX, box.maxX);
            double cy = Math.clamp(eyeY, box.minY, box.maxY);
            double cz = Math.clamp(feetZ, box.minZ, box.maxZ);
            float[] fallback = null;

            for (double depth : AIM_DEPTHS) {
                double tx = cx + (box.centerX() - cx) * depth;
                double ty = cy + (box.aimY() - cy) * depth;
                double tz = cz + (box.centerZ() - cz) * depth;
                float[] look = lookAt(feetX, eyeY, feetZ, tx, ty, tz);
                if (look != null) {
                    double entry = rayEntry(box, feetX, eyeY, feetZ, look[0], look[1]);
                    if (entry >= 0.0 && entry <= reach) {
                        return look;
                    }

                    if (fallback == null) {
                        fallback = look;
                    }
                }
            }

            return fallback;
        }
    }

    public static boolean rayHits(DivePlanner.Box box, double feetX, double feetY, double feetZ, float yaw, float pitch, double reach, double[] eyeHeights) {
        for (double h : eyeHeights) {
            double entry = rayEntry(box, feetX, feetY + h, feetZ, yaw, pitch);
            if (entry >= 0.0 && entry <= reach) {
                return true;
            }
        }

        return false;
    }

    static double rayEntry(DivePlanner.Box box, double ex, double ey, double ez, float yaw, float pitch) {
        if (box.contains(ex, ey, ez)) {
            return 0.0;
        } else {
            double[] d = look(yaw, pitch);
            double near = 0.0;
            double far = Double.MAX_VALUE;
            double[] origin = new double[]{ex, ey, ez};
            double[] min = new double[]{box.minX, box.minY, box.minZ};
            double[] max = new double[]{box.maxX, box.maxY, box.maxZ};

            for (int axis = 0; axis < 3; axis++) {
                if (Math.abs(d[axis]) < 1.0E-12) {
                    if (origin[axis] < min[axis] || origin[axis] > max[axis]) {
                        return -1.0;
                    }
                } else {
                    double t1 = (min[axis] - origin[axis]) / d[axis];
                    double t2 = (max[axis] - origin[axis]) / d[axis];
                    near = Math.max(near, Math.min(t1, t2));
                    far = Math.min(far, Math.max(t1, t2));
                    if (near > far) {
                        return -1.0;
                    }
                }
            }

            return near;
        }
    }

    private static float[] lookAt(double fx, double fy, double fz, double tx, double ty, double tz) {
        double dx = tx - fx;
        double dy = ty - fy;
        double dz = tz - fz;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        if (horizontal < 1.0E-9 && Math.abs(dy) < 1.0E-9) {
            return null;
        } else {
            float yaw = (float)Math.toDegrees(Math.atan2(-dx, dz));
            float pitch = (float)(-Math.toDegrees(Math.atan2(dy, horizontal)));
            return new float[]{yaw, pitch};
        }
    }

    public static double closestEye(DivePlanner.Box box, double feetX, double feetY, double feetZ, double[] eyeHeights) {
        double best = Double.MAX_VALUE;

        for (double h : eyeHeights) {
            best = Math.min(best, box.distanceTo(feetX, feetY + h, feetZ));
        }

        return best;
    }

    private static double effectiveGravity(DivePlanner.PlayerInput in, double vy) {
        return in.slowFalling && vy <= 0.0 ? Math.min(in.gravity, 0.01) : in.gravity;
    }

    static float yawTo(double fromX, double fromZ, double toX, double toZ, double vx, double vz) {
        double dx = toX - fromX;
        double dz = toZ - fromZ;
        if (dx * dx + dz * dz < 1.0E-6) {
            dx = vx;
            dz = vz;
            if (vx * vx + vz * vz < 1.0E-9) {
                return 0.0F;
            }
        }

        return (float)Math.toDegrees(Math.atan2(-dx, dz));
    }

    static double[] look(float yawDeg, float pitchDeg) {
        double pitch = Math.toRadians(pitchDeg);
        double yaw = Math.toRadians(-yawDeg);
        double cosPitch = Math.cos(pitch);
        return new double[]{Math.sin(yaw) * cosPitch, -Math.sin(pitch), Math.cos(yaw) * cosPitch};
    }

    static void glide(double[] v, double[] look, float pitchDeg, double gravity) {
        double lean = Math.toRadians(pitchDeg);
        double lookHor = Math.sqrt(look[0] * look[0] + look[2] * look[2]);
        double moveHor = Math.sqrt(v[0] * v[0] + v[2] * v[2]);
        double cos = Math.cos(lean);
        double lift = cos * cos;
        v[1] += gravity * (-1.0 + lift * 0.75);
        if (v[1] < 0.0 && lookHor > 0.0) {
            double convert = v[1] * -0.1 * lift;
            v[0] += look[0] * convert / lookHor;
            v[1] += convert;
            v[2] += look[2] * convert / lookHor;
        }

        if (lean < 0.0 && lookHor > 0.0) {
            double convert = moveHor * -Math.sin(lean) * 0.04;
            v[0] += -look[0] * convert / lookHor;
            v[1] += convert * 3.2;
            v[2] += -look[2] * convert / lookHor;
        }

        if (lookHor > 0.0) {
            v[0] += (look[0] / lookHor * moveHor - v[0]) * 0.1;
            v[2] += (look[2] / lookHor * moveHor - v[2]) * 0.1;
        }

        v[0] *= 0.99;
        v[1] *= 0.98;
        v[2] *= 0.99;
    }

    static void fall(double[] v, double gravity) {
        v[0] *= 0.91;
        v[1] = (v[1] - gravity) * 0.98;
        v[2] *= 0.91;
    }

    static void rocket(double[] v, double[] look) {
        for (int i = 0; i < 3; i++) {
            v[i] += look[i] * 0.1 + (look[i] * 1.5 - v[i]) * 0.5;
        }
    }

    public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        public DivePlanner.Box move(double dx, double dy, double dz) {
            return new DivePlanner.Box(this.minX + dx, this.minY + dy, this.minZ + dz, this.maxX + dx, this.maxY + dy, this.maxZ + dz);
        }

        public double distanceTo(double x, double y, double z) {
            double cx = Math.clamp(x, this.minX, this.maxX) - x;
            double cy = Math.clamp(y, this.minY, this.maxY) - y;
            double cz = Math.clamp(z, this.minZ, this.maxZ) - z;
            return Math.sqrt(cx * cx + cy * cy + cz * cz);
        }

        public DivePlanner.Box shrink(double d) {
            return new DivePlanner.Box(this.minX + d, this.minY + d, this.minZ + d, this.maxX - d, this.maxY - d, this.maxZ - d);
        }

        public boolean contains(double x, double y, double z) {
            return x >= this.minX && x <= this.maxX && y >= this.minY && y <= this.maxY && z >= this.minZ && z <= this.maxZ;
        }

        public double centerX() {
            return (this.minX + this.maxX) * 0.5;
        }

        public double centerZ() {
            return (this.minZ + this.maxZ) * 0.5;
        }

        public double aimY() {
            return this.minY + Math.min((this.maxY - this.minY) * 0.5, 0.9);
        }
    }

    record Outcome(int firstInReach, double closest, int window, int crashTick) {
        boolean valid() {
            return this.firstInReach > 0;
        }
    }

    public record Plan(float yaw, float pitch, int firstInReach, double closest, int window) {
        public boolean reaches() {
            return this.firstInReach > 0;
        }
    }

    public record PlayerInput(
        double x,
        double y,
        double z,
        double vx,
        double vy,
        double vz,
        double gravity,
        boolean slowFalling,
        int rocketTicks,
        int glideTicks,
        DivePlanner.Box[] track,
        double reach,
        double[] eyeHeights,
        double groundY,
        int horizon,
        double fall,
        int serverDownTick,
        int strikeFrom,
        double minFall
    ) {
    }
}
