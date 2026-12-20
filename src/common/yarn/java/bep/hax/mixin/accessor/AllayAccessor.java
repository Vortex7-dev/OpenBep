package bep.hax.mixin.accessor;

import net.minecraft.entity.passive.AllayEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin({AllayEntity.class})
public interface AllayAccessor {
    @Invoker("canDuplicate")
    boolean invokeCanDuplicate();
}
