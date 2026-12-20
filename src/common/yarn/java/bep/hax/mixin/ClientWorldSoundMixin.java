package bep.hax.mixin;

import bep.hax.modules.FarmLag;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ClientWorld.class})
public abstract class ClientWorldSoundMixin {
    public ClientWorldSoundMixin() {
    }

    @Inject(
        method = {"playSound(Lnet/minecraft/entity/Entity;DDDLnet/minecraft/registry/entry/RegistryEntry;Lnet/minecraft/sound/SoundCategory;FFJ)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$muteFarmBlockSounds(
        Entity entity,
        double x,
        double y,
        double z,
        RegistryEntry<SoundEvent> sound,
        SoundCategory category,
        float volume,
        float pitch,
        long seed,
        CallbackInfo ci
    ) {
        if (category == SoundCategory.BLOCKS && FarmLag.skipBlockSounds()
            || category == SoundCategory.PLAYERS && FarmLag.skipPlayerSounds()) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"playSoundFromEntity(Lnet/minecraft/entity/Entity;Lnet/minecraft/entity/Entity;Lnet/minecraft/registry/entry/RegistryEntry;Lnet/minecraft/sound/SoundCategory;FFJ)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$muteFarmEntityBlockSounds(
        Entity source,
        Entity entity,
        RegistryEntry<SoundEvent> sound,
        SoundCategory category,
        float volume,
        float pitch,
        long seed,
        CallbackInfo ci
    ) {
        if (category == SoundCategory.BLOCKS && FarmLag.skipBlockSounds()
            || category == SoundCategory.PLAYERS && FarmLag.skipPlayerSounds()) {
            ci.cancel();
        }
    }
}
