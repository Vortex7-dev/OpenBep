package bep.hax.mixin;

import bep.hax.modules.MountFly;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.entity.vehicle.AbstractBoatEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({AbstractBoatEntity.class})
public abstract class AbstractBoatMixin {
    @Unique
    private MountFly bephax$mountFly;

    public AbstractBoatMixin() {
    }

    @WrapOperation(
        method = {"tick"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/vehicle/AbstractBoatEntity;move(Lnet/minecraft/entity/MovementType;Lnet/minecraft/util/math/Vec3d;)V"
        )}
    )
    private void bephax$mountFlyMove(AbstractBoatEntity boat, MovementType type, Vec3d delta, Operation<Void> original) {
        if (this.bephax$mountFly == null) {
            this.bephax$mountFly = (MountFly)Modules.get().get(MountFly.class);
        }

        if (this.bephax$mountFly == null || !this.bephax$mountFly.driveBoat(boat)) {
            original.call(new Object[]{boat, type, delta});
        }
    }

    @WrapOperation(
        method = {"updatePaddles"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/vehicle/AbstractBoatEntity;setPaddlesMoving(ZZ)V"
        )}
    )
    private void bephax$mountFlyNoPaddles(AbstractBoatEntity boat, boolean left, boolean right, Operation<Void> original) {
        if (MountFly.stillsPaddles()) {
            original.call(new Object[]{boat, false, false});
        } else {
            original.call(new Object[]{boat, left, right});
        }
    }
}
