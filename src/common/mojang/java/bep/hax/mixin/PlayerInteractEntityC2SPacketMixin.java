package bep.hax.mixin;

import bep.hax.util.InventoryManager;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin({ServerboundInteractPacket.class})
public class PlayerInteractEntityC2SPacketMixin implements InventoryManager.IPlayerInteractEntityC2SPacket {
    @Shadow
    @Final
    private int entityId;
    @Unique
    private boolean bepHax$isAttackPacket = false;

    public PlayerInteractEntityC2SPacketMixin() {
    }

    @Override
    public boolean isAttackPacket() {
        return this.bepHax$isAttackPacket;
    }

    @Override
    public int getTargetEntityId() {
        return this.entityId;
    }
}
