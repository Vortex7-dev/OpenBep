package bep.hax.mixin.accessor;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({LivingEntity.class})
public interface LivingEntityUseItemAccessor {
    @Accessor("useItem")
    void bephax$setUseItem(ItemStack stack);
}
