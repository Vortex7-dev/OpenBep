package bep.hax.util.prox.emote;

import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.ModelPart;

public final class EmoteApplier {
    private EmoteApplier() {
    }

    public static void apply(EmotePose pose, String boneName, ModelPart part) {
        EmotePose.Bone bone = pose.bone(boneName);
        if (bone != null && bone.animated && part != null) {
            ModelTransform initial = part.getDefaultTransform();
            float weight = pose.weight();
            part.originX = lerp(weight, part.originX, bone.x + initial.x());
            part.originY = lerp(weight, part.originY, -bone.y + initial.y());
            part.originZ = lerp(weight, part.originZ, bone.z + initial.z());
            part.pitch = lerp(weight, part.pitch, bone.rotX);
            part.yaw = lerp(weight, part.yaw, bone.rotY + initial.yaw());
            part.roll = lerp(weight, part.roll, bone.rotZ);
        }
    }

    public static void applyCape(EmotePose pose, ModelPart part) {
        EmotePose.Bone bone = pose.bone("cape");
        if (bone != null && bone.animated && part != null) {
            float weight = pose.weight();
            part.originX = part.originX + bone.x * weight;
            part.originY = part.originY + -bone.y * weight;
            part.originZ = part.originZ + bone.z * weight;
            part.pitch = part.pitch + bone.rotX * weight;
            part.yaw = part.yaw + bone.rotY * weight;
            part.roll = part.roll + bone.rotZ * weight;
        }
    }

    private static float lerp(float weight, float from, float to) {
        return from + (to - from) * weight;
    }
}
