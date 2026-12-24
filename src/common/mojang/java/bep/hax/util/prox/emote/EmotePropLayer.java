package bep.hax.util.prox.emote;

import bep.hax.accessor.EmotePoseAccess;
import bep.hax.util.BepCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class EmotePropLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    public EmotePropLayer(RenderLayerParent<AvatarRenderState, PlayerModel> context) {
        super(context);
    }

    @Override
    public void submit(PoseStack matrices, SubmitNodeCollector queue, int light, AvatarRenderState state, float limbAngle, float limbDistance) {
        if (!state.isInvisible) {
            EmotePoseAccess access = (EmotePoseAccess)state;
            EmoteInstance instance = access.bephax$getEmoteInstance();
            EmotePose pose = access.bephax$getEmotePose();
            if (instance != null && pose != null) {
                EmoteEffects fx = instance.animation().effects();
                if (fx != null && fx.isShown(instance.ticks())) {
                    float partial = MeteorClient.mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
                    ModelPart part = EmotePropModels.get(fx.prop(), fx.isLit(instance.ticks()), instance.skin());
                    EmoteDroppedProp dropped = instance.dropped();
                    if (dropped == null || !dropped.gone()) {
                        matrices.pushPose();
                        if (dropped != null) {
                            Vec3 p = dropped.position(partial);
                            float theta = (float)Math.toRadians(180.0F - state.bodyRot);
                            Vector3f local = new Matrix3f()
                                .scaling(-1.0F, -1.0F, 1.0F)
                                .rotateY(-theta)
                                .transform(
                                    new Vector3f(
                                        (float)(p.x - state.x),
                                        (float)(p.y - state.y),
                                        (float)(p.z - state.z)
                                    )
                                );
                            matrices.translate(local.x, local.y + 1.501F, local.z);
                            matrices.mulPose(new Matrix4f().scaling(-1.0F, -1.0F, 1.0F).rotateY(-theta));
                            BepCompat.rotate(matrices, dropped.rotation(partial));
                            matrices.scale(-1.0F, -1.0F, 1.0F);
                        } else {
                            HumanoidArm arm = fx.leftHand() ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
                            PlayerModel model = (PlayerModel)this.getParentModel();
                            model.translateToHand(state, arm, matrices);
                            anchorProp(matrices, model.getArm(arm), fx);
                        }

                        float weight = pose.weight() * (dropped != null ? dropped.scale(partial) : fx.appearScale(instance.ticks() + partial));
                        matrices.scale(weight, weight, weight);
                        queue.submitModelPart(part, matrices, EmotePropModels.renderLayer(), light, OverlayTexture.NO_OVERLAY, null);
                        matrices.popPose();
                    }
                }
            }
        }
    }

    public static void anchorProp(PoseStack matrices, ModelPart arm, EmoteEffects fx) {
        Vector3f offset = fx.offsetFor();
        matrices.translate(offset.x / 16.0F, offset.y / 16.0F, offset.z / 16.0F);
        if (fx.upright()) {
            BepCompat.rotate(matrices, new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot).conjugate());
        }

        BepCompat.rotate(matrices, fx.rotation());
    }
}
