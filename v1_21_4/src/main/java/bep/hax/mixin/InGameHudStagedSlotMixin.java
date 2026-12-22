package bep.hax.mixin;

import bep.hax.managers.DeepSwapManager;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.item.ItemStack;
import net.minecraft.util.collection.DefaultedList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// 1.21.4's renderHotbar() reads the hotbar straight out of PlayerInventory.main instead of
// calling PlayerInventory.getStack(int), so the staged slot is masked on the list lookup.
@Mixin({InGameHud.class})
public class InGameHudStagedSlotMixin {
    public InGameHudStagedSlotMixin() {
    }

    @Redirect(
        method = {"renderHotbar"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/util/collection/DefaultedList;get(I)Ljava/lang/Object;"
        )
    )
    private Object bephax$maskStagedSlot(DefaultedList<ItemStack> slots, int slot) {
        ItemStack masked = DeepSwapManager.getInstance().maskedStack(slot);
        return masked != null ? masked : slots.get(slot);
    }
}
