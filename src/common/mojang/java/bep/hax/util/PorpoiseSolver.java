package bep.hax.util;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PorpoiseSolver {
    private static final Logger LOG = LoggerFactory.getLogger(PorpoiseSolver.class);
    public static final int PUMP_PERIOD = 4;
    private static final double GRAVITY = 0.08;
    private static final int SIM_TICKS = 1200;
    private static final int SEARCH_TICKS = 600;
    private static final float MIN_PITCH = 3.0F;
    private static final float MAX_PITCH = 70.0F;
    private static final float MAX_TURN_IN = 85.0F;
    private static final float MIN_DIVE_TICK = -10.0F;
    private static final double NO_CAP = Double.MAX_VALUE;
    private static final int BUCKETS = 8;
    private static final float YAW_BUCKET = 11.25F;
    private static final int MAX_CACHE = 64;
    private static final Map<PorpoiseSolver.Key, PorpoiseSolver.Legs> CACHE = Collections.synchronizedMap(
        new LinkedHashMap<PorpoiseSolver.Key, PorpoiseSolver.Legs>(64, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Entry<PorpoiseSolver.Key, PorpoiseSolver.Legs> eldest) {
                return this.size() > 64;
            }
        }
    );
    private static final Set<PorpoiseSolver.Key> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final Semaphore REFINEMENT_SLOTS = new Semaphore(2);

    private PorpoiseSolver() {
    }

    public static float[] preview(
        PorpoiseSolver.Legs legs,
        boolean descending,
        int legTick,
        double relativeY,
        double halfHeight,
        Vec3 velocity,
        Vec3 lastLook,
        float yaw,
        TravelForecast.Model model
    ) {
        float[] pitches = new float[8];

        for (int tick = 0; tick < pitches.length; tick++) {
            if (descending && relativeY <= -halfHeight || !descending && relativeY >= halfHeight) {
                descending = !descending;
                legTick = 0;
            }

            float pitch = legs.pitch(descending, legTick++, relativeY, halfHeight);
            pitches[tick] = pitch;
            Vec3 look = Vec3.directionFromRotation(pitch, yaw);
            velocity = TravelForecast.step(velocity, look, lastLook, pitch, model, true, true);
            relativeY += velocity.y;
            lastLook = look;
        }

        return pitches;
    }

    public static float solvePitch(double height, float yaw, double yawAlign, double pitchAlign, double threshold, double anti) {
        return solve(height, yaw, yawAlign, pitchAlign, threshold, anti, false, false, 0.08, false).climbBox();
    }

    public static PorpoiseSolver.Legs solve(
        double height,
        float yaw,
        double yawAlign,
        double pitchAlign,
        double threshold,
        double anti,
        boolean asymmetric,
        boolean pump,
        double gravity,
        boolean slowFalling
    ) {
        return solve(height, yaw, yawAlign, pitchAlign, threshold, anti, asymmetric, pump, gravity, slowFalling, MeteorExecutor.executor);
    }

    static PorpoiseSolver.Legs solve(
        double height,
        float yaw,
        double yawAlign,
        double pitchAlign,
        double threshold,
        double anti,
        boolean asymmetric,
        boolean pump,
        double gravity,
        boolean slowFalling,
        Executor executor
    ) {
        validate(height, yaw, yawAlign, pitchAlign, threshold, anti, gravity);
        float key = Mth.positiveModulo(yaw, 90.0F);
        int bucket = Math.min(7, Mth.floor(key / 11.25F));
        boolean refine = asymmetric || pump;
        PorpoiseSolver.Key k = new PorpoiseSolver.Key(height, bucket, yawAlign, pitchAlign, threshold, anti, asymmetric, pump, gravity, slowFalling);
        float centre = (bucket + 0.5F) * 11.25F;
        PorpoiseSolver.Legs legs = CACHE.computeIfAbsent(
            k, ignored -> constant(height, centre, yawAlign, pitchAlign, threshold, anti, gravity, slowFalling, !refine)
        );
        PorpoiseSolver.Legs result = legs;
        if (refine && !legs.full() && REFINEMENT_SLOTS.tryAcquire()) {
            if (!IN_FLIGHT.add(k)) {
                REFINEMENT_SLOTS.release();
                return legs;
            }

            PorpoiseSolver.Legs settled = legs.scored(legs.speed(), legs.diveGround(), legs.climbGround(), true);
            Runnable job = () -> {
                try {
                    PorpoiseSolver.Legs refined = refine(legs, height, centre, yawAlign, pitchAlign, threshold, anti, asymmetric, pump, gravity, slowFalling);
                    CACHE.replace(k, legs, refined);
                } catch (RuntimeException refineError) {
                    LOG.error("Porpoise refinement failed; flying the provisional plan", refineError);
                    CACHE.replace(k, legs, settled);
                } finally {
                    IN_FLIGHT.remove(k);
                    REFINEMENT_SLOTS.release();
                }
            };
            if (executor == null) {
                job.run();
                PorpoiseSolver.Legs completed = CACHE.get(k);
                if (completed != null) {
                    result = completed;
                }
            } else {
                try {
                    executor.execute(job);
                } catch (RuntimeException scheduleError) {
                    IN_FLIGHT.remove(k);
                    REFINEMENT_SLOTS.release();
                    LOG.warn("Porpoise refinement was not scheduled; it can retry", scheduleError);
                }
            }
        }

        return result;
    }

    private static void validate(double height, float yaw, double yawAlign, double pitchAlign, double threshold, double anti, double gravity) {
        if (!Double.isFinite(height)
            || height <= 0.0
            || !Float.isFinite(yaw)
            || !Double.isFinite(yawAlign)
            || yawAlign < 0.0
            || yawAlign > 90.0
            || !Double.isFinite(pitchAlign)
            || pitchAlign < 0.0
            || pitchAlign > 90.0
            || !Double.isFinite(threshold)
            || threshold <= 0.0
            || !Double.isFinite(anti)
            || anti < 0.0
            || anti > 1.0
            || !Double.isFinite(gravity)
            || gravity < 0.0) {
            throw new IllegalArgumentException("unsupported porpoise solver input");
        }
    }

    static int cachedPlanCount() {
        return CACHE.size();
    }

    private static PorpoiseSolver.Legs constant(
        double height, float yaw, double yawAlign, double pitchAlign, double threshold, double anti, double gravity, boolean slowFalling, boolean full
    ) {
        float best = 26.5F;
        double bestSpeed = -1.0;

        for (float p = 3.0F; p <= 70.0F; p += 4.0F) {
            double s = score(PorpoiseSolver.Legs.held(p, p), height, yaw, yawAlign, pitchAlign, threshold, anti, 1200, gravity, slowFalling, null);
            if (s > bestSpeed) {
                bestSpeed = s;
                best = p;
            }
        }

        float lo = Math.max(3.0F, best - 4.0F);
        float hi = Math.min(70.0F, best + 4.0F);

        for (float px = lo; px <= hi; px += 0.5F) {
            double s = score(PorpoiseSolver.Legs.held(px, px), height, yaw, yawAlign, pitchAlign, threshold, anti, 1200, gravity, slowFalling, null);
            if (s > bestSpeed) {
                bestSpeed = s;
                best = px;
            }
        }

        return measure(PorpoiseSolver.Legs.held(best, best), height, yaw, yawAlign, pitchAlign, threshold, anti, gravity, slowFalling, full);
    }

    private static PorpoiseSolver.Legs refine(
        PorpoiseSolver.Legs seed,
        double height,
        float yaw,
        double yawAlign,
        double pitchAlign,
        double threshold,
        double anti,
        boolean asymmetric,
        boolean pump,
        double gravity,
        boolean slowFalling
    ) {
        PorpoiseSolver.Legs best = seed;
        double bestSpeed = seed.speed();
        if (asymmetric) {
            PorpoiseSolver.Legs legs = descendHeld(seed.climbBox(), height, yaw, yawAlign, pitchAlign, threshold, anti, gravity, slowFalling);
            double s = score(legs, height, yaw, yawAlign, pitchAlign, threshold, anti, 1200, gravity, slowFalling, null);
            if (s > bestSpeed) {
                best = legs;
                bestSpeed = s;
            }
        }

        if (pump) {
            PorpoiseSolver.Legs legs = descendShape(best, height, yaw, yawAlign, pitchAlign, threshold, anti, gravity, slowFalling);
            double s = score(legs, height, yaw, yawAlign, pitchAlign, threshold, anti, 1200, gravity, slowFalling, null);
            if (s > bestSpeed) {
                best = legs;
            }
        }

        return measure(best, height, yaw, yawAlign, pitchAlign, threshold, anti, gravity, slowFalling, true);
    }

    private static PorpoiseSolver.Legs descendHeld(
        float seed, double height, float yaw, double yawAlign, double pitchAlign, double threshold, double anti, double gravity, boolean slowFalling
    ) {
        float dive = seed;
        float climb = seed;
        double best = score(PorpoiseSolver.Legs.held(seed, seed), height, yaw, yawAlign, pitchAlign, threshold, anti, 600, gravity, slowFalling, null);

        for (int round = 0; round < 2; round++) {
            for (float c = 3.0F; c <= 70.0F; c += 5.0F) {
                double s = score(PorpoiseSolver.Legs.held(dive, c), height, yaw, yawAlign, pitchAlign, threshold, anti, 600, gravity, slowFalling, null);
                if (s > best) {
                    best = s;
                    climb = c;
                }
            }

            for (float cx = Math.max(3.0F, climb - 5.0F); cx <= Math.min(70.0F, climb + 5.0F); cx += 0.5F) {
                double s = score(PorpoiseSolver.Legs.held(dive, cx), height, yaw, yawAlign, pitchAlign, threshold, anti, 600, gravity, slowFalling, null);
                if (s > best) {
                    best = s;
                    climb = cx;
                }
            }

            for (float d = 3.0F; d <= 70.0F; d += 5.0F) {
                double s = score(PorpoiseSolver.Legs.held(d, climb), height, yaw, yawAlign, pitchAlign, threshold, anti, 600, gravity, slowFalling, null);
                if (s > best) {
                    best = s;
                    dive = d;
                }
            }

            for (float dx = Math.max(3.0F, dive - 5.0F); dx <= Math.min(70.0F, dive + 5.0F); dx += 0.5F) {
                double s = score(PorpoiseSolver.Legs.held(dx, climb), height, yaw, yawAlign, pitchAlign, threshold, anti, 600, gravity, slowFalling, null);
                if (s > best) {
                    best = s;
                    dive = dx;
                }
            }
        }

        return PorpoiseSolver.Legs.held(dive, climb);
    }

    private static PorpoiseSolver.Legs descendShape(
        PorpoiseSolver.Legs seed,
        double height,
        float yaw,
        double yawAlign,
        double pitchAlign,
        double threshold,
        double anti,
        double gravity,
        boolean slowFalling
    ) {
        double[] p = seed.params();
        int n = seed.dive().length;
        double best = score(PorpoiseSolver.Legs.of(p), height, yaw, yawAlign, pitchAlign, threshold, anti, 600, gravity, slowFalling, null);

        for (int i = 0; i < p.length; i++) {
            boolean fraction = i == 4 + n;
            boolean turnIn = i == 0 || i == 1 + n;
            boolean diveTick = i >= 1 && i <= n;
            double lo = fraction ? 0.05 : (turnIn ? 0.0 : (diveTick ? -10.0 : 3.0));
            double hi = fraction ? 0.95 : (!turnIn && !diveTick ? 70.0 : 85.0);
            double coarse = fraction ? 0.05 : 5.0;
            double fine = fraction ? 0.01 : 0.5;

            for (double c = lo; c <= hi + 1.0E-9; c += coarse) {
                double old = p[i];
                p[i] = c;
                double s = score(PorpoiseSolver.Legs.of(p), height, yaw, yawAlign, pitchAlign, threshold, anti, 600, gravity, slowFalling, null);
                if (s > best) {
                    best = s;
                } else {
                    p[i] = old;
                }
            }

            double centre = p[i];

            for (double cx = centre - coarse; cx <= centre + coarse + 1.0E-9; cx += fine) {
                if (!(cx < lo) && !(cx > hi)) {
                    double old = p[i];
                    p[i] = cx;
                    double s = score(PorpoiseSolver.Legs.of(p), height, yaw, yawAlign, pitchAlign, threshold, anti, 600, gravity, slowFalling, null);
                    if (s > best) {
                        best = s;
                    } else {
                        p[i] = old;
                    }
                }
            }
        }

        return PorpoiseSolver.Legs.of(p);
    }

    private static PorpoiseSolver.Legs measure(
        PorpoiseSolver.Legs legs,
        double height,
        float yaw,
        double yawAlign,
        double pitchAlign,
        double threshold,
        double anti,
        double gravity,
        boolean slowFalling,
        boolean full
    ) {
        double[] ground = new double[2];
        double speed = score(legs, height, yaw, yawAlign, pitchAlign, threshold, anti, 1200, gravity, slowFalling, ground);
        return legs.scored(speed, ground[0], ground[1], full);
    }

    private static double score(
        PorpoiseSolver.Legs legs,
        double height,
        float yaw,
        double yawAlign,
        double pitchAlign,
        double threshold,
        double anti,
        int ticks,
        double gravity,
        boolean slowFalling,
        double[] ground
    ) {
        double half = height / 2.0;
        boolean diving = true;
        int legTick = 0;
        float pitch = legs.pitch(true, 0, 0.0, half);
        Vec3 look = Vec3.directionFromRotation(pitch, yaw);
        Vec3 v = look.scale(0.5);
        double alt = 0.0;
        double travelledX = 0.0;
        double travelledZ = 0.0;
        double legGround = 0.0;
        double diveGround = 0.0;
        double climbGround = 0.0;
        int dives = 0;
        int climbs = 0;

        for (int t = 0; t < ticks; t++) {
            if (alt <= -half) {
                if (diving) {
                    if (t > ticks / 3) {
                        diveGround += legGround;
                        dives++;
                    }

                    legGround = 0.0;
                    legTick = 0;
                }

                diving = false;
            } else if (alt >= half) {
                if (!diving) {
                    if (t > ticks / 3) {
                        climbGround += legGround;
                        climbs++;
                    }

                    legGround = 0.0;
                    legTick = 0;
                }

                diving = true;
            }

            float wanted = legs.pitch(diving, legTick, alt, half);
            Vec3 lastLook = look;
            if (wanted != pitch) {
                pitch = wanted;
                look = Vec3.directionFromRotation(wanted, yaw);
            }

            double g = slowFalling && v.y <= 0.0 ? Math.min(gravity, 0.01) : gravity;
            Vec3 next = RideWindow.ride(v, look, lastLook, pitch, g, threshold, anti, yawAlign, pitchAlign, Double.MAX_VALUE);
            if (next == null) {
                next = RideWindow.vanillaGlide(v, look, pitch, g);
            }

            v = next;
            alt += next.y;
            travelledX += next.x;
            travelledZ += next.z;
            legGround += next.horizontalDistance();
            legTick++;
        }

        if (ground != null) {
            ground[0] = dives > 0 ? diveGround / dives : height * 4.0;
            ground[1] = climbs > 0 ? climbGround / climbs : height * 4.0;
        }

        return Math.sqrt(travelledX * travelledX + travelledZ * travelledZ) / ticks * 20.0;
    }

    private record Key(
        double height,
        int yawBucket,
        double yawAlign,
        double pitchAlign,
        double threshold,
        double anti,
        boolean asymmetric,
        boolean pump,
        double gravity,
        boolean slowFalling
    ) {
    }

    public record Legs(
        float topTurnIn,
        float[] dive,
        float bottomTurnIn,
        float climbBox,
        float climbCoast,
        float climbSwitch,
        double speed,
        double diveGround,
        double climbGround,
        boolean full
    ) {
        public Legs(
            float topTurnIn,
            float[] dive,
            float bottomTurnIn,
            float climbBox,
            float climbCoast,
            float climbSwitch,
            double speed,
            double diveGround,
            double climbGround,
            boolean full
        ) {
            if (dive != null && dive.length != 0) {
                dive = (float[])dive.clone();

                for (float pitch : dive) {
                    if (!Float.isFinite(pitch)) {
                        throw new IllegalArgumentException("nonfinite dive pitch");
                    }
                }

                this.topTurnIn = topTurnIn;
                this.dive = dive;
                this.bottomTurnIn = bottomTurnIn;
                this.climbBox = climbBox;
                this.climbCoast = climbCoast;
                this.climbSwitch = climbSwitch;
                this.speed = speed;
                this.diveGround = diveGround;
                this.climbGround = climbGround;
                this.full = full;
            } else {
                throw new IllegalArgumentException("empty dive pattern");
            }
        }

        public float[] dive() {
            return (float[])this.dive.clone();
        }

        public float pitch(boolean descending, int legTick, double rel, double half) {
            if (legTick < 0) {
                throw new IllegalArgumentException("negative leg tick");
            } else if (descending) {
                return legTick == 0 ? this.topTurnIn : this.dive[(legTick - 1) % this.dive.length];
            } else if (legTick == 0) {
                return -this.bottomTurnIn;
            } else {
                double frac = half <= 0.0 ? 1.0 : (rel + half) / (2.0 * half);
                return frac < this.climbSwitch ? -this.climbBox : -this.climbCoast;
            }
        }

        public double ground(boolean descending) {
            return descending ? this.diveGround : this.climbGround;
        }

        private static PorpoiseSolver.Legs held(float dive, float climb) {
            float[] pattern = new float[4];
            Arrays.fill(pattern, dive);
            return new PorpoiseSolver.Legs(dive, pattern, climb, climb, climb, 0.5F, 0.0, 0.0, 0.0, false);
        }

        private double[] params() {
            double[] p = new double[5 + this.dive.length];
            p[0] = this.topTurnIn;

            for (int i = 0; i < this.dive.length; i++) {
                p[1 + i] = this.dive[i];
            }

            p[1 + this.dive.length] = this.bottomTurnIn;
            p[2 + this.dive.length] = this.climbBox;
            p[3 + this.dive.length] = this.climbCoast;
            p[4 + this.dive.length] = this.climbSwitch;
            return p;
        }

        private static PorpoiseSolver.Legs of(double[] p) {
            int n = p.length - 5;
            float[] pattern = new float[n];

            for (int i = 0; i < n; i++) {
                pattern[i] = (float)p[1 + i];
            }

            return new PorpoiseSolver.Legs((float)p[0], pattern, (float)p[1 + n], (float)p[2 + n], (float)p[3 + n], (float)p[4 + n], 0.0, 0.0, 0.0, false);
        }

        private PorpoiseSolver.Legs scored(double speed, double diveGround, double climbGround, boolean full) {
            return new PorpoiseSolver.Legs(
                this.topTurnIn, this.dive, this.bottomTurnIn, this.climbBox, this.climbCoast, this.climbSwitch, speed, diveGround, climbGround, full
            );
        }
    }
}
