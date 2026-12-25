package bep.hax.util;

import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.MathHelper;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.entity.attribute.EntityAttributes;

public final class BounceEnvironment {
    private BounceEnvironment() {
    }

    private static boolean chunksLoaded(World level, Box box) {
        int maxX = ChunkSectionPos.getSectionCoord(MathHelper.ceil(box.maxX));
        int maxZ = ChunkSectionPos.getSectionCoord(MathHelper.ceil(box.maxZ));

        for (int x = ChunkSectionPos.getSectionCoord(MathHelper.floor(box.minX)); x <= maxX; x++) {
            for (int z = ChunkSectionPos.getSectionCoord(MathHelper.floor(box.minZ)); z <= maxZ; z++) {
                if (!level.getChunkManager().isChunkLoaded(x, z)) {
                    return false;
                }
            }
        }

        return true;
    }

    public static BounceEnvironment.Snapshot capture(PlayerEntity player, World level, BounceEnvironment.Surface previousSurface) {
        if (player != null && level != null) {
            if (BepCompat.world(player) != level) {
                return unsupported("player world changed");
            } else if (!player.isAlive()
                || player.noClip
                || player.isSleeping()
                || player.hasVehicle()
                || player.getAbilities().flying
                || player.isSpectator()
                || player.isUsingRiptide()) {
                return unsupported("movement state");
            } else if (player.isTouchingWater() || player.isInLava() || player.isClimbing()) {
                return unsupported("fluid or climbing");
            } else if (player.isSneaking() || player.isUsingItem() || player.shouldEscapePowderSnow()) {
                return unsupported("slowed movement");
            } else if (!player.hasStatusEffect(StatusEffects.LEVITATION) && !player.hasStatusEffect(StatusEffects.BLINDNESS)) {
                if (player.hasNoGravity() || player.getAttributeValue(EntityAttributes.GRAVITY) <= 0.0) {
                    return unsupported("no falling gravity");
                } else if (player.hasNoDrag()) {
                    return unsupported("restitution or drag");
                } else {
                    EntityDimensions glide = player.getDimensions(EntityPose.GLIDING);
                    EntityDimensions standing = player.getDimensions(EntityPose.STANDING);
                    EntityDimensions crouching = player.getDimensions(EntityPose.CROUCHING);
                    if (!(glide.width() > 8.0F) && !(standing.height() > 16.0F)) {
                        BlockPos footing = player.getVelocityAffectingPos();
                        if (!chunksLoaded(level, player.getBoundingBox().expand(1.0))
                            || !level.getChunkManager()
                                .isChunkLoaded(ChunkSectionPos.getSectionCoord(footing.getX()), ChunkSectionPos.getSectionCoord(footing.getZ()))) {
                            return unsupported("unloaded terrain");
                        } else if (level.getStatesInBox(player.getBoundingBox()).anyMatch(BounceEnvironment::specialBlock)) {
                            return unsupported("special collision block");
                        } else {
                            BounceEnvironment.Surface surface = previousSurface;
                            if (player.isOnGround()) {
                                BlockState here = level.getBlockState(player.getBlockPos());
                                BlockState below = level.getBlockState(player.getVelocityAffectingPos());
                                BlockState on = player.getSteppingBlockState();
                                if (specialBlock(here)
                                    || specialBlock(below)
                                    || specialBlock(on)
                                    || here.getBlock().getVelocityMultiplier() != 1.0F
                                    || below.getBlock().getVelocityMultiplier() != 1.0F) {
                                    return unsupported("special landing surface");
                                }

                                float jumpFactor = here.getBlock().getJumpVelocityMultiplier();
                                if (jumpFactor == 1.0F) {
                                    jumpFactor = below.getBlock().getJumpVelocityMultiplier();
                                }

                                surface = new BounceEnvironment.Surface(below.getBlock().getSlipperiness(), jumpFactor);
                            }

                            if (surface == null) {
                                return unsupported("land to calibrate");
                            } else {
                                float jumpPower = (float)player.getAttributeValue(EntityAttributes.JUMP_STRENGTH) * 1.0F * surface.jumpFactor() + player.getJumpBoostVelocityModifier();

                                try {
                                    BounceSolver.Physics physics = new BounceSolver.Physics(
                                        player.getAttributeValue(EntityAttributes.GRAVITY),
                                        jumpPower,
                                        (float)player.getAttributeValue(EntityAttributes.MOVEMENT_SPEED),
                                        surface.friction(),
                                        1.0F,
                                        1.0F,
                                        player.hasStatusEffect(StatusEffects.SLOW_FALLING),
                                        player.isSprinting(),
                                        glide.width(),
                                        standing.height(),
                                        crouching.height(),
                                        glide.height()
                                    );
                                    if (jumpPower <= 1.0E-5F) {
                                        return unsupported("jump disabled");
                                    } else {
                                        return !Double.isFinite(requiredHeadroomHorizon(physics))
                                            ? unsupported("hop outside planner range")
                                            : new BounceEnvironment.Snapshot(physics, surface, null);
                                    }
                                } catch (IllegalArgumentException ignored) {
                                    return unsupported("invalid physics");
                                }
                            }
                        }
                    } else {
                        return unsupported("dimensions outside planner range");
                    }
                }
            } else {
                return unsupported("effect");
            }
        } else {
            return unsupported("no player");
        }
    }

    public static double requiredHeadroomHorizon(BounceSolver.Physics p) {
        if (!(p.gravity() > 0.0)) {
            return Double.NaN;
        } else {
            double jump = p.jumpPower();
            double bound = jump * jump / (2.0 * (p.gravity() / 4.0)) + jump + p.glideHeight() + Math.max(0.0, (double)(p.standingHeight() - p.glideHeight()));
            bound = Math.max(2.0, bound);
            return Double.isFinite(bound) && bound <= 64.0 ? bound : Double.NaN;
        }
    }

    private static boolean specialBlock(BlockState state) {
        return state.getBlock() instanceof BedBlock
            || state.isOf(Blocks.COBWEB)
            || state.isOf(Blocks.SWEET_BERRY_BUSH)
            || state.isOf(Blocks.POWDER_SNOW)
            || state.isOf(Blocks.HONEY_BLOCK)
            || state.isOf(Blocks.SLIME_BLOCK)
            || state.isOf(Blocks.BUBBLE_COLUMN);
    }

    private static BounceEnvironment.Snapshot unsupported(String reason) {
        return new BounceEnvironment.Snapshot(null, null, reason);
    }

    public record Snapshot(BounceSolver.Physics physics, BounceEnvironment.Surface surface, String unsupportedReason) {
        public boolean supported() {
            return this.unsupportedReason == null;
        }
    }

    public record Surface(float friction, float jumpFactor) {
    }
}
