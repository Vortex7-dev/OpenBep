package bep.hax.util;

import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import java.util.List;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.FireworkRocketEntity;

/**
 * The fireworks currently attached to a rider. Grim's elytra prediction ends the boost at an attached
 * rocket's earliest expiry, so every module that glides looks for the same entity in the same way.
 */
public final class AttachedFirework {
    private AttachedFirework() {
    }

    public static void collect(ClientWorld world, Entity rider, List<FireworkRocketEntity> into) {
        into.clear();
        if (world == null || rider == null) {
            return;
        }

        for (Entity entity : world.getEntities()) {
            if (entity instanceof FireworkRocketEntity rocket && rocket.isAlive() && attachedTo(rocket, rider)) {
                into.add(rocket);
            }
        }
    }

    public static FireworkRocketEntity first(ClientWorld world, Entity rider) {
        if (world == null || rider == null) {
            return null;
        }

        for (Entity entity : world.getEntities()) {
            if (entity instanceof FireworkRocketEntity rocket && rocket.isAlive() && attachedTo(rocket, rider)) {
                return rocket;
            }
        }

        return null;
    }

    private static boolean attachedTo(FireworkRocketEntity rocket, Entity rider) {
        return ((FireworkRocketEntityAccessor)rocket).getAttachedToEntity() == rider;
    }
}
