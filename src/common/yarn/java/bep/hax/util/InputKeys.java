package bep.hax.util;

import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.util.math.Vec3d;

/** The player's movement keys as a direction vector, read the way the steering modules need them. */
public final class InputKeys {
    private InputKeys() {
    }

    public static Vec3d movement(float yaw) {
        Vec3d vec = Vec3d.ZERO;
        if (MeteorClient.mc.options.forwardKey.isPressed()) {
            vec = vec.add(Vec3d.fromPolar(0.0F, yaw));
        }

        if (MeteorClient.mc.options.backKey.isPressed()) {
            vec = vec.add(Vec3d.fromPolar(0.0F, yaw + 180.0F));
        }

        if (MeteorClient.mc.options.leftKey.isPressed()) {
            vec = vec.add(Vec3d.fromPolar(0.0F, yaw - 90.0F));
        }

        if (MeteorClient.mc.options.rightKey.isPressed()) {
            vec = vec.add(Vec3d.fromPolar(0.0F, yaw + 90.0F));
        }

        return vec;
    }
}
