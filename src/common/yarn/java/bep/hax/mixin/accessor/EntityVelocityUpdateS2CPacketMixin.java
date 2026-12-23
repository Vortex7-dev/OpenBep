package bep.hax.mixin.accessor;

import bep.hax.accessor.EntityVelocityUpdateS2CPacketAccessor;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

@Mixin({EntityVelocityUpdateS2CPacket.class})
public abstract class EntityVelocityUpdateS2CPacketMixin implements EntityVelocityUpdateS2CPacketAccessor {
    @Shadow
    @Final
    private int entityId;
    @Shadow
    @Final
    @Mutable
    private Vec3d velocity;

    @Override
    public int getEntityId() {
        return this.entityId;
    }

    @Override
    public Vec3d getVelocity() {
        return this.velocity;
    }

    @Override
    public void setVelocity(Vec3d velocity) {
        this.velocity = velocity;
    }
}
