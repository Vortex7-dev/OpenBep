package bep.hax.mixin.accessor;

import net.minecraft.entity.Entity;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.EntityPose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({Entity.class})
public interface EntitySyncedDataAccessor {
    @Accessor("FLAGS")
    static TrackedData<Byte> bephax$sharedFlags() {
        throw new AssertionError();
    }

    @Accessor("POSE")
    static TrackedData<EntityPose> bephax$pose() {
        throw new AssertionError();
    }
}
