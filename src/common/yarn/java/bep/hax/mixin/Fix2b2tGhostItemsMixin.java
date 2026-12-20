package bep.hax.mixin;

import bep.hax.modules.InvFix2b2t;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.item.BannerItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.FilledMapItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({HandledScreen.class})
public class Fix2b2tGhostItemsMixin<T extends ScreenHandler> {
    @Shadow
    @Final
    protected T handler;

    public Fix2b2tGhostItemsMixin() {
    }

    @Inject(
        method = {"mouseDragged"},
        at = {@At("HEAD")},
        cancellable = true
    )
    public void onMouseDragged(CallbackInfoReturnable<Boolean> cir) {
        InvFix2b2t module = (InvFix2b2t)Modules.get().get(InvFix2b2t.class);
        if (module != null && module.isActive() && (Boolean)module.fixGhostItems.get()) {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null || !client.player.isCreative()) {
                ItemStack cursorStack = this.handler.getCursorStack();
                if (cursorStack != null && !cursorStack.isEmpty()) {
                    if (!cursorStack.isStackable() || cursorStack.getItem() instanceof FilledMapItem || cursorStack.getItem() instanceof BannerItem) {
                        cir.setReturnValue(true);
                    }
                }
            }
        }
    }
}
