package bep.hax.mixin;

import bep.hax.modules.FarmLag;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.ParticleEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// The spawn entry point is called addParticle before 1.21.5 and from 1.21.11 on; 1.21.5 to 1.21.8
// name it addParticleClient.
@Mixin({ClientWorld.class})
public abstract class ClientWorldParticleMixin {
    public ClientWorldParticleMixin() {
    }

    @Inject(
        method = {"addParticleClient(Lnet/minecraft/particle/ParticleEffect;ZZDDDDDD)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$skipFarmParticles(
        ParticleEffect effect,
        boolean force,
        boolean important,
        double x,
        double y,
        double z,
        double velocityX,
        double velocityY,
        double velocityZ,
        CallbackInfo ci
    ) {
        if (FarmLag.skipParticles(effect)) {
            ci.cancel();
        }
    }
}
