package bep.hax.mixin;

import bep.hax.BaritoneInputSupport;
import bep.hax.accessor.InputAccessor;
import bep.hax.managers.DeepSwapManager;
import bep.hax.modules.ElytraBounce;
import bep.hax.modules.MountFly;
import bep.hax.util.VelocityFreeze;
import bep.hax.util.InputJumpOverride;
import net.minecraft.util.PlayerInput;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.Input;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Vec2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {ClientPlayerEntity.class},
    priority = 1001
)
public abstract class KeyboardInputMixin {
    @Shadow
    public Input input;

    public KeyboardInputMixin() {
    }

    @Inject(
        method = {"tickMovement"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/input/Input;tick()V",
            shift = Shift.AFTER
        )}
    )
    private void bephax$settleForInventoryClick(CallbackInfo ci) {
        if ((Object)this == MinecraftClient.getInstance().player) {
            BaritoneInputSupport.afterTick(this.input);
            Boolean jumpOverride = InputJumpOverride.get();
            if (jumpOverride != null && this.input.playerInput != null) {
                PlayerInput keys = this.input.playerInput;
                boolean jump = jumpOverride;
                if (keys.jump() != jump) {
                    this.input.playerInput = new PlayerInput(
                        keys.forward(), keys.backward(), keys.left(), keys.right(), jump, keys.sneak(), keys.sprint()
                    );
                }
            }

            // Auto-walk has to reach the vector the local player moves by, not just the packet:
            // Input.tick() built both from the real keys, so rewrite the keys and the matching
            // move vector before tickMovementInput() reads them.
            PlayerInput walked = ElytraBounce.applyAutoWalkInput(this.input.playerInput);
            if (walked != this.input.playerInput) {
                this.input.playerInput = walked;
                Vec2f walkedVector = BaritoneInputSupport.movementVector(walked);
                InputAccessor movement = (InputAccessor)this.input;
                movement.setMovementSideways(walkedVector.x);
                movement.setMovementForward(walkedVector.y);
            }

            boolean settle = DeepSwapManager.getInstance().consumeSettle();
            if (!MountFly.drivesVehicle()) {
                if (settle || VelocityFreeze.isActive()) {
                    this.input.playerInput = bephax$pausedInput(this.input.playerInput, settle);
                    InputAccessor movement = (InputAccessor)this.input;
                    movement.setMovementForward(0.0F);
                    movement.setMovementSideways(0.0F);
                    ((ClientPlayerEntity)(Object)this).setSprinting(false);
                }
            }
        }
    }

    @Unique
    private static PlayerInput bephax$pausedInput(PlayerInput keys, boolean settle) {
        return new PlayerInput(false, false, false, false, false, !settle && keys.sneak(), false);
    }
}
