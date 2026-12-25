package bep.hax.mixin.accessor;

import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundCategory;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin({ClientWorld.class})
public interface AccessorClientWorld {
    @Invoker("playSound")
    void hookPlaySound(double x, double y, double z, SoundEvent sound, SoundCategory category, float volume, float pitch, boolean force, long seed);
}
