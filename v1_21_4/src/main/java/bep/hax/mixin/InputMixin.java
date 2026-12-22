package bep.hax.mixin;

import bep.hax.accessor.InputAccessor;
import net.minecraft.client.input.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

// 1.21.4 keeps the two move axes as floats on Input and only folds them into a Vec2f inside
// getMovementInput(), so the accessor reads and writes those fields directly. From 1.21.5 the
// shared mixin shadows the single Vec2f movementVector instead.
@Mixin({Input.class})
public abstract class InputMixin implements InputAccessor {
    @Shadow
    public float movementSideways;
    @Shadow
    public float movementForward;

    public InputMixin() {
    }

    @Override
    public float getMovementForward() {
        return this.movementForward;
    }

    @Override
    public void setMovementForward(float value) {
        this.movementForward = value;
    }

    @Override
    public float getMovementSideways() {
        return this.movementSideways;
    }

    @Override
    public void setMovementSideways(float value) {
        this.movementSideways = value;
    }
}
