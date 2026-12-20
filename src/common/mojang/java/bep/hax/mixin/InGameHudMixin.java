package bep.hax.mixin;

import bep.hax.modules.ShulkerOverviewModule;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Hud.class})
public class InGameHudMixin {
    public InGameHudMixin() {
    }

    @Inject(
        method = {"extractItemHotbar"},
        at = {@At("TAIL")}
    )
    private void onRenderHotbar(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        ShulkerOverviewModule module = (ShulkerOverviewModule)Modules.get().get(ShulkerOverviewModule.class);
        if (module != null && module.isActive()) {
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player != null) {
                int scaledWidth = mc.getWindow().getGuiScaledWidth();
                int scaledHeight = mc.getWindow().getGuiScaledHeight();
                int center = scaledWidth / 2;
                int hotbarY = scaledHeight - 19;

                for (int i = 0; i < 9; i++) {
                    int posX = center - 90 + i * 20 + 2;
                    ItemStack stack = player.getInventory().getItem(i);
                    if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock) {
                        module.renderShulkerOverlay(context, posX, hotbarY, stack);
                    }
                }

                ItemStack offhandStack = player.getOffhandItem();
                if (!offhandStack.isEmpty() && offhandStack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock) {
                    int offY = scaledHeight - 19;
                    int offX;
                    if (player.getMainArm() == HumanoidArm.LEFT) {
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
