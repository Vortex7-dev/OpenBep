package bep.hax.util.prox.emote;

import bep.hax.accessor.EmotePoseAccess;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.util.Arm;
import net.minecraft.util.math.Vec3d;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.model.ModelPart;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class EmotePropLayer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
    public EmotePropLayer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> context) {
        super(context);
    }

    public void render(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light, PlayerEntityRenderState state, float limbAngle, float limbDistance) {
        if (!state.invisible) {
            EmotePoseAccess access = (EmotePoseAccess)state;
            EmoteInstance instance = access.bephax$getEmoteInstance();
            EmotePose pose = access.bephax$getEmotePose();
            if (instance != null && pose != null) {
                EmoteEffects fx = instance.animation().effects();
                if (fx != null && fx.isShown(instance.ticks())) {
                    float partial = MeteorClient.mc.getRenderTickCounter().getTickProgress(true);
                    ModelPart part = EmotePropModels.get(fx.prop(), fx.isLit(instance.ticks()), instance.skin());
                    EmoteDroppedProp dropped = instance.dropped();
                    if (dropped == null || !dropped.gone()) {
                        matrices.push();
                        if (dropped != null) {
                            Vec3d p = dropped.position(partial);
                            float theta = (float)Math.toRadians(180.0F - state.bodyYaw);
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
                            matrices.multiplyPositionMatrix(new Matrix4f().scaling(-1.0F, -1.0F, 1.0F).rotateY(-theta));
                            matrices.multiply(dropped.rotation(partial));
                            matrices.scale(-1.0F, -1.0F, 1.0F);
                        } else {
                            Arm arm = fx.leftHand() ? Arm.LEFT : Arm.RIGHT;
                            PlayerEntityModel model = (PlayerEntityModel)this.getContextModel();
                            model.setArmAngle(arm, matrices);
                            anchorProp(matrices, arm == Arm.LEFT ? model.leftArm : model.rightArm, fx);
                        }

                        float weight = pose.weight() * (dropped != null ? dropped.scale(partial) : fx.appearScale(instance.ticks() + partial));
                        matrices.scale(weight, weight, weight);
                        part.render(matrices, vertexConsumers.getBuffer(EmotePropModels.renderLayer()), light, OverlayTexture.DEFAULT_UV);
                        matrices.pop();
                    }
                }
            }
        }
    }

    public static void anchorProp(MatrixStack matrices, ModelPart arm, EmoteEffects fx) {
        Vector3f offset = fx.offsetFor();
        matrices.translate(offset.x / 16.0F, offset.y / 16.0F, offset.z / 16.0F);
        if (fx.upright()) {
            matrices.multiply(new Quaternionf().rotationZYX(arm.roll, arm.yaw, arm.pitch).conjugate());
        }

        matrices.multiply(fx.rotation());
    }
}
