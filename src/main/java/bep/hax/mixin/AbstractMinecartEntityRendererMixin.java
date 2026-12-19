package bep.hax.mixin;

import bep.hax.modules.FarmLag;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.AbstractMinecartEntityRenderer;
import net.minecraft.client.render.entity.state.MinecartEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({AbstractMinecartEntityRenderer.class})
public abstract class AbstractMinecartEntityRendererMixin {
    public AbstractMinecartEntityRendererMixin() {
    }

    @Inject(
        method = {"render(Lnet/minecraft/client/render/entity/state/MinecartEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$hideFarmMinecarts(
        MinecartEntityRenderState state,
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
