package bep.hax.mixin;

import bep.hax.modules.ElytraBounce;
import bep.hax.util.ChestSwapGlide;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({KeyBinding.class})
public abstract class KeyBindingMixin {
    @Final
    @Shadow
    private String id;
    @Unique
    ElytraBounce efly = null;

    public KeyBindingMixin() {
    }

    @Inject(
        at = {@At("RETURN")},
        method = {"isPressed"},
        cancellable = true
    )
    public void isPressed(CallbackInfoReturnable<Boolean> cir) {
        if (Modules.get() != null) {
            if (!ElytraBounce.isQuietInput()) {
                if (this.id.equals("key.jump")) {
                    Boolean jump = ChestSwapGlide.jumpKeyOverride();
                    if (jump != null) {
                        cir.setReturnValue(jump);
                        return;
                    }
                }

                this.efly = this.efly == null ? (ElytraBounce)Modules.get().get(ElytraBounce.class) : this.efly;
                if (this.efly != null && this.efly.isActive() && this.efly.enabled()) {
                    if (this.id.equals("key.forward")) {
                        cir.setReturnValue(true);
                    } else if (this.id.equals("key.jump") && this.efly.shouldAutoJump()) {
                        cir.setReturnValue(this.efly.isJumpKeyForcedDown());
                    }
                }
            } else {
                if (this.id.equals("key.forward")
                    || this.id.equals("key.back")
                    || this.id.equals("key.left")
                    || this.id.equals("key.right")
                    || this.id.equals("key.jump")
                    || this.id.equals("key.sprint")
                    || this.id.equals("key.sneak")) {
                    cir.setReturnValue(false);
                }
            }
        }
    }
}
