package bep.hax.mixin;

import bep.hax.modules.MountFly;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({AbstractBoat.class})
public abstract class AbstractBoatMixin {
    @Unique
    private MountFly bephax$mountFly;

    public AbstractBoatMixin() {
    }

    @WrapOperation(
        method = {"tick"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/vehicle/boat/AbstractBoat;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"
        )}
    )
    private void bephax$mountFlyMove(AbstractBoat boat, MoverType type, Vec3 delta, Operation<Void> original) {
        if (this.bephax$mountFly == null) {
            this.bephax$mountFly = (MountFly)Modules.get().get(MountFly.class);
        }

        if (this.bephax$mountFly == null || !this.bephax$mountFly.driveBoat(boat)) {
            original.call(new Object[]{boat, type, delta});
        }
    }

    @WrapOperation(
        method = {"controlBoat"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/vehicle/boat/AbstractBoat;setPaddleState(ZZ)V"
        )}
    )
    private void bephax$mountFlyNoPaddles(AbstractBoat boat, boolean left, boolean right, Operation<Void> original) {
        if (MountFly.stillsPaddles()) {
            original.call(new Object[]{boat, false, false});
        } else {
            original.call(new Object[]{boat, left, right});
        }
    }
}
