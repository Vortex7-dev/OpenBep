package bep.hax.mixin;

import bep.hax.modules.ControlFly;
import net.minecraft.client.particle.BillboardParticleSubmittable;
import net.minecraft.client.render.Camera;
import net.minecraft.client.particle.FireworksSparkParticle.Flash;
import net.minecraft.client.particle.FireworksSparkParticle.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Explosion.class, Flash.class})
public abstract class FireworksSparkParticleMixin {
    public FireworksSparkParticleMixin() {
    }

    @Inject(
        method = {"render"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$hideRocketParticles(BillboardParticleSubmittable arg, Camera camera, float f, CallbackInfo ci) {
        if (ControlFly.INSTANCE != null && ControlFly.INSTANCE.shouldHideRocketParticles()) {
            ci.cancel();
        }
    }
}
