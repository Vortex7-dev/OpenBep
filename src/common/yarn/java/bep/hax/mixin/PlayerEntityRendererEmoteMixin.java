package bep.hax.mixin;

import bep.hax.accessor.EmotePoseAccess;
import bep.hax.util.prox.emote.EmoteApplier;
import bep.hax.util.prox.emote.EmoteEffects;
import bep.hax.util.prox.emote.EmoteEngine;
import bep.hax.util.prox.emote.EmoteInstance;
import bep.hax.util.prox.emote.EmotePose;
import bep.hax.util.prox.emote.EmotePropLayer;
import bep.hax.util.prox.emote.EmotePropModels;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.util.Identifier;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.EntityRendererFactory.Context;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({PlayerEntityRenderer.class})
public abstract class PlayerEntityRendererEmoteMixin {
    public PlayerEntityRendererEmoteMixin() {
    }

    @Inject(
        method = {"updateRenderState"},
        at = {@At("TAIL")}
    )
    private void bephax$sampleEmote(PlayerLikeEntity entity, PlayerEntityRenderState state, float partialTick, CallbackInfo ci) {
        ((EmotePoseAccess)state).bephax$setEmotePose(EmoteEngine.get().pose(entity.getUuid(), partialTick));
        ((EmotePoseAccess)state).bephax$setEmoteInstance(EmoteEngine.get().instance(entity.getUuid()));
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$addPropLayer(Context context, boolean slim, CallbackInfo ci) {
        PlayerEntityRenderer self = (PlayerEntityRenderer)(Object)this;
        self.addFeature(new EmotePropLayer(self));
    }

    @Inject(
        method = {"setupTransforms"},
        at = {@At("TAIL")}
    )
    private void bephax$applyRootBone(PlayerEntityRenderState state, MatrixStack matrices, float bodyYaw, float scale, CallbackInfo ci) {
        EmotePose pose = ((EmotePoseAccess)state).bephax$getEmotePose();
        if (pose != null) {
            EmotePose.Bone body = pose.bone("body");
            if (body != null && body.animated) {
                float weight = pose.weight();
                matrices.translate(body.x / 16.0F * weight, body.y / 16.0F * weight, body.z / 16.0F * weight);
                if (body.rotX != 0.0F || body.rotY != 0.0F || body.rotZ != 0.0F) {
                    matrices.peek().getPositionMatrix().rotateZYX(body.rotZ * weight, body.rotY * weight, body.rotX * weight);
                }
            }
        }
    }

    @Inject(
        method = {"renderArm"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;submitModelPart(Lnet/minecraft/client/model/ModelPart;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/RenderLayer;IILnet/minecraft/client/texture/Sprite;)V"
        )}
    )
    private void bephax$animateFirstPersonArm(
        MatrixStack matrices, OrderedRenderCommandQueue queue, int light, Identifier texture, ModelPart arm, boolean showSleeve, CallbackInfo ci
    ) {
        if (MeteorClient.mc.player != null) {
            EmotePose pose = EmoteEngine.get().pose(MeteorClient.mc.player.getUuid(), MeteorClient.mc.getRenderTickCounter().getTickProgress(true));
            if (pose != null) {
                PlayerEntityModel model = (PlayerEntityModel)((PlayerEntityRenderer)(Object)this).getModel();
                String bone = arm == model.leftArm ? "left_arm" : "right_arm";
                EmoteApplier.apply(pose, bone, arm);
            }
        }
    }

    @Inject(
        method = {"renderArm"},
        at = {@At("TAIL")}
    )
    private void bephax$firstPersonProp(
        MatrixStack matrices, OrderedRenderCommandQueue queue, int light, Identifier texture, ModelPart arm, boolean showSleeve, CallbackInfo ci
    ) {
        if (MeteorClient.mc.player != null) {
            EmoteInstance instance = EmoteEngine.get().instance(MeteorClient.mc.player.getUuid());
            if (instance != null && instance.dropped() == null) {
                EmoteEffects fx = instance.animation().effects();
                if (fx != null && fx.isShown(instance.ticks())) {
                    PlayerEntityModel model = (PlayerEntityModel)((PlayerEntityRenderer)(Object)this).getModel();
                    if (arm == model.leftArm == fx.leftHand()) {
                        float partial = MeteorClient.mc.getRenderTickCounter().getTickProgress(true);
                        EmotePose pose = EmoteEngine.get().pose(MeteorClient.mc.player.getUuid(), partial);
                        if (pose != null) {
                            matrices.push();
                            arm.applyTransform(matrices);
                            EmotePropLayer.anchorProp(matrices, arm, fx);
                            float weight = pose.weight() * fx.appearScale(instance.ticks() + partial);
                            matrices.scale(weight, weight, weight);
                            queue.submitModelPart(
                                EmotePropModels.get(fx.prop(), fx.isLit(instance.ticks()), instance.skin()),
                                matrices,
                                EmotePropModels.renderLayer(),
                                light,
                                OverlayTexture.DEFAULT_UV,
                                null
                            );
                            matrices.pop();
                        }
                    }
                }
            }
        }
    }
}
