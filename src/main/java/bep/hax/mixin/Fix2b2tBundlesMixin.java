package bep.hax.mixin;

import bep.hax.modules.InvFix2b2t;
import bep.hax.util.BundlePreviewOrder;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.List;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientBundleTooltip;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({ClientBundleTooltip.class})
public abstract class Fix2b2tBundlesMixin {
    @Unique
    private boolean bephax$reversed;
    @Unique
    private int bephax$shown;

    public Fix2b2tBundlesMixin() {
    }

    @ModifyReturnValue(
        method = {"getShownItems"},
        at = {@At("RETURN")}
    )
    private List<ItemStack> bephax$previewOrder(List<ItemStack> items) {
        InvFix2b2t module = (InvFix2b2t)Modules.get().get(InvFix2b2t.class);
        this.bephax$reversed = module != null && module.isActive() && (Boolean)module.fixBundles.get();
        this.bephax$shown = items.size();
        return this.bephax$reversed ? items.reversed() : items;
    }

    @ModifyExpressionValue(
        method = {"extractSlot"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/item/component/BundleContents;getSelectedItemIndex()I"
        )}
    )
    private int bephax$previewSelection(int index) {
        return this.bephax$reversed ? BundlePreviewOrder.selectedIndex(index, this.bephax$shown) : index;
    }
}
