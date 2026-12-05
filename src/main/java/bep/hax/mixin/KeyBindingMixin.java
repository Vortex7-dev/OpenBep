package bep.hax.mixin;

import bep.hax.modules.ElytraBounce;
import bep.hax.util.ChestSwapGlide;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({KeyMapping.class})
public abstract class KeyBindingMixin {
    @Final
    @Shadow
    private String name;
    @Unique
    ElytraBounce efly = null;

    public KeyBindingMixin() {
    }

    @Inject(
        at = {@At("RETURN")},
        method = {"isDown"},
        cancellable = true
    )
    public void isPressed(CallbackInfoReturnable<Boolean> cir) {
        if (Modules.get() != null) {
            if (!ElytraBounce.isQuietInput()) {
                if (this.name.equals("key.jump")) {
                    Boolean jump = ChestSwapGlide.jumpKeyOverride();
                    if (jump != null) {
                        cir.setReturnValue(jump);
                        return;
                    }
                }

                this.efly = this.efly == null ? (ElytraBounce)Modules.get().get(ElytraBounce.class) : this.efly;
                if (this.efly != null && this.efly.isActive() && this.efly.enabled()) {
                    if (this.name.equals("key.forward")) {
                        cir.setReturnValue(true);
                    } else if (this.name.equals("key.jump") && this.efly.shouldAutoJump()) {
                        cir.setReturnValue(this.efly.isJumpKeyForcedDown());
                    }
                }
            } else {
                if (this.name.equals("key.forward")
                    || this.name.equals("key.back")
                    || this.name.equals("key.left")
                    || this.name.equals("key.right")
                    || this.name.equals("key.jump")
                    || this.name.equals("key.sprint")
                    || this.name.equals("key.sneak")) {
                    cir.setReturnValue(false);
                }
            }
        }
    }
}
