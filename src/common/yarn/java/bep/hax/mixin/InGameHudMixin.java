package bep.hax.mixin;

import bep.hax.modules.ShulkerOverviewModule;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.util.Arm;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({InGameHud.class})
public class InGameHudMixin {
    public InGameHudMixin() {
    }

    @Inject(
        method = {"renderHotbar"},
        at = {@At("TAIL")}
    )
    private void onRenderHotbar(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
        ShulkerOverviewModule module = (ShulkerOverviewModule)Modules.get().get(ShulkerOverviewModule.class);
        if (module != null && module.isActive()) {
            MinecraftClient mc = MinecraftClient.getInstance();
            PlayerEntity player = mc.player;
            if (player != null) {
                int scaledWidth = mc.getWindow().getScaledWidth();
                int scaledHeight = mc.getWindow().getScaledHeight();
                int center = scaledWidth / 2;
                int hotbarY = scaledHeight - 19;

                for (int i = 0; i < 9; i++) {
                    int posX = center - 90 + i * 20 + 2;
                    ItemStack stack = player.getInventory().getStack(i);
                    if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock) {
                        module.renderShulkerOverlay(context, posX, hotbarY, stack);
                    }
                }

                ItemStack offhandStack = player.getOffHandStack();
                if (!offhandStack.isEmpty() && offhandStack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock) {
                    int offY = scaledHeight - 19;
                    int offX;
                    if (player.getMainArm() == Arm.LEFT) {
                        offX = center + 91 + 10;
                    } else {
                        offX = center - 91 - 26;
                    }

                    module.renderShulkerOverlay(context, offX, offY, offhandStack);
                }
            }
        }
    }
}
