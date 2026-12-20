package bep.hax.mixin;

import bep.hax.accessor.InputAccessor;
import net.minecraft.util.math.Vec2f;
import net.minecraft.client.input.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin({Input.class})
public abstract class InputMixin implements InputAccessor {
    @Shadow
    public Vec2f movementVector;
    @Unique
    private float bephax$overrideForward = Float.NaN;
    @Unique
    private float bephax$overrideSideways = Float.NaN;

    public InputMixin() {
    }

    @Override
    public float getMovementForward() {
        if (!Float.isNaN(this.bephax$overrideForward)) {
            return this.bephax$overrideForward;
        } else {
            return this.movementVector != null ? this.movementVector.y : 0.0F;
        }
    }

    @Override
    public void setMovementForward(float value) {
        this.bephax$overrideForward = value;
        this.applyOverrides();
    }

    @Override
    public float getMovementSideways() {
        if (!Float.isNaN(this.bephax$overrideSideways)) {
            return this.bephax$overrideSideways;
        } else {
            return this.movementVector != null ? this.movementVector.x : 0.0F;
        }
    }

    @Override
    public void setMovementSideways(float value) {
        this.bephax$overrideSideways = value;
        this.applyOverrides();
    }

    @Unique
    private void applyOverrides() {
        if (this.movementVector != null) {
            float sideways = Float.isNaN(this.bephax$overrideSideways) ? this.movementVector.x : this.bephax$overrideSideways;
            float forward = Float.isNaN(this.bephax$overrideForward) ? this.movementVector.y : this.bephax$overrideForward;
            if (!Float.isNaN(this.bephax$overrideSideways) && !Float.isNaN(this.bephax$overrideForward)) {
                float length = (float)Math.sqrt(sideways * sideways + forward * forward);
                if (length > 1.0E-4) {
                    sideways /= length;
                    forward /= length;
                }
            }

            this.movementVector = new Vec2f(sideways, forward);
            this.bephax$overrideForward = Float.NaN;
            this.bephax$overrideSideways = Float.NaN;
        }
    }
}
