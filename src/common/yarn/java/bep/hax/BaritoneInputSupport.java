package bep.hax;

import bep.hax.accessor.InputAccessor;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.math.Vec2f;
import net.minecraft.client.input.Input;

public final class BaritoneInputSupport {
    static final String PROVIDER = "baritone.utils.PlayerMovementInput";

    private BaritoneInputSupport() {
    }

    public static void afterTick(Input input) {
        if (isBaritoneInput(input.getClass())) {
            normalize(input);
        }
    }

    static boolean isBaritoneInput(Class<?> type) {
        return type.getName().equals("baritone.utils.PlayerMovementInput");
    }

    static void normalize(Input input) {
        Vec2f raw = movementVector(input.playerInput);
        InputAccessor movement = (InputAccessor)input;
        movement.setMovementSideways(raw.x);
        movement.setMovementForward(raw.y);
    }

    public static Vec2f movementVector(PlayerInput keys) {
        float sideways = (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0);
        float forward = (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0);
        return new Vec2f(sideways, forward).normalize();
    }
}
