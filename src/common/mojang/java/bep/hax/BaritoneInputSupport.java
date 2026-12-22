package bep.hax;

import bep.hax.accessor.InputAccessor;
import net.minecraft.client.player.ClientInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;

public final class BaritoneInputSupport {
    static final String PROVIDER = "baritone.utils.PlayerMovementInput";

    private BaritoneInputSupport() {
    }

    public static void afterTick(ClientInput input) {
        if (isBaritoneInput(input.getClass())) {
            normalize(input);
        }
    }

    static boolean isBaritoneInput(Class<?> type) {
        return type.getName().equals("baritone.utils.PlayerMovementInput");
    }

    static void normalize(ClientInput input) {
        Vec2 raw = movementVector(input.keyPresses);
        InputAccessor movement = (InputAccessor)input;
        movement.setMovementSideways(raw.x);
        movement.setMovementForward(raw.y);
    }

    public static Vec2 movementVector(Input keys) {
        float sideways = (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0);
        float forward = (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0);
        return new Vec2(sideways, forward).normalized();
    }
}
