package bep.hax.mixin.accessor;

import bep.hax.accessor.EntityVelocityUpdateS2CPacketAccessor;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

// 1.21.4-1.21.8 store the three velocity components as fixed-point ints (1/8000 of a block per
// tick) instead of a Vec3d, so the accessor converts on both sides.
@Mixin({EntityVelocityUpdateS2CPacket.class})
public abstract class EntityVelocityUpdateS2CPacketMixin implements EntityVelocityUpdateS2CPacketAccessor {
    @Shadow
    @Final
    private int entityId;
    @Shadow
    @Final
    @Mutable
    private int velocityX;
    @Shadow
    @Final
    @Mutable
    private int velocityY;
    @Shadow
    @Final
    @Mutable
    private int velocityZ;

    @Override
    public int getEntityId() {
        return this.entityId;
    }

    @Override
    public Vec3d getVelocity() {
        return new Vec3d((double)this.velocityX / 8000.0, (double)this.velocityY / 8000.0, (double)this.velocityZ / 8000.0);
    }

    @Override
    public void setVelocity(Vec3d velocity) {
        this.velocityX = (int)(velocity.x * 8000.0);
        this.velocityY = (int)(velocity.y * 8000.0);
        this.velocityZ = (int)(velocity.z * 8000.0);
    }
}
