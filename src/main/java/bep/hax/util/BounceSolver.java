package bep.hax.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoublePredicate;
import java.util.function.ToDoubleFunction;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;

public final class BounceSolver {
    public static final double GLIDE_HEIGHT = 0.6;
    public static final double MAX_USEFUL_HEADROOM = 2.0;
    public static final int SCHEDULE_TICKS = 16;
    public static final int MAX_PERSIST = 40;
    private static final int SIM_TICKS = 1000;
    private static final int AVG_TICKS = 400;
    private static final int MIN_PITCH = 0;
    private static final int MAX_PITCH = 90;
    private static final int THOROUGH_SEEDS = 6;

    private BounceSolver() {
    }

    private static boolean finiteNonnegative(float value) {
        return Float.isFinite(value) && value >= 0.0F;
    }

    private static boolean finitePositive(float value) {
        return Float.isFinite(value) && value > 0.0F;
    }

    static BounceSolver.Motion movementThreshold(BounceSolver.Motion motion) {
        BounceSolver.MotionState state = new BounceSolver.MotionState(motion);
        applyMovementThreshold(state);
        return state.snapshot();
    }

    private static void applyMovementThreshold(BounceSolver.MotionState motion) {
        if (motion.forward * motion.forward < 9.0E-6) {
            motion.forward = 0.0;
        }

        if (Math.abs(motion.vertical) < 0.003) {
            motion.vertical = 0.0;
        }
    }

    static BounceSolver.Motion jump(BounceSolver.Motion motion, BounceSolver.Physics physics) {
        BounceSolver.MotionState state = new BounceSolver.MotionState(motion);
        applyJump(state, physics);
        return state.snapshot();
    }

    private static void applyJump(BounceSolver.MotionState motion, BounceSolver.Physics physics) {
        if (!(physics.jumpPower <= 1.0E-5F)) {
            if (physics.sprinting) {
                motion.forward += 0.2;
            }

            motion.vertical = Math.max((double)physics.jumpPower, motion.vertical);
        }
    }

    static double effectiveGravity(BounceSolver.Physics physics, double candidateY) {
        return candidateY <= 0.0 && physics.slowFalling ? Math.min(physics.gravity, 0.01) : physics.gravity;
    }

    static float modifiedFriction(float friction, float modifier) {
        return MathHelper.clamp(1.0F - (1.0F - friction) * modifier, 0.0F, 1.0F);
    }

    static float acceleration(BounceSolver.Physics physics, boolean onGround) {
        if (!onGround) {
            return physics.sprinting ? 0.025999999F : 0.02F;
        } else {
            float friction = physics.groundFriction;
            return physics.movementSpeed * (0.21600002F / (friction * friction * friction));
        }
    }

    static double forwardInputAcceleration(BounceSolver.Physics physics, boolean onGround) {
        return 0.98F * acceleration(physics, onGround);
    }

    static BounceSolver.Motion finishAirMovement(BounceSolver.Motion afterCollision, boolean startedOnGround, BounceSolver.Physics physics) {
        BounceSolver.MotionState state = new BounceSolver.MotionState(afterCollision);
        applyAirFriction(state, startedOnGround, physics);
        return state.snapshot();
    }

    private static void applyAirFriction(BounceSolver.MotionState afterCollision, boolean startedOnGround, BounceSolver.Physics physics) {
        float blockFriction = startedOnGround ? physics.groundFriction : 1.0F;
        float horizontalFriction = blockFriction * 0.91F;
        float verticalFriction = 0.98F;
        afterCollision.forward *= horizontalFriction;
        afterCollision.vertical = (afterCollision.vertical - effectiveGravity(physics, afterCollision.vertical)) * verticalFriction;
    }

    static BounceSolver.Motion glideMovement(BounceSolver.Motion motion, float pitch, BounceSolver.Physics physics) {
        BounceSolver.MotionState state = new BounceSolver.MotionState(motion);
        applyGlideMovement(state, pitch, physics);
        return state.snapshot();
    }

    private static void applyGlideMovement(BounceSolver.MotionState motion, float pitch, BounceSolver.Physics physics) {
        float leanAngle = pitch * (float) (Math.PI / 180.0);
        double lookZ = MathHelper.cos(leanAngle);
        double lookHorizontal = Math.abs(lookZ);
        double horizontalSpeed = Math.abs(motion.forward);
        double lift = MathHelper.square(Math.cos(leanAngle));
        double y = motion.vertical + effectiveGravity(physics, motion.vertical) * (-1.0 + lift * 0.75);
        double z = motion.forward;
        if (y < 0.0 && lookHorizontal > 0.0) {
            double convert = y * -0.1 * lift;
            z += lookZ * convert / lookHorizontal;
            y += convert;
        }

        if (leanAngle < 0.0F && lookHorizontal > 0.0) {
            double convert = horizontalSpeed * -MathHelper.sin(leanAngle) * 0.04;
            z += -lookZ * convert / lookHorizontal;
            y += convert * 3.2;
        }

        if (lookHorizontal > 0.0) {
            z += (lookZ / lookHorizontal * horizontalSpeed - z) * 0.1;
        }

        motion.forward = z * 0.99F;
        motion.vertical = y * 0.98F;
    }

    public static double bandHeadroom(double rise) {
        if (!(rise >= 0.0)) {
            throw new IllegalArgumentException("Unsupported headroom " + rise);
        } else if (Double.isInfinite(rise)) {
            return rise;
        } else {
            return rise < 2.0 ? Math.floor(rise * 20.0 + 1.0E-9) / 20.0 : Math.floor(rise * 2.0 + 1.0E-9) / 2.0;
        }
    }

    public static double measureHeadroom(PlayerEntity player, World world) {
        Box box = new Box(
            player.getX() - 0.3,
            player.getY(),
            player.getZ() - 0.3,
            player.getX() + 0.3,
            player.getY() + 0.6,
            player.getZ() + 0.3
        );
        return measureHeadroom(rise -> world.isSpaceEmpty(box.offset(0.0, rise, 0.0)));
    }

    static double measureHeadroom(DoublePredicate collisionFreeAtRise) {
        double free = 0.0;

        for (int sample = 1; sample <= 40; sample++) {
            double rise = sample / 20.0;
            if (!collisionFreeAtRise.test(rise)) {
                break;
            }

            free = rise;
        }

        return free;
    }

    public static double simulate(BounceSolver.PitchFn fn, double headroom, int persist, float[] recordTable, int[] cycleOut) {
        return simulate(fn, headroom, persist, recordTable, cycleOut, BounceSolver.Physics.DEFAULT);
    }

    public static double simulate(BounceSolver.PitchFn fn, double headroom, int persist, float[] recordTable, int[] cycleOut, BounceSolver.Physics physics) {
        return simulate(fn, headroom, persist, recordTable, cycleOut, physics, null);
    }

    static double simulate(BounceSolver.PitchFn fn, double headroom, int persist, float[] recordTable, int[] cycleOut, DoubleConsumer positionAfterMove) {
        return simulate(fn, headroom, persist, recordTable, cycleOut, BounceSolver.Physics.DEFAULT, positionAfterMove);
    }

    static double simulate(
        BounceSolver.PitchFn fn,
        double headroom,
        int persist,
        float[] recordTable,
        int[] cycleOut,
        BounceSolver.Physics physics,
        DoubleConsumer positionAfterMove
    ) {
        if (physics != null && !Double.isNaN(headroom) && !(headroom < 0.0) && persist >= 0 && persist <= 40) {
            BounceSolver.MotionState motion = new BounceSolver.MotionState(0.0, 0.0);
            double y = Math.min(0.3, headroom);
            double z = 0.0;
            double zMark = 0.0;
            boolean onGround = false;
            boolean gliding = true;
            boolean prevKey = false;
            int[] clears = new int[64];
            int clearHead = 0;
            int clearTail = 0;
            int tsj = 0;
            int lastLanding = -1;
            int cycleSum = 0;
            int cycleN = 0;
            double ceilingH = headroom + physics.glideHeight;

            for (int t = 0; t < 1000; t++) {
                if (t == 600) {
                    zMark = z;
                }

                while (clearHead != clearTail && clears[clearHead & 63] <= t) {
                    clearHead++;
                    gliding = false;
                }

                applyMovementThreshold(motion);
                boolean key = onGround || !gliding && !prevKey;
                if (key && !prevKey && !onGround && !gliding) {
                    gliding = true;
                }

                prevKey = key;
                if (key && onGround) {
                    applyJump(motion, physics);
                    tsj = 0;
                }

                float pitch = fn.pitch(tsj, motion.vertical);
                if (recordTable != null && t >= 600 && tsj < recordTable.length) {
                    recordTable[tsj] = pitch;
                }

                double availableHeight = ceilingH - y;
                double hitbox = gliding
                    ? physics.glideHeight
                    : (
                        availableHeight >= physics.standingHeight
                            ? physics.standingHeight
                            : (availableHeight >= physics.crouchingHeight ? physics.crouchingHeight : physics.glideHeight)
                    );
                double free = ceilingH - hitbox;
                boolean wasGround = onGround;
                if (gliding) {
                    applyGlideMovement(motion, pitch, physics);
                } else {
                    motion.forward = motion.forward + forwardInputAcceleration(physics, onGround);
                }

                double nextY = y + motion.vertical;
                onGround = false;
                if (nextY < 0.0) {
                    nextY = 0.0;
                    motion.vertical = 0.0;
                    onGround = true;
                } else if (nextY > free) {
                    nextY = free;
                    motion.vertical = 0.0;
                }

                y = nextY;
                z += motion.forward;
                if (!gliding) {
                    applyAirFriction(motion, wasGround, physics);
                }

                tsj++;
                if (onGround) {
                    if (persist > 0 && clearTail - clearHead < 64) {
                        clears[clearTail++ & 63] = t + persist;
                    }

                    if (!wasGround) {
                        if (lastLanding >= 0 && t >= 600) {
                            cycleSum += t - lastLanding;
                            cycleN++;
                        }

                        lastLanding = t;
                    }
                }

                if (positionAfterMove != null) {
                    positionAfterMove.accept(z);
                }
            }

            if (cycleOut != null) {
                cycleOut[0] = cycleN > 0 ? (int)Math.round((double)cycleSum / cycleN) : 0;
            }

            return (z - zMark) / 400.0 * 20.0;
        } else {
            throw new IllegalArgumentException("Unsupported bounce simulation input");
        }
    }

    public static double expectedSpeed(float[] table, double headroom, int[] persistWeights) {
        return expectedSpeed(table, headroom, persistWeights, BounceSolver.Physics.DEFAULT);
    }

    public static double expectedSpeed(float[] table, double headroom, int[] persistWeights, BounceSolver.Physics physics) {
        return score(table, headroom, smoothWeights(persistWeights), physics);
    }

    public static double expectedSpeed(float[] table, double headroom) {
        return expectedSpeed(table, headroom, BounceSolver.Physics.DEFAULT);
    }

    public static double expectedSpeed(float[] table, double headroom, BounceSolver.Physics physics) {
        return simulate((tsj, vy) -> table[Math.min(tsj, table.length - 1)], headroom, 0, null, null, physics);
    }

    private static double score(float[] table, double headroom, double[] weights, BounceSolver.Physics physics) {
        BounceSolver.PitchFn fn = (tsj, vy) -> table[Math.min(tsj, table.length - 1)];
        double sum = 0.0;

        for (int p = 2; p <= 40; p++) {
            if (!(weights[p] <= 0.0)) {
                sum += weights[p] * simulate(fn, headroom, p, null, null, physics);
            }
        }

        return sum;
    }

    private static double[] smoothWeights(int[] persistWeights) {
        double[] w = new double[41];
        double total = 0.0;
        if (persistWeights != null) {
            for (int p = 2; p <= 40 && p < persistWeights.length; p++) {
                if (persistWeights[p] > 0) {
                    w[p] += persistWeights[p];
                    if (p > 2) {
                        w[p - 1] = w[p - 1] + persistWeights[p] / 2.0;
                    }

                    if (p < 40) {
                        w[p + 1] = w[p + 1] + persistWeights[p] / 2.0;
                    }
                }
            }

            for (double v : w) {
                total += v;
            }
        }

        if (total <= 0.0) {
            w[3] = 1.0;
            w[4] = 2.0;
            w[5] = 1.0;
            total = 4.0;
        }

        for (int px = 0; px < w.length; px++) {
            w[px] /= total;
        }

        return w;
    }

    private static int dominant(double[] weights) {
        int best = 4;

        for (int p = 2; p <= 40; p++) {
            if (weights[p] > weights[best]) {
                best = p;
            }
        }

        return best;
    }

    public static BounceSolver.Plan solve(double headroom, int[] persistWeights, boolean schedule) {
        return solve(headroom, persistWeights, schedule, BounceSolver.Physics.DEFAULT);
    }

    public static BounceSolver.Plan solve(double headroom, int[] persistWeights, boolean schedule, BounceSolver.Physics physics) {
        double[] w = smoothWeights(persistWeights);
        return search(headroom, tbl -> score(tbl, headroom, w, physics), dominant(w), schedule, false, physics);
    }

    public static BounceSolver.Plan solve(double headroom, boolean schedule) {
        return solve(headroom, schedule, BounceSolver.Physics.DEFAULT);
    }

    public static BounceSolver.Plan solve(double headroom, boolean schedule, BounceSolver.Physics physics) {
        return search(headroom, tbl -> expectedSpeed(tbl, headroom, physics), 0, schedule, true, physics);
    }

    private static BounceSolver.Plan search(
        double headroom, ToDoubleFunction<float[]> scorer, int seedPersist, boolean schedule, boolean thorough, BounceSolver.Physics physics
    ) {
        float[] best = new float[16];
        double bestScore = -1.0;
        List<float[]> seeds = new ArrayList<>();
        List<Double> seedScores = new ArrayList<>();

        for (int p = 20; p <= 90; p++) {
            float[] tbl = new float[16];
            Arrays.fill(tbl, (float)p);
            double s = scorer.applyAsDouble(tbl);
            if (s > bestScore) {
                bestScore = s;
                best = tbl;
            }

            if (thorough) {
                seeds.add(tbl);
                seedScores.add(s);
            }
        }

        if (schedule) {
            for (int up = 30; up <= 90; up += 5) {
                for (int down = 0; down <= 90; down += 5) {
                    float u = up;
                    float dn = down;
                    float[] tblx = new float[16];
                    Arrays.fill(tblx, u);
                    simulate((tsj, vy) -> vy >= 0.0 ? u : dn, headroom, seedPersist, tblx, null, physics);
                    double sx = scorer.applyAsDouble(tblx);
                    if (sx > bestScore) {
                        bestScore = sx;
                        best = tblx;
                    }

                    if (thorough) {
                        seeds.add(tblx);
                        seedScores.add(sx);
                    }
                }
            }

            float[] diveHold = new float[16];
            double diveHoldScore = -1.0;
            if (thorough) {
                for (int a = 3; a <= 8; a++) {
                    for (int b = a + 1; b <= 13; b++) {
                        for (int up = 60; up <= 90; up += 10) {
                            for (int d1 = 0; d1 <= 90; d1 += 15) {
                                for (int d2 = 0; d2 <= 90; d2 += 15) {
                                    float[] tblxx = new float[16];

                                    for (int k = 0; k < 16; k++) {
                                        tblxx[k] = k < a ? up : (k < b ? d1 : d2);
                                    }

                                    double sxx = scorer.applyAsDouble(tblxx);
                                    if (sxx > bestScore) {
                                        bestScore = sxx;
                                        best = tblxx;
                                    }

                                    seeds.add(tblxx);
                                    seedScores.add(sxx);
                                }
                            }
                        }
                    }
                }

                for (int d = 80; d <= 90; d += 5) {
                    for (int m = 2; m <= 9; m++) {
                        for (int l = 0; l <= 30; l += 5) {
                            float[] tblxx = new float[16];

                            for (int k = 0; k < 16; k++) {
                                tblxx[k] = k < m ? d : l;
                            }

                            double sxx = scorer.applyAsDouble(tblxx);
                            if (sxx > bestScore) {
                                bestScore = sxx;
                                best = tblxx;
                            }

                            if (sxx > diveHoldScore) {
                                diveHoldScore = sxx;
                                diveHold = tblxx;
                            }
                        }
                    }
                }
            }

            if (!thorough) {
                bestScore = descend(best, bestScore, scorer, 6, 3);
            } else {
                Integer[] order = new Integer[seeds.size()];

                for (int i = 0; i < order.length; i++) {
                    order[i] = i;
                }

                Arrays.sort(order, Comparator.comparingDouble(i -> -seedScores.get(i)));

                for (int n = 0; n < Math.min(6, order.length); n++) {
                    float[] tblxx = (float[])seeds.get(order[n]).clone();
                    double sxxx = descend(tblxx, seedScores.get(order[n]), scorer, 6, 3);
                    if (sxxx > bestScore) {
                        bestScore = sxxx;
                        best = tblxx;
                    }
                }

                double diveDescended = descend(diveHold, diveHoldScore, scorer, 6, 3);
                if (diveDescended > bestScore) {
                    bestScore = diveDescended;
                    best = diveHold;
                }

                bestScore = descend(best, bestScore, scorer, 2, 2);
                bestScore = descend(best, bestScore, scorer, 1, 1);
            }
        }

        float[] table = best;
        int[] cyc = new int[1];
        simulate((tsj, vy) -> table[Math.min(tsj, table.length - 1)], headroom, seedPersist, null, cyc, physics);
        return new BounceSolver.Plan(table, bestScore, cyc[0], headroom, physics);
    }

    private static double descend(float[] table, double score, ToDoubleFunction<float[]> scorer, int step, int passes) {
        for (int pass = 0; pass < passes; pass++) {
            boolean improved = false;

            for (int k = 0; k < table.length; k++) {
                float keep = table[k];
                int c = 0;

                while (c <= 90) {
                    if (c != keep) {
                        table[k] = c;
                        double s = scorer.applyAsDouble(table);
                        if (s > score + 1.0E-6) {
                            score = s;
                            keep = c;
                            improved = true;
                        }
                    }

                    c += step;
                }

                table[k] = keep;
            }

            if (!improved) {
                break;
            }
        }

        return score;
    }

    record Motion(double forward, double vertical) {
    }

    private static final class MotionState {
        double forward;
        double vertical;

        MotionState(double forward, double vertical) {
            this.forward = forward;
            this.vertical = vertical;
        }

        MotionState(BounceSolver.Motion motion) {
            this(motion.forward, motion.vertical);
        }

        BounceSolver.Motion snapshot() {
            return new BounceSolver.Motion(this.forward, this.vertical);
        }
    }

    public record Physics(
        double gravity,
        float jumpPower,
        float movementSpeed,
        float groundFriction,
        float airDragModifier,
        float frictionModifier,
        boolean slowFalling,
        boolean sprinting,
        float width,
        float standingHeight,
        float crouchingHeight,
        float glideHeight
    ) {
        public static final BounceSolver.Physics DEFAULT = new BounceSolver.Physics(0.08, 0.42F, 0.13F, 0.6F, 1.0F, 1.0F, false, true, 0.6F, 1.8F, 1.5F, 0.6F);

        public Physics(
            double gravity,
            float jumpPower,
            float movementSpeed,
            float groundFriction,
            float airDragModifier,
            float frictionModifier,
            boolean slowFalling,
            boolean sprinting,
            float width,
            float standingHeight,
            float crouchingHeight,
            float glideHeight
        ) {
            if (Double.isFinite(gravity)
                && !(gravity < 0.0)
                && BounceSolver.finiteNonnegative(jumpPower)
                && BounceSolver.finiteNonnegative(movementSpeed)
                && BounceSolver.finiteNonnegative(groundFriction)
                && !(groundFriction > 1.0F)
                && BounceSolver.finiteNonnegative(airDragModifier)
                && BounceSolver.finiteNonnegative(frictionModifier)
                && BounceSolver.finitePositive(width)
                && BounceSolver.finitePositive(standingHeight)
                && BounceSolver.finitePositive(crouchingHeight)
                && BounceSolver.finitePositive(glideHeight)
                && !(standingHeight < crouchingHeight)
                && !(crouchingHeight < glideHeight)) {
                this.gravity = gravity;
                this.jumpPower = jumpPower;
                this.movementSpeed = movementSpeed;
                this.groundFriction = groundFriction;
                this.airDragModifier = airDragModifier;
                this.frictionModifier = frictionModifier;
                this.slowFalling = slowFalling;
                this.sprinting = sprinting;
                this.width = width;
                this.standingHeight = standingHeight;
                this.crouchingHeight = crouchingHeight;
                this.glideHeight = glideHeight;
            } else {
                throw new IllegalArgumentException("Invalid bounce physics snapshot");
            }
        }
    }

    @FunctionalInterface
    public interface PitchFn {
        float pitch(int var1, double var2);
    }

    public static final class Plan {
        public final float[] pitchByTick;
        public final double speed;
        public final int cycle;
        public final double headroom;
        public final BounceSolver.Physics physics;

        Plan(float[] pitchByTick, double speed, int cycle, double headroom, BounceSolver.Physics physics) {
            this.pitchByTick = pitchByTick;
            this.speed = speed;
            this.cycle = cycle;
            this.headroom = headroom;
            this.physics = physics;
        }

        public float pitchAt(int ticksSinceJump) {
            return this.pitchByTick[Math.min(Math.max(ticksSinceJump, 0), this.pitchByTick.length - 1)];
        }

        public float minPitch() {
            float m = Float.MAX_VALUE;

            for (int i = 0; i < Math.max(1, Math.min(this.cycle, this.pitchByTick.length)); i++) {
                m = Math.min(m, this.pitchByTick[i]);
            }

            return m;
        }

        public float maxPitch() {
            float m = -Float.MAX_VALUE;

            for (int i = 0; i < Math.max(1, Math.min(this.cycle, this.pitchByTick.length)); i++) {
                m = Math.max(m, this.pitchByTick[i]);
            }

            return m;
        }
    }
}
