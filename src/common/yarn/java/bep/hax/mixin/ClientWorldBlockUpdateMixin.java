package bep.hax.mixin;

import bep.hax.modules.FarmLag;
import net.minecraft.block.BlockState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ClientWorld.class})
public abstract class ClientWorldBlockUpdateMixin {
    public ClientWorldBlockUpdateMixin() {
    }

    @Inject(
        method = {"scheduleBlockRerenderIfNeeded(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;Lnet/minecraft/block/BlockState;)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$deferFarmBlockRerender(
        BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci
    ) {
        if (FarmLag.deferBlockRerender(pos, oldState, newState)) {
            ci.cancel();
        }
    }
}
