package bep.hax.util;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiPredicate;
import net.minecraft.util.math.Vec3d;

public final class TravelForecast {
    public static final int TICKS = 8;

    private TravelForecast() {
    }

    public static Vec3d step(Vec3d velocity, Vec3d look, Vec3d lastLook, float pitch, TravelForecast.Model model, boolean powered, boolean ride) {
        double gravity = model.gravity(velocity);
        if (!powered) {
            return RideWindow.predictGliding(velocity, look, pitch, gravity);
        } else {
            Vec3d vanilla = RideWindow.vanillaGlide(velocity, look, pitch, gravity);
            if (!ride) {
                return vanilla;
            } else {
                Vec3d candidate = RideWindow.rideAligned(
                    velocity, look, lastLook, pitch, gravity, Math.min(model.threshold, 1.7), model.anti, model.yawAlignment, model.pitchAlignment, model.cap
                );
                return candidate != null && candidate.dotProduct(look) > vanilla.dotProduct(look) ? candidate : vanilla;
            }
        }
    }

    public static double score(
        Vec3d velocity,
        Vec3d lastLook,
        float yaw,
        float[] pitches,
        TravelForecast.Model model,
        boolean rocketPossible,
        double lower,
        double upper,
        BiPredicate<Vec3d, Vec3d> clear
    ) {
        if (pitches.length == 8
            && finite(velocity)
            && finite(lastLook)
            && Float.isFinite(yaw)
            && Double.isFinite(model.gravity)
            && !(model.gravity < 0.0)
            && Double.isFinite(lower)
            && Double.isFinite(upper)
            && !(lower > 0.0)
            && !(upper < 0.0)) {
            double score = Double.NEGATIVE_INFINITY;

            record Segment(Vec3d at, Vec3d velocity) {
            }

            Set<Segment> checked = new HashSet<>();
            int maxBurn = rocketPossible ? 8 : 0;

            for (int burn = 0; burn <= maxBurn; burn++) {
                for (int variant = 0; variant < (burn == 0 ? 1 : 2); variant++) {
                    Vec3d at = Vec3d.ZERO;
                    Vec3d v = velocity;
                    Vec3d previousLook = lastLook;
                    int tick = 0;

                    while (tick < 8) {
                        float pitch = pitches[tick];
                        if (Float.isFinite(pitch) && !(Math.abs(pitch) > 90.0F)) {
                            Vec3d look = Vec3d.fromPolar(pitch, yaw);
                            v = step(v, look, previousLook, pitch, model, tick < burn, variant == 0);
                            Vec3d next = at.add(v);
                            if (finite(next)
                                && !(next.y < lower)
                                && !(next.y > upper)
                                && !(next.horizontalLength() > 128.0)
                                && !(Math.abs(next.y) > 128.0)
                                && (!checked.add(new Segment(at, v)) || clear.test(at, v))) {
                                at = next;
                                previousLook = look;
                                tick++;
                                continue;
                            }

                            return Double.NEGATIVE_INFINITY;
                        }

                        return Double.NEGATIVE_INFINITY;
                    }

                    if (burn == maxBurn && variant == 0) {
                        score = at.dotProduct(Vec3d.fromPolar(0.0F, yaw));
                        if (!rocketPossible) {
                            score += 4.0 * at.y;
                        }
                    }
                }
            }

            return score;
        } else {
            return Double.NEGATIVE_INFINITY;
        }
    }

    public static float[] held(float pitch) {
        float[] pitches = new float[8];
        Arrays.fill(pitches, pitch);
        return pitches;
    }

    public static boolean maySpend(int rockets, int reserve, boolean emergency) {
        return rockets > 0 && (emergency || rockets > reserve);
    }

    private static boolean finite(Vec3d v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    public record Model(double gravity, boolean slowFalling, double threshold, double anti, double yawAlignment, double pitchAlignment, double cap) {
        public double gravity(Vec3d velocity) {
            return this.slowFalling && velocity.y <= 0.0 ? Math.min(this.gravity, 0.01) : this.gravity;
        }
    }
}
