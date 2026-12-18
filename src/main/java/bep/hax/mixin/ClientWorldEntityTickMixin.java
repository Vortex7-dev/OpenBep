package bep.hax.mixin;

import bep.hax.modules.FarmLag;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ClientWorld.class})
public abstract class ClientWorldEntityTickMixin {
    public ClientWorldEntityTickMixin() {
    }

    @Inject(
        method = {"tickEntity(Lnet/minecraft/entity/Entity;)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$skipIdleFarmEntityTick(Entity entity, CallbackInfo ci) {
        if (FarmLag.skipEntityTick(entity)) {
            ci.cancel();
        }
    }
}
