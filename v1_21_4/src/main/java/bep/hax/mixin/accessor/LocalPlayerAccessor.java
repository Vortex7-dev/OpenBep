package bep.hax.mixin.accessor;

import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({ClientPlayerEntity.class})
public interface LocalPlayerAccessor {
    @Accessor("lastX")
    double getXLast();

    @Accessor("lastBaseY")
    double getYLast();

    @Accessor("lastZ")
    double getZLast();
}
