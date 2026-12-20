package bep.hax.mixin.accessor;

import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({ClientPlayerEntity.class})
public interface LocalPlayerAccessor {
    @Accessor("lastXClient")
    double getXLast();

    @Accessor("lastYClient")
    double getYLast();

    @Accessor("lastZClient")
    double getZLast();
}
