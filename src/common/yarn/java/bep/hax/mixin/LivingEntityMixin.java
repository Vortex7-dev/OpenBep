package bep.hax.mixin;

import bep.hax.modules.ElytraBounce;
import bep.hax.modules.MountFly;
import bep.hax.modules.NoJumpDelay;
import bep.hax.modules.RocketBoost;
import bep.hax.util.RotationUtils;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({LivingEntity.class})
public abstract class LivingEntityMixin {
    @Shadow
    private int jumpingCooldown;
    private Module noJumpDelayMod;
    private ElytraBounce efly;
    private RocketBoost boostModule;
    private MountFly mountFly;

    public LivingEntityMixin() {
    }

    private MountFly getMountFly() {
        if (this.mountFly == null) {
            this.mountFly = (MountFly)Modules.get().get(MountFly.class);
        }

        return this.mountFly;
    }

    private RocketBoost getBoost() {
        if (this.boostModule == null) {
            this.boostModule = (RocketBoost)Modules.get().get(RocketBoost.class);
        }

        return this.boostModule;
    }

    private Module getNoJumpDelay() {
        if (this.noJumpDelayMod == null) {
            this.noJumpDelayMod = Modules.get().get(NoJumpDelay.class);
        }

        return this.noJumpDelayMod;
    }

    private ElytraBounce getEfly() {
        if (this.efly == null) {
            this.efly = (ElytraBounce)Modules.get().get(ElytraBounce.class);
        }

        return this.efly;
    }

    @Inject(
        at = {@At("HEAD")},
        method = {"Lnet/minecraft/entity/LivingEntity;tickMovement"}
    )
    private void tickMovement(CallbackInfo ci) {
        if ((Object)this == MeteorClient.mc.player) {
            ElytraBounce eflyModule = this.getEfly();
            Module noJumpDelayModule = this.getNoJumpDelay();
            if (eflyModule != null && eflyModule.enabled() || noJumpDelayModule != null && noJumpDelayModule.isActive()) {
                this.jumpingCooldown = 0;
            }
        }
    }

    @WrapOperation(
        method = {"calcGlidingVelocity"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/LivingEntity;getPitch()F"
        )}
    )
    private float bephax$wrapGlidingPitch(LivingEntity entity, Operation<Float> original) {
        Float pitch = RotationUtils.getInstance().getMovementPitch();
        return entity == MeteorClient.mc.player && pitch != null ? pitch : (Float)original.call(new Object[]{entity});
    }

    @WrapOperation(
        method = {"travelGliding"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/LivingEntity;calcGlidingVelocity(Lnet/minecraft/util/math/Vec3d;)Lnet/minecraft/util/math/Vec3d;"
        )}
    )
    private Vec3d bephax$rocketBoost(LivingEntity entity, Vec3d oldVelocity, Operation<Vec3d> original) {
        RocketBoost boost = this.getBoost();
        if (boost != null && boost.isActive() && entity == MeteorClient.mc.player) {
            Vec3d vanilla = (Vec3d)original.call(new Object[]{entity, oldVelocity});
            Vec3d boosted = boost.glideVelocity(oldVelocity, vanilla);
            return boosted != null ? boosted : vanilla;
        } else {
            return (Vec3d)original.call(new Object[]{entity, oldVelocity});
        }
    }

    @Inject(
        method = {"travel"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$mountFlyTravel(Vec3d input, CallbackInfo ci) {
        MountFly module = this.getMountFly();
        if (module != null && module.travel((LivingEntity)(Object)this)) {
            ci.cancel();
        }
    }

    @WrapOperation(
        method = {"jump"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/LivingEntity;getYaw()F"
        )}
    )
    private float bephax$wrapSprintJumpYaw(LivingEntity entity, Operation<Float> original) {
        RotationUtils rm = RotationUtils.getInstance();
        return entity == MeteorClient.mc.player && rm.isRotating() ? rm.getRotationYaw() : (Float)original.call(new Object[]{entity});
    }
}
