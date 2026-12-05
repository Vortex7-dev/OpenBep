package bep.hax.mixin;

import bep.hax.accessor.EmotePoseAccess;
import bep.hax.util.prox.emote.EmotePose;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.feature.ElytraFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ElytraFeatureRenderer.class})
public abstract class ElytraFeatureRendererEmoteMixin<S extends BipedEntityRenderState, M extends EntityModel<S>> extends FeatureRenderer<S, M> {
    private ElytraFeatureRendererEmoteMixin(FeatureRendererContext<S, M> context) {
        super(context);
    }

    @Inject(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/entity/equipment/EquipmentRenderer;render(Lnet/minecraft/client/render/entity/equipment/EquipmentModel$LayerType;Lnet/minecraft/registry/RegistryKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;ILnet/minecraft/util/Identifier;II)V"
        )}
    )
    private void bephax$followAnimatedChest(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, S state, float yRot, float xRot, CallbackInfo ci) {
        if (state instanceof EmotePoseAccess access) {
            EmotePose pose = access.bephax$getEmotePose();
            if (pose != null && this.getContextModel() instanceof PlayerEntityModel playerModel) {
                playerModel.body.applyTransform(matrices);
                EmotePose.Bone cape = pose.bone("cape");
                if (cape != null && cape.animated) {
                    float weight = pose.weight();
                    matrices.translate(0.0F, 0.0F, 0.125F);
                    matrices.translate(cape.x * weight / 16.0F, -cape.y * weight / 16.0F, cape.z * weight / 16.0F);
                    matrices.peek().getPositionMatrix().rotateZYX(cape.rotZ * weight, cape.rotY * weight, cape.rotX * weight);
                    matrices.translate(0.0F, 0.0F, -0.125F);
                }
            }
        }
    }
}
