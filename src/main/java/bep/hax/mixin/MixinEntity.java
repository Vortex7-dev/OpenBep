package bep.hax.mixin;

import bep.hax.modules.ElytraBounce;
import bep.hax.modules.YCam;
import bep.hax.modules.YawLock;
import bep.hax.util.RotationUtils;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.FreeLook;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Entity.class})
public abstract class MixinEntity {
    public MixinEntity() {
    }

    @Inject(
        method = {"changeLookDirection"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void onChangeLookDirection(double cursorDeltaX, double cursorDeltaY, CallbackInfo ci) {
        if ((Object)this == MeteorClient.mc.player) {
            FreeLook freeLook = (FreeLook)Modules.get().get(FreeLook.class);
            if (freeLook == null || !freeLook.isActive()) {
                YawLock yawLock = (YawLock)Modules.get().get(YawLock.class);
                boolean yawLocked = yawLock != null && yawLock.isLocking();
                YCam yCam = (YCam)Modules.get().get(YCam.class);
                if (yCam != null && yCam.isActive()) {
                    float yawDelta = (float)(cursorDeltaX / (Double)yCam.sensitivity.get());
                    if ((Boolean)yCam.syncYaw.get()) {
                        if (!yawLocked) {
                            MeteorClient.mc.player.setYaw(MeteorClient.mc.player.getYaw() + yawDelta);
                            MeteorClient.mc.player.lastYaw += yawDelta;
                            Entity vehicle = MeteorClient.mc.player.getVehicle();
                            if (vehicle != null) {
                                vehicle.onPassengerLookAround(MeteorClient.mc.player);
                            }
                        }

                        yCam.cameraYaw = MeteorClient.mc.player.getYaw();
                    } else {
                        yCam.cameraYaw += yawDelta;
                    }

                    yCam.cameraPitch = yCam.cameraPitch + (float)(cursorDeltaY / (Double)yCam.sensitivity.get());
                    yCam.cameraPitch = MathHelper.clamp(yCam.cameraPitch, -90.0F, 90.0F);
                    ci.cancel();
                } else {
                    ElytraBounce elytraBounce = (ElytraBounce)Modules.get().get(ElytraBounce.class);
                    if (elytraBounce != null && elytraBounce.isFreePitchEnabled()) {
                        elytraBounce.cameraPitch += (float)(cursorDeltaY * 0.15);
                        elytraBounce.cameraPitch = MathHelper.clamp(elytraBounce.cameraPitch, -90.0F, 90.0F);
                        if (!yawLocked) {
                            MeteorClient.mc.player.setYaw(MeteorClient.mc.player.getYaw() + (float)(cursorDeltaX * 0.15));
                        }

                        ci.cancel();
                    } else {
                        if (yawLocked) {
                            float pitchDelta = (float)(cursorDeltaY * 0.15);
                            MeteorClient.mc
                                .player
                                .setPitch(MathHelper.clamp(MeteorClient.mc.player.getPitch() + pitchDelta, -90.0F, 90.0F));
                            MeteorClient.mc.player.lastPitch = MathHelper.clamp(MeteorClient.mc.player.lastPitch + pitchDelta, -90.0F, 90.0F);
                            ci.cancel();
                        }
                    }
                }
            }
        }
    }

    @WrapOperation(
        method = {"updateVelocity"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/Entity;getYaw()F"
        )}
    )
    private float bephax$velocityYaw(Entity entity, Operation<Float> original) {
        if ((Object)this != MeteorClient.mc.player) {
            return (Float)original.call(new Object[]{entity});
        } else {
            Float yaw = RotationUtils.getInstance().getMoveYaw();
            return yaw == null ? (Float)original.call(new Object[]{entity}) : yaw;
        }
    }

    @ModifyVariable(
        method = {"updateVelocity"},
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0
    )
    private float bephax$matchDeclaredInputMagnitude(float speed) {
        return (Object)this != MeteorClient.mc.player ? speed : speed * RotationUtils.getInstance().getMoveSpeedScale();
    }

    @WrapOperation(
        method = {"getRotationVector()Lnet/minecraft/util/math/Vec3d;"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/Entity;getYaw()F"
        )}
    )
    private float bephax$rotationVectorYaw(Entity entity, Operation<Float> original) {
        if ((Object)this != MeteorClient.mc.player) {
            return (Float)original.call(new Object[]{entity});
        } else {
            Float yaw = RotationUtils.getInstance().getMovementYaw();
            return yaw == null ? (Float)original.call(new Object[]{entity}) : yaw;
        }
    }

    @WrapOperation(
        method = {"getRotationVector()Lnet/minecraft/util/math/Vec3d;"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/Entity;getPitch()F"
        )}
    )
    private float bephax$rotationVectorPitch(Entity entity, Operation<Float> original) {
        if ((Object)this != MeteorClient.mc.player) {
            return (Float)original.call(new Object[]{entity});
        } else {
            Float pitch = RotationUtils.getInstance().getMovementPitch();
            return pitch == null ? (Float)original.call(new Object[]{entity}) : pitch;
        }
    }

    @WrapOperation(
        method = {"getRotationVec(F)Lnet/minecraft/util/math/Vec3d;"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/Entity;getYaw(F)F"
        )}
    )
    private float bephax$rotationVecYaw(Entity entity, float tickDelta, Operation<Float> original) {
        if ((Object)this != MeteorClient.mc.player) {
            return (Float)original.call(new Object[]{entity, tickDelta});
        } else {
            Float yaw = RotationUtils.getInstance().getMovementYaw();
            return yaw == null ? (Float)original.call(new Object[]{entity, tickDelta}) : yaw;
        }
    }

    @WrapOperation(
        method = {"getRotationVec(F)Lnet/minecraft/util/math/Vec3d;"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/Entity;getPitch(F)F"
        )}
    )
    private float bephax$rotationVecPitch(Entity entity, float tickDelta, Operation<Float> original) {
        if ((Object)this != MeteorClient.mc.player) {
            return (Float)original.call(new Object[]{entity, tickDelta});
        } else {
            Float pitch = RotationUtils.getInstance().getMovementPitch();
            return pitch == null ? (Float)original.call(new Object[]{entity, tickDelta}) : pitch;
        }
    }
}
