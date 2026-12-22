package bep.hax.mixin.accessor;

import net.minecraft.util.math.Vec3d;

public interface EntityVelocityUpdateS2CPacketAccessor {
    int getEntityId();

    Vec3d getVelocity();

    void setVelocity(Vec3d velocity);
}
