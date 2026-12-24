package bep.hax.util.prox.emote;

import bep.hax.util.LogUtil;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class EmoteEffectsRunner {
    private static final Vector3f MOUTH = new Vector3f(0.0F, -2.5F, -4.2F);
    private static final Set<String> BAD_SOUNDS = new HashSet<>();
    private static final Set<String> BAD_PARTICLES = new HashSet<>();
    private static final Map<String, ParticleOptions> PARTICLES = new HashMap<>();

    private EmoteEffectsRunner() {
    }

    public static void tick() {
        if (MeteorClient.mc.level != null && MeteorClient.mc.player != null) {
            EmoteEngine engine = EmoteEngine.get();

            for (UUID uuid : engine.players()) {
                EmoteInstance instance = engine.instance(uuid);
                if (instance != null) {
                    EmoteEffects effects = instance.animation().effects();
                    if (effects != null) {
                        Player player = MeteorClient.mc.level.getPlayerByUUID(uuid);
                        if (player != null) {
                            try {
                                run(player, instance, effects);
                            } catch (Throwable effectError) {
                                LogUtil.warn("Emote effect failed for " + instance.animation().name() + ": " + effectError, "ProxChat");
                            }
                        }
                    }
                }
            }
        }
    }

    private static void run(Player player, EmoteInstance instance, EmoteEffects fx) {
        EmoteDroppedProp dropped = instance.dropped();
        if (dropped != null) {
            dropped.tick();
        }

        if (!instance.fadingOut()) {
            long seed = player.getUUID().getLeastSignificantBits();
            if (fx.prop() != null && instance.skin() < 0) {
                instance.swapSkin(seed, fx.prop().skins);
            }

            EmotePose pose = instance.sample(0.0F);
            Vec3 origin = player.position();
            float bodyYaw = player.yBodyRot;
            float tick = instance.ticks();
            if (fx.prop() != null && dropped == null && fx.dropTick() >= 0.0F && tick >= fx.dropTick()) {
                dropped = instance.crossed(fx.dropTick()) ? drop(player, pose, origin, bodyYaw, fx) : replayDrop(player, instance, origin, bodyYaw, fx);
                instance.setDropped(dropped);
            }

            for (EmoteEffects.Event event : fx.events()) {
                if (instance.crossed(event.tick())) {
                    if (event.puff() > 0 || event.cloud() > 0) {
                        exhale(player, pose, origin, bodyYaw, event);
                    }

                    if (event.particle() != null && event.count() > 0) {
                        burst(player, pose, origin, bodyYaw, fx, dropped, tick, event);
                    }

                    if (event.sound() != null) {
                        play(player, event);
                    }

                    if (event.swap() && fx.prop() != null) {
                        instance.swapSkin(seed, fx.prop().skins);
                    }
                }
            }

            if (fx.prop() != null && (dropped == null || !dropped.gone())) {
                if (fx.wispInterval() > 0 && fx.isLit(tick) && (int)tick % fx.wispInterval() == 0) {
                    Vec3 ember;
                    if (dropped != null) {
                        ember = dropped.emberPosition(fx.prop());
                    } else {
                        EmoteEffectsRunner.Frame frame = propFrame(pose, fx);
                        Vector3f tip = frame.rotation().transform(new Vector3f(fx.prop().emberX, fx.prop().emberY, fx.prop().emberZ)).add(frame.origin());
                        ember = modelToWorld(origin, bodyYaw, tip);
                    }

                    wisp(ember, fx.prop().steam);
                }
            }
        }
    }

    private static EmoteEffectsRunner.Frame propFrame(EmotePose pose, EmoteEffects fx) {
        EmotePose.Bone arm = pose.bone(fx.leftHand() ? "left_arm" : "right_arm");
        Vector3f pivot = new Vector3f(fx.leftHand() ? 5.0F : -5.0F, 2.0F, 0.0F);
        Quaternionf armRot = new Quaternionf();
        if (arm != null && arm.animated) {
            pivot.add(arm.x, -arm.y, arm.z);
            armRot.rotationZYX(arm.rotZ, arm.rotY, arm.rotX);
        }

        Vector3f anchor = armRot.transform(fx.offsetFor()).add(pivot);
        Quaternionf rotation = fx.upright() ? new Quaternionf(fx.rotation()) : armRot.mul(fx.rotation(), new Quaternionf());
        return new EmoteEffectsRunner.Frame(anchor, rotation);
    }

    private static EmoteEffectsRunner.Mouth mouth(Player player, EmotePose pose, Vec3 origin, float bodyYaw) {
        EmotePose.Bone head = pose.bone("head");
        Quaternionf headRot = new Quaternionf();
        float headY = 0.0F;
        if (head != null && head.animated) {
            headRot.rotationZYX(head.rotZ, head.rotY, head.rotX);
            headY = -head.y;
        } else {
            headRot.rotationZYX(0.0F, (float)Math.toRadians(player.getYHeadRot() - bodyYaw), (float)Math.toRadians(player.getXRot()));
        }

        Vector3f mouthModel = headRot.transform(new Vector3f(MOUTH)).add(0.0F, headY, 0.0F);
        Vec3 at = modelToWorld(origin, bodyYaw, mouthModel);
        Vec3 dir = modelDirToWorld(bodyYaw, headRot.transform(new Vector3f(0.0F, 0.0F, -1.0F)));
        return new EmoteEffectsRunner.Mouth(at, dir);
    }

    private static void exhale(Player player, EmotePose pose, Vec3 origin, float bodyYaw, EmoteEffects.Event event) {
        EmoteEffectsRunner.Mouth mouth = mouth(player, pose, origin, bodyYaw);
        Vec3 dir = mouth.dir();
        ThreadLocalRandom random = ThreadLocalRandom.current();

        for (int i = 0; i < event.puff(); i++) {
            Vec3 at = mouth.at().add(dir.scale(0.12 + random.nextDouble() * 0.08)).add(jitter(random, 0.03));
            Vec3 vel = dir.scale(0.03 + random.nextDouble() * 0.035).add(jitter(random, 0.012)).add(0.0, 0.008, 0.0);
            MeteorClient.mc
                .level
                .addParticle(ParticleTypes.WHITE_SMOKE, at.x, at.y, at.z, vel.x, vel.y, vel.z);
        }

        for (int i = 0; i < event.cloud(); i++) {
            Vec3 at = mouth.at().add(dir.scale(0.25 + random.nextDouble() * 0.15)).add(jitter(random, 0.05));
            Vec3 vel = dir.scale(0.015 + random.nextDouble() * 0.01).add(0.0, 0.012, 0.0);
            MeteorClient.mc
                .level
                .addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y, at.z, vel.x, vel.y, vel.z);
        }
    }

    private static void burst(
        Player player, EmotePose pose, Vec3 origin, float bodyYaw, EmoteEffects fx, EmoteDroppedProp dropped, float tick, EmoteEffects.Event event
    ) {
        ParticleOptions particle = particle(event.particle());
        if (particle != null) {
            Vec3 at;
            if (dropped != null && !dropped.gone()) {
                at = dropped.position(0.0F);
            } else if (fx.prop() != null && fx.isShown(tick)) {
                at = modelToWorld(origin, bodyYaw, propFrame(pose, fx).origin());
            } else {
                at = mouth(player, pose, origin, bodyYaw).at();
            }

            ThreadLocalRandom random = ThreadLocalRandom.current();

            for (int i = 0; i < event.count(); i++) {
                Vec3 p = at.add(jitter(random, 0.15)).add(0.0, 0.05, 0.0);
                MeteorClient.mc
                    .level
                    .addParticle(
                        particle,
                        p.x,
                        p.y,
                        p.z,
                        (random.nextDouble() - 0.5) * 0.02,
                        0.02 + random.nextDouble() * 0.02,
                        (random.nextDouble() - 0.5) * 0.02
                    );
            }
        }
    }

    private static ParticleOptions particle(String name) {
        ParticleOptions cached = PARTICLES.get(name);
        if (cached != null) {
            return cached;
        } else if (BAD_PARTICLES.contains(name)) {
            return null;
        } else {
            Identifier id = Identifier.tryParse(name);
            if ((id == null ? null : (ParticleType)BuiltInRegistries.PARTICLE_TYPE.getOptional(id).orElse(null)) instanceof ParticleOptions options) {
                PARTICLES.put(name, options);
                return options;
            } else {
                BAD_PARTICLES.add(name);
                LogUtil.warn("Emote particle is unknown or needs data: " + name, "ProxChat");
                return null;
            }
        }
    }

    private static void wisp(Vec3 ember, boolean steam) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Vec3 at = ember.add(jitter(random, 0.01));
        MeteorClient.mc
            .level
            .addParticle(
                steam ? ParticleTypes.WHITE_SMOKE : ParticleTypes.SMOKE,
                at.x,
                at.y,
                at.z,
                (random.nextDouble() - 0.5) * 0.006,
                0.012 + random.nextDouble() * 0.006,
                (random.nextDouble() - 0.5) * 0.006
            );
    }

    private static void play(Player player, EmoteEffects.Event event) {
        Identifier id = Identifier.tryParse(event.sound());
        if (id == null) {
            if (BAD_SOUNDS.add(event.sound())) {
                LogUtil.warn("Emote sound id is invalid: " + event.sound(), "ProxChat");
            }
        } else {
            MeteorClient.mc.level.playLocalSound(player, SoundEvent.createVariableRangeEvent(id), SoundSource.PLAYERS, event.volume(), event.pitch());
        }
    }

    private static EmoteDroppedProp drop(Player player, EmotePose pose, Vec3 origin, float bodyYaw, EmoteEffects fx) {
        EmoteEffectsRunner.Frame frame = propFrame(pose, fx);
        Vec3 pos = modelToWorld(origin, bodyYaw, frame.origin());
        float theta = (float)Math.toRadians(180.0F - bodyYaw);
        Matrix3f world = new Matrix3f().rotationY(theta).scale(-1.0F, -1.0F, 1.0F).mul(new Matrix3f().rotation(frame.rotation())).scale(-1.0F, -1.0F, 1.0F);
        Quaternionf rotation = world.getNormalizedRotation(new Quaternionf());
        double yaw = Math.toRadians(bodyYaw);
        Vec3 forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
        Vector3f toss = fx.toss();
        Vec3 vel = forward.scale(toss.x).add(0.0, toss.y, 0.0).add(right.scale(toss.z));
        return new EmoteDroppedProp(pos, vel, rotation, player.getY(), fx.prop(), fx);
    }

    private static EmoteDroppedProp replayDrop(Player player, EmoteInstance instance, Vec3 origin, float bodyYaw, EmoteEffects fx) {
        EmotePose atDrop = new EmotePose();
        atDrop.sample(instance.animation(), fx.dropTick(), false);
        EmoteDroppedProp dropped = drop(player, atDrop, origin, bodyYaw, fx);
        int elapsed = Math.min((int)(instance.ticks() - fx.dropTick()), 64);

        for (int i = 0; i < elapsed; i++) {
            dropped.tick();
        }

        return dropped;
    }

    private static Vec3 modelToWorld(Vec3 origin, float bodyYaw, Vector3f model) {
        double theta = Math.toRadians(180.0F - bodyYaw);
        double c = Math.cos(theta);
        double s = Math.sin(theta);
        double x = -model.x / 16.0;
        double y = 1.501 - model.y / 16.0;
        double z = model.z / 16.0;
        return new Vec3(origin.x + x * c + z * s, origin.y + y, origin.z - x * s + z * c);
    }

    private static Vec3 modelDirToWorld(float bodyYaw, Vector3f dir) {
        double theta = Math.toRadians(180.0F - bodyYaw);
        double c = Math.cos(theta);
        double s = Math.sin(theta);
        double x = -dir.x;
        double y = -dir.y;
        double z = dir.z;
        return new Vec3(x * c + z * s, y, -x * s + z * c);
    }

    private static Vec3 jitter(ThreadLocalRandom random, double amount) {
        return new Vec3((random.nextDouble() - 0.5) * 2.0 * amount, (random.nextDouble() - 0.5) * 2.0 * amount, (random.nextDouble() - 0.5) * 2.0 * amount);
    }

    private record Frame(Vector3f origin, Quaternionf rotation) {
    }

    private record Mouth(Vec3 at, Vec3 dir) {
    }
}
