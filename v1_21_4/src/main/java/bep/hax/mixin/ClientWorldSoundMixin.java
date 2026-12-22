package bep.hax.mixin;

import bep.hax.modules.FarmLag;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 1.21.4 still identifies the listening player as a PlayerEntity; 1.21.5 widened it to Entity.
@Mixin({ClientWorld.class})
public abstract class ClientWorldSoundMixin {
    public ClientWorldSoundMixin() {
    }

    @Inject(
        method = {"playSound(Lnet/minecraft/entity/player/PlayerEntity;DDDLnet/minecraft/registry/entry/RegistryEntry;Lnet/minecraft/sound/SoundCategory;FFJ)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$muteFarmBlockSounds(
        PlayerEntity except,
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
        method = {"playSoundFromEntity(Lnet/minecraft/entity/player/PlayerEntity;Lnet/minecraft/entity/Entity;Lnet/minecraft/registry/entry/RegistryEntry;Lnet/minecraft/sound/SoundCategory;FFJ)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$muteFarmEntityBlockSounds(
        PlayerEntity except,
        net.minecraft.entity.Entity entity,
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
