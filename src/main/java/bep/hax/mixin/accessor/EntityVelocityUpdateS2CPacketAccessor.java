package bep.hax.mixin.accessor;

import net.minecraft.util.math.Vec3d;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({EntityVelocityUpdateS2CPacket.class})
public interface EntityVelocityUpdateS2CPacketAccessor {
    @Accessor("entityId")
    int getEntityId();

    @Accessor("velocity")
    Vec3d getVelocity();

    @Mutable
    @Accessor("velocity")
    void setVelocity(Vec3d velocity);
}
