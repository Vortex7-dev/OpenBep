package bep.hax.mixin;

import bep.hax.BaritoneInputSupport;
import bep.hax.accessor.InputAccessor;
import bep.hax.managers.DeepSwapManager;
import bep.hax.modules.ElytraBounce;
import bep.hax.modules.MountFly;
import bep.hax.util.VelocityFreeze;
import bep.hax.util.InputJumpOverride;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {LocalPlayer.class},
    priority = 1001
)
public abstract class KeyboardInputMixin {
    @Shadow
    public ClientInput input;

    public KeyboardInputMixin() {
    }

    @Inject(
        method = {"aiStep"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/player/ClientInput;tick()V",
            shift = Shift.AFTER
        )}
    )
    private void bephax$settleForInventoryClick(CallbackInfo ci) {
        if ((Object)this == Minecraft.getInstance().player) {
            BaritoneInputSupport.afterTick(this.input);
            Boolean jumpOverride = InputJumpOverride.get();
            if (jumpOverride != null && this.input.keyPresses != null) {
                Input keys = this.input.keyPresses;
                boolean jump = jumpOverride;
                if (keys.jump() != jump) {
                    this.input.keyPresses = new Input(
                        keys.forward(), keys.backward(), keys.left(), keys.right(), jump, keys.shift(), keys.sprint()
                    );
                }
            }

            // Auto-walk has to reach the vector the local player moves by, not just the packet:
            // KeyboardInput.tick() built both from the real keys, so rewrite the keys and the
            // matching move vector before applyInput() reads them.
            Input walked = ElytraBounce.applyAutoWalkInput(this.input.keyPresses);
            if (walked != this.input.keyPresses) {
                this.input.keyPresses = walked;
                Vec2 walkedVector = BaritoneInputSupport.movementVector(walked);
                InputAccessor movement = (InputAccessor)this.input;
                movement.setMovementSideways(walkedVector.x);
                movement.setMovementForward(walkedVector.y);
            }

            boolean settle = DeepSwapManager.getInstance().consumeSettle();
            if (!MountFly.drivesVehicle()) {
                if (settle || VelocityFreeze.isActive()) {
                    this.input.keyPresses = bephax$pausedInput(this.input.keyPresses, settle);
                    InputAccessor movement = (InputAccessor)this.input;
                    movement.setMovementForward(0.0F);
                    movement.setMovementSideways(0.0F);
                    ((LocalPlayer)(Object)this).setSprinting(false);
                }
            }
        }
    }

    @Unique
    private static Input bephax$pausedInput(Input keys, boolean settle) {
        return new Input(false, false, false, false, false, !settle && keys.shift(), false);
    }
}
