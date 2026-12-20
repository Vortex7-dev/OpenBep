package bep.hax.mixin;

import bep.hax.managers.DeepSwapManager;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({InGameHud.class})
public class InGameHudStagedSlotMixin {
    public InGameHudStagedSlotMixin() {
    }

    @Redirect(
        method = {"renderHotbar"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/entity/player/PlayerInventory;getStack(I)Lnet/minecraft/item/ItemStack;"
        )
    )
    private ItemStack bephax$maskStagedSlot(PlayerInventory inventory, int slot) {
        ItemStack masked = DeepSwapManager.getInstance().maskedStack(slot);
        return masked != null ? masked : inventory.getStack(slot);
    }
}
