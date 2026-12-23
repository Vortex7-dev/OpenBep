package bep.hax.util;

import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.world.phys.Vec3;

/** The player's movement keys as a direction vector, read the way the steering modules need them. */
public final class InputKeys {
    private InputKeys() {
    }

    public static Vec3 movement(float yaw) {
        Vec3 vec = Vec3.ZERO;
        if (MeteorClient.mc.options.keyUp.isDown()) {
            vec = vec.add(Vec3.directionFromRotation(0.0F, yaw));
        }

        if (MeteorClient.mc.options.keyDown.isDown()) {
            vec = vec.add(Vec3.directionFromRotation(0.0F, yaw + 180.0F));
        }

        if (MeteorClient.mc.options.keyLeft.isDown()) {
            vec = vec.add(Vec3.directionFromRotation(0.0F, yaw - 90.0F));
        }

        if (MeteorClient.mc.options.keyRight.isDown()) {
            vec = vec.add(Vec3.directionFromRotation(0.0F, yaw + 90.0F));
        }

        return vec;
    }
}
