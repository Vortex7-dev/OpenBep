package bep.hax.util;

import java.util.function.Predicate;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

// World probes shared by the stash sorter, the printer navigator and the Grim launch modules.
public final class WorldProbe {
    private WorldProbe() {
    }

    /** A loaded position whose feet and head are free of collision, with a solid, harmless floor. */
    public static boolean standable(BlockPos pos) {
        if (!MeteorClient.mc.world.isPosLoaded(pos)) {
            return false;
        } else {
            BlockPos above = pos.up();
            BlockPos below = pos.down();
            BlockState feet = MeteorClient.mc.world.getBlockState(pos);
            BlockState head = MeteorClient.mc.world.getBlockState(above);
            BlockState floor = MeteorClient.mc.world.getBlockState(below);
            if (!feet.getCollisionShape(MeteorClient.mc.world, pos).isEmpty()) {
                return false;
            } else if (!head.getCollisionShape(MeteorClient.mc.world, above).isEmpty()) {
                return false;
            } else {
                return floor.getCollisionShape(MeteorClient.mc.world, below).isEmpty() ? false : !hazard(feet) && !hazard(head) && !hazard(floor);
            }
        }
    }

    private static boolean hazard(BlockState state) {
        return state.getFluidState().isIn(FluidTags.LAVA)
            || state.isIn(BlockTags.FIRE)
            || state.isOf(Blocks.MAGMA_BLOCK)
            || state.isOf(Blocks.CACTUS)
            || state.isOf(Blocks.POWDER_SNOW)
            || state.isOf(Blocks.SWEET_BERRY_BUSH)
            || state.isOf(Blocks.WITHER_ROSE);
    }

    /** Whether rain reaches the player: touching water, or raining where the player stands. */
    public static boolean rainFallsHere() {
        if (MeteorClient.mc.player == null || MeteorClient.mc.world == null) {
            return false;
        } else if (MeteorClient.mc.player.isTouchingWater()) {
            return true;
        } else if (!MeteorClient.mc.world.isRaining()) {
            return false;
        } else {
            // The server only lets rain fall where the biome accepts it and the sky is visible.
            BlockPos pos = MeteorClient.mc.player.getBlockPos();
            return MeteorClient.mc.world.hasRain(pos);
        }
    }

    /** Whether a hard entity within one block of the player intersects the player's box. */
    public static boolean nearHardEntity(Predicate<Entity> hard) {
        Box box = MeteorClient.mc.player.getBoundingBox().expand(1.0);

        for (Entity entity : MeteorClient.mc.world.getEntities()) {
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
