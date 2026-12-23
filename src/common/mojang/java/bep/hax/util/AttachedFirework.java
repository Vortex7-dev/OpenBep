package bep.hax.util;

import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * The fireworks currently attached to a rider. Grim's elytra prediction ends the boost at an attached
 * rocket's earliest expiry, so every module that glides looks for the same entity in the same way.
 */
public final class AttachedFirework {
    private AttachedFirework() {
    }

    public static void collect(ClientLevel level, Entity rider, List<FireworkRocketEntity> into) {
        into.clear();
        if (level == null || rider == null) {
            return;
        }

        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof FireworkRocketEntity rocket && rocket.isAlive() && attachedTo(rocket, rider)) {
                into.add(rocket);
            }
        }
    }

    public static FireworkRocketEntity first(ClientLevel level, Entity rider) {
        if (level == null || rider == null) {
            return null;
        }

        for (Entity entity : level.entitiesForRendering()) {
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
