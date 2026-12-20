package bep.hax.mixin;

import bep.hax.modules.FarmLag;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.FallingBlockEntityRenderer;
import net.minecraft.client.render.entity.state.FallingBlockEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({FallingBlockEntityRenderer.class})
public abstract class FallingBlockEntityRendererMixin {
    public FallingBlockEntityRendererMixin() {
    }

    @Inject(
        method = {"render(Lnet/minecraft/client/render/entity/state/FallingBlockEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$hideFarmFallingBlocks(
        FallingBlockEntityRenderState state,
        MatrixStack matrices,
        VertexConsumerProvider vertexConsumers,
        int light,
        CallbackInfo ci
    ) {
        if (FarmLag.skipFarmEntities()) {
            ci.cancel();
        }
    }
}
