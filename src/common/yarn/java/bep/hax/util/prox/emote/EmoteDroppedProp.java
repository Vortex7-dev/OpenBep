package bep.hax.util.prox.emote;

import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class EmoteDroppedProp {
    private static final double REST_HEIGHT = 0.02;
    private static final float TUMBLE_RATE = 25.0F;
    private static final float FADE_TICKS = 8.0F;
    private final Quaternionf initial;
    private final Vector3f tumbleAxis;
    private final double groundY;
    private final float lieRoll;
    private final double gravity;
    private final float spin;
    private final float grow;
    private final float vanish;
    private Vec3d pos;
    private Vec3d prevPos;
    private Vec3d vel;
    private float tumble;
    private int age;
    private boolean landed;
    private float landYaw;

    public EmoteDroppedProp(Vec3d pos, Vec3d vel, Quaternionf initial, double groundY, EmotePropKind kind, EmoteEffects fx) {
        this.pos = pos;
        this.prevPos = pos;
        this.vel = vel;
        this.initial = initial;
        this.groundY = groundY;
        this.lieRoll = kind.lieRoll;
        this.gravity = fx.gravity();
        this.spin = fx.spin();
        this.grow = fx.grow();
        this.vanish = fx.vanish();
        Vector3f horizontal = new Vector3f((float)vel.x, 0.0F, (float)vel.z);
        this.tumbleAxis = horizontal.lengthSquared() < 1.0E-6F ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(0.0F, 1.0F, 0.0F).cross(horizontal).normalize();
    }

    public void tick() {
        this.prevPos = this.pos;
        this.age++;
        if (!this.landed) {
            this.vel = this.vel.add(0.0, -this.gravity, 0.0);
            Vec3d next = this.pos.add(this.vel);
            this.tumble += 25.0F;
            if (this.gravity > 0.0 && next.y <= this.groundY + 0.02) {
                this.landed = true;
                this.landYaw = (float)Math.toDegrees(Math.atan2(-this.vel.x, this.vel.z)) + 70.0F;
                next = new Vec3d(next.x, this.groundY + 0.02, next.z);
                this.vel = Vec3d.ZERO;
            }

            this.pos = next;
        }
    }

    public Vec3d position(float partialTick) {
        return this.landed ? this.pos : this.prevPos.lerp(this.pos, partialTick);
    }

    public boolean gone() {
        return this.vanish >= 0.0F && this.age >= this.vanish;
    }

    public float scale(float partialTick) {
        float t = this.age + partialTick;
        float scale = 1.0F + this.grow * t;
        if (this.vanish >= 0.0F) {
            scale *= Math.clamp((this.vanish - t) / 8.0F, 0.0F, 1.0F);
        }

        return scale;
    }

    public Quaternionf rotation(float partialTick) {
        if (this.landed) {
            return new Quaternionf().rotationY((float)Math.toRadians(this.landYaw)).rotateX((float)Math.toRadians(this.lieRoll));
        } else {
            return !Float.isNaN(this.spin)
                ? new Quaternionf().rotationY((float)Math.toRadians(this.spin * (this.age + partialTick))).mul(this.initial)
                : new Quaternionf().rotationAxis((float)Math.toRadians(this.tumble + partialTick * 25.0F), this.tumbleAxis).mul(this.initial);
        }
    }

    public Vec3d emberPosition(EmotePropKind kind) {
        Vector3f ember = new Vector3f(kind.emberX, kind.emberY, kind.emberZ).mul(-1.0F, -1.0F, 1.0F).div(16.0F);
        this.rotation(0.0F).transform(ember);
        return this.pos.add(ember.x, ember.y, ember.z);
    }
}
