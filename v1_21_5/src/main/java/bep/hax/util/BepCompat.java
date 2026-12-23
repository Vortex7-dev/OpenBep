package bep.hax.util;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

// The one place a 1.21.x target cannot spell a call the way the trunk does. Every member stands
// for a rename of the same API between the trunk (1.21.11) and the older targets:
//   getPos -> getEntityPos, getWorld -> getEntityWorld, GameProfile getName/getId -> name/id,
//   PositionedSoundInstance master -> ui, ClientWorld addParticle -> addParticleClient.
// The targets that need the old spelling carry this file under <target>/src/main/java with only
// the renamed lines changed, so a module keeps one trunk copy instead of one copy per target.
// pos() reads the same field getPos()/getEntityPos() return: Entity.getX/Y/Z are this.pos.x/y/z
// on all four versions.
public final class BepCompat {
    private BepCompat() {
    }

    public static Vec3d pos(Entity entity) {
        return new Vec3d(entity.getX(), entity.getY(), entity.getZ());
    }

    public static World world(Entity entity) {
        return entity.getEntityWorld();
    }

    public static String profileName(GameProfile profile) {
        return profile.getName();
    }

    public static UUID profileId(GameProfile profile) {
        return profile.getId();
    }

    public static SoundInstance ui(SoundEvent sound, float pitch, float volume) {
        return PositionedSoundInstance.master(sound, pitch, volume);
    }

    public static void particle(ClientWorld world, ParticleEffect effect, boolean force, boolean canSpawnOnMinimal,
                                double x, double y, double z, double velocityX, double velocityY, double velocityZ) {
        world.addParticleClient(effect, force, canSpawnOnMinimal, x, y, z, velocityX, velocityY, velocityZ);
    }
}
