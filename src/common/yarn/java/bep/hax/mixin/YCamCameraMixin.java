package bep.hax.mixin;

import bep.hax.modules.ControlFly;
import bep.hax.modules.ElytraBounce;
import bep.hax.modules.YCam;
import com.llamalad7.mixinextras.sugar.Local;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.FreeLook;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(
    value = {Camera.class},
    priority = 1001
)
public class YCamCameraMixin {
    public YCamCameraMixin() {
    }

    @ModifyArgs(
        method = {"update"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/Camera;setPos(DDD)V"
        )
    )
    private void modifyCameraPosition(Args args, @Local(argsOnly = true) Entity focusedEntity, @Local(argsOnly = true) float tickDelta) {
        YCam yCam = (YCam)Modules.get().get(YCam.class);
        if (yCam != null && yCam.isActive() && focusedEntity != null) {
            double x = MathHelper.lerp(tickDelta, focusedEntity.lastRenderX, focusedEntity.getX());
            double z = MathHelper.lerp(tickDelta, focusedEntity.lastRenderZ, focusedEntity.getZ());
            double y = (Double)yCam.yLevel.get();
            args.set(0, x);
            args.set(1, y);
            args.set(2, z);
        } else {
            ControlFly controlFly = ControlFly.INSTANCE;
            if (controlFly != null && controlFly.isIdleHovering() && focusedEntity != null) {
                args.set(0, controlFly.getSmoothCamX(tickDelta));
                args.set(2, controlFly.getSmoothCamZ(tickDelta));
            }
        }
    }

    @ModifyArgs(
        method = {"update"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/Camera;setRotation(FF)V"
        )
    )
    private void modifyCameraRotation(Args args, @Local(argsOnly = true) Entity focusedEntity) {
        FreeLook freeLook = (FreeLook)Modules.get().get(FreeLook.class);
        if (freeLook == null || !freeLook.isActive()) {
            YCam yCam = (YCam)Modules.get().get(YCam.class);
            if (yCam != null && yCam.isActive()) {
                args.set(0, yCam.cameraYaw);
                args.set(1, yCam.cameraPitch);
            } else {
                ElytraBounce elytraBounce = (ElytraBounce)Modules.get().get(ElytraBounce.class);
                if (elytraBounce != null && elytraBounce.isFreePitchEnabled() && focusedEntity != null) {
                    args.set(1, elytraBounce.cameraPitch);
                }
            }
        }
    }
}
