package bep.hax.mixin;

import bep.hax.modules.FarmLag;
import net.minecraft.client.render.block.entity.PistonBlockEntityRenderer;
import net.minecraft.block.entity.PistonBlockEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({PistonBlockEntityRenderer.class})
public abstract class PistonBlockEntityRendererMixin {
    public PistonBlockEntityRendererMixin() {
    }

    @Inject(
        // 1.21.4 renders from the block entity itself: the camera position argument only appears on 1.21.5.
        method = {"render(Lnet/minecraft/block/entity/PistonBlockEntity;FLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;II)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$hidePistonAnimation(
        PistonBlockEntity entity,
        float tickDelta,
        MatrixStack matrices,
        VertexConsumerProvider vertexConsumers,
        int light,
        int overlay,
        CallbackInfo ci
    ) {
        if (FarmLag.skipPistonAnimation()) {
            ci.cancel();
        }
    }
}
