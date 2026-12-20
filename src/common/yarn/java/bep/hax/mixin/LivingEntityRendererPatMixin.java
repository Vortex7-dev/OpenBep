package bep.hax.mixin;

import bep.hax.accessor.PatEntityIdAccess;
import bep.hax.modules.Proximity;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({LivingEntityRenderer.class})
public abstract class LivingEntityRendererPatMixin {
    public LivingEntityRendererPatMixin() {
    }

    @Inject(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/util/math/MatrixStack;scale(FFF)V",
            ordinal = 0
        )}
    )
    private void bephax$applyPatSquish(LivingEntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera, CallbackInfo ci) {
        int id = ((PatEntityIdAccess)state).bephax$getPatEntityId();
        if (id != -1) {
            float squish = Proximity.getSquish(id, state.height);
            if (squish != 1.0F) {
                matrices.scale(1.0F, squish, 1.0F);
            }
        }
    }
}
