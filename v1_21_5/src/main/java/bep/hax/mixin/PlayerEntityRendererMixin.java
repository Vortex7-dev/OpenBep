package bep.hax.mixin;

import bep.hax.modules.ElytraBounce;
import bep.hax.util.RotationUtils;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({PlayerEntityRenderer.class})
public abstract class PlayerEntityRendererMixin {
    public PlayerEntityRendererMixin() {
    }

    @Inject(
        method = {"updateRenderState"},
        at = {@At("TAIL")}
    )
    private void bephax$stableBouncePose(AbstractClientPlayerEntity entity, PlayerEntityRenderState state, float partialTicks, CallbackInfo ci) {
        if (entity == MeteorClient.mc.player) {
            ElytraBounce elytraBounce = (ElytraBounce)Modules.get().get(ElytraBounce.class);
            if (elytraBounce != null && elytraBounce.isBounceRenderStabilized()) {
                RotationUtils rotations = RotationUtils.getInstance();
                state.bodyYaw = MathHelper.wrapDegrees(rotations.getServerYaw());
                state.relativeHeadYaw = 0.0F;
                state.pitch = 0.0F;
                state.isGliding = true;
                state.glidingTicks = 20.0F;
                state.applyFlyingRotation = false;
                state.flyingRotation = 0.0F;
                state.limbSwingAnimationProgress = 0.0F;
                state.limbSwingAmplitude = 0.0F;
                state.leftWingPitch = (float) (Math.PI / 9);
                state.leftWingYaw = 0.0F;
                state.leftWingRoll = (float) (-Math.PI / 2);
            }
        }
    }
}
