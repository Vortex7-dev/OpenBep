package bep.hax.mixin;

import bep.hax.managers.DeepSwapManager;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({Hud.class})
public class InGameHudStagedSlotMixin {
    public InGameHudStagedSlotMixin() {
    }

    @Redirect(
        method = {"extractItemHotbar"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;getItem(I)Lnet/minecraft/world/item/ItemStack;"
        )
    )
    private ItemStack bephax$maskStagedSlot(Inventory inventory, int slot) {
        ItemStack masked = DeepSwapManager.getInstance().maskedStack(slot);
        return masked != null ? masked : inventory.getItem(slot);
    }
}
