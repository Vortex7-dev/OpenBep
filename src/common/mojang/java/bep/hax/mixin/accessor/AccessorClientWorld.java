package bep.hax.mixin.accessor;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin({ClientLevel.class})
public interface AccessorClientWorld {
    @Invoker("playSound")
    void hookPlaySound(double x, double y, double z, SoundEvent sound, SoundSource category, float volume, float pitch, boolean force, long seed);
}
