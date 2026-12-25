package bep.hax.util;

import java.util.function.Predicate;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

// World probes shared by the stash sorter and the modules that ask about rain or nearby hard entities.
public final class WorldProbe {
    private WorldProbe() {
    }

    /** A loaded position whose feet and head are free of collision, with a solid, harmless floor. */
    public static boolean standable(BlockPos pos) {
        if (!MeteorClient.mc.level.isLoaded(pos)) {
            return false;
        } else {
            BlockPos above = pos.above();
            BlockPos below = pos.below();
            BlockState feet = MeteorClient.mc.level.getBlockState(pos);
            BlockState head = MeteorClient.mc.level.getBlockState(above);
            BlockState floor = MeteorClient.mc.level.getBlockState(below);
            if (!feet.getCollisionShape(MeteorClient.mc.level, pos).isEmpty()) {
                return false;
            } else if (!head.getCollisionShape(MeteorClient.mc.level, above).isEmpty()) {
                return false;
            } else {
                return floor.getCollisionShape(MeteorClient.mc.level, below).isEmpty() ? false : !hazard(feet) && !hazard(head) && !hazard(floor);
            }
        }
    }

    private static boolean hazard(BlockState state) {
        return state.getFluidState().is(FluidTags.LAVA)
            || state.is(BlockTags.FIRE)
            || state.is(Blocks.MAGMA_BLOCK)
            || state.is(Blocks.CACTUS)
            || state.is(Blocks.POWDER_SNOW)
            || state.is(Blocks.SWEET_BERRY_BUSH)
            || state.is(Blocks.WITHER_ROSE);
    }

    /** Whether rain reaches the player: in water, or raining where the player stands. */
    public static boolean rainFallsHere() {
        if (MeteorClient.mc.player == null || MeteorClient.mc.level == null) {
            return false;
        } else if (MeteorClient.mc.player.isInWater()) {
            return true;
        } else if (!MeteorClient.mc.level.isRaining()) {
            return false;
        } else {
            // The server only lets rain fall where the biome accepts it and the sky is visible.
            BlockPos pos = MeteorClient.mc.player.blockPosition();
            return MeteorClient.mc.level.isRainingAt(pos);
        }
    }

    /** Whether a hard entity within one block of the player intersects the player's box. */
    public static boolean nearHardEntity(Predicate<Entity> hard) {
        AABB box = MeteorClient.mc.player.getBoundingBox().inflate(1.0);

        for (Entity entity : MeteorClient.mc.level.entitiesForRendering()) {
            if (entity != MeteorClient.mc.player
                && entity != MeteorClient.mc.player.getVehicle()
                && hard.test(entity)
                && GrimContactGeometry.hardIntersection(box, entity.getBoundingBox())) {
                return true;
            }
        }

        return false;
    }
}
