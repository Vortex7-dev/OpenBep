package bep.hax.util.printer;

import net.minecraft.world.item.ItemStack;

public record PrinterMaterial(ItemStack stack, int remaining, int carried) {
    public int restock() {
        return Math.max(0, this.remaining - this.carried);
    }
}
