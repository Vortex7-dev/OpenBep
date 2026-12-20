package bep.hax.mixin;

import bep.hax.managers.SwapManager;
import bep.hax.modules.BepMine;
import bep.hax.util.PeekNavigationConfig;
import bep.hax.util.TickPacer;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import meteordevelopment.meteorclient.gui.screens.ContainerInventoryScreen;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.render.PeekScreen;
import net.minecraft.util.hit.HitResult;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.hit.HitResult.Type;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({MinecraftClient.class})
public class MinecraftClientMixin {
    @Shadow
    public ClientPlayerEntity player;
    @Shadow
    @Nullable
    public Screen currentScreen;
    @Shadow
    @Nullable
    public HitResult crosshairTarget;
    @Unique
    private int bephax$deferredTicks;

    public MinecraftClientMixin() {
    }

    @Inject(
        method = {"setScreen"},
        at = {@At("HEAD")}
    )
    private void onSetScreen(@Nullable Screen screen, CallbackInfo ci) {
        if (screen == null) {
            PeekNavigationConfig.clearStack();
        } else {
            if (!PeekNavigationConfig.isNavigatingBack()
                && (screen instanceof PeekScreen || screen instanceof ContainerInventoryScreen)
                && this.currentScreen != null
                && !(this.currentScreen instanceof PeekScreen)
                && !(this.currentScreen instanceof ContainerInventoryScreen)) {
                PeekNavigationConfig.pushScreen(this.currentScreen);
            }
        }
    }

    @Inject(
        method = {"tick"},
        at = {@At("HEAD")}
    )
    private void bephax$countTick(CallbackInfo ci) {
        TickPacer.onTick();
    }

    @ModifyExpressionValue(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/RenderTickCounter$Dynamic;beginRenderTick(JZ)I"
        )}
    )
    private int bephax$paceCatchUp(int ticksToDo, @Local(argsOnly = true) boolean tick) {
        if (!tick) {
            return ticksToDo;
        } else {
            int wanted = Math.min(10, ticksToDo + this.bephax$deferredTicks);
            int allowed = TickPacer.allow(wanted);
            this.bephax$deferredTicks = wanted - allowed;
            return allowed;
        }
    }

    @Inject(
        method = {"doItemUse"},
        at = {@At("HEAD")}
    )
    private void onDoItemUse(CallbackInfo ci) {
        if (this.player != null) {
            SwapManager.getInstance().onUserAction();
        }
    }

    @Inject(
        method = {"doAttack"},
        at = {@At("HEAD")}
    )
    private void bephax$onStartAttack(CallbackInfoReturnable<Boolean> cir) {
        if (this.player != null) {
            if (this.crosshairTarget != null) {
                if (this.crosshairTarget.getType() == Type.ENTITY) {
                    SwapManager.getInstance().onUserAttack();
                } else {
                    if (this.crosshairTarget.getType() == Type.BLOCK) {
                        BepMine bepMine = (BepMine)Modules.get().get(BepMine.class);
                        if (bepMine == null || !bepMine.canDelegateMining()) {
                            SwapManager.getInstance().onUserAction();
                        }
                    }
                }
            }
        }
    }
}
