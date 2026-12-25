package bep.hax.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public final class BounceEnvironment {
    private BounceEnvironment() {
    }

    private static boolean chunksLoaded(Level level, AABB box) {
        int maxX = SectionPos.blockToSectionCoord(Mth.ceil(box.maxX));
        int maxZ = SectionPos.blockToSectionCoord(Mth.ceil(box.maxZ));

        for (int x = SectionPos.blockToSectionCoord(Mth.floor(box.minX)); x <= maxX; x++) {
            for (int z = SectionPos.blockToSectionCoord(Mth.floor(box.minZ)); z <= maxZ; z++) {
                if (!level.getChunkSource().hasChunk(x, z)) {
                    return false;
                }
            }
        }

        return true;
    }

    public static BounceEnvironment.Snapshot capture(Player player, Level level, BounceEnvironment.Surface previousSurface) {
        if (player != null && level != null) {
            if (player.level() != level) {
                return unsupported("player world changed");
            } else if (!player.isAlive()
                || player.noPhysics
                || player.isSleeping()
                || player.isPassenger()
                || player.getAbilities().flying
                || player.isSpectator()
                || player.isAutoSpinAttack()) {
                return unsupported("movement state");
            } else if (player.isInWater() || player.isInLava() || player.onClimbable()) {
                return unsupported("fluid or climbing");
            } else if (player.isShiftKeyDown() || player.isUsingItem() || player.isFreezing()) {
                return unsupported("slowed movement");
            } else if (!player.hasEffect(MobEffects.LEVITATION) && !player.hasEffect(MobEffects.BLINDNESS)) {
                if (player.isNoGravity() || player.getAttributeValue(Attributes.GRAVITY) <= 0.0) {
                    return unsupported("no falling gravity");
                } else if (player.shouldDiscardFriction()) {
                    return unsupported("restitution or drag");
                } else {
                    EntityDimensions glide = player.getDimensions(Pose.FALL_FLYING);
                    EntityDimensions standing = player.getDimensions(Pose.STANDING);
                    EntityDimensions crouching = player.getDimensions(Pose.CROUCHING);
                    if (!(glide.width() > 8.0F) && !(standing.height() > 16.0F)) {
                        BlockPos footing = player.getBlockPosBelowThatAffectsMyMovement();
                        if (!chunksLoaded(level, player.getBoundingBox().inflate(1.0))
                            || !level.getChunkSource()
                                .hasChunk(SectionPos.blockToSectionCoord(footing.getX()), SectionPos.blockToSectionCoord(footing.getZ()))) {
                            return unsupported("unloaded terrain");
                        } else if (level.getBlockStates(player.getBoundingBox()).anyMatch(BounceEnvironment::specialBlock)) {
                            return unsupported("special collision block");
                        } else {
                            BounceEnvironment.Surface surface = previousSurface;
                            if (player.onGround()) {
                                BlockState here = level.getBlockState(player.blockPosition());
                                BlockState below = level.getBlockState(player.getBlockPosBelowThatAffectsMyMovement());
                                BlockState on = player.getBlockStateOn();
                                if (specialBlock(here)
                                    || specialBlock(below)
                                    || specialBlock(on)
                                    || here.getBlock().getSpeedFactor() != 1.0F
                                    || below.getBlock().getSpeedFactor() != 1.0F) {
                                    return unsupported("special landing surface");
                                }

                                float jumpFactor = here.getBlock().getJumpFactor();
                                if (jumpFactor == 1.0F) {
                                    jumpFactor = below.getBlock().getJumpFactor();
                                }

                                surface = new BounceEnvironment.Surface(below.getBlock().getFriction(), jumpFactor);
                            }

                            if (surface == null) {
                                return unsupported("land to calibrate");
                            } else {
                                float jumpPower = (float)player.getAttributeValue(Attributes.JUMP_STRENGTH) * 1.0F * surface.jumpFactor() + player.getJumpBoostPower();

                                try {
                                    BounceSolver.Physics physics = new BounceSolver.Physics(
                                        player.getAttributeValue(Attributes.GRAVITY),
                                        jumpPower,
                                        (float)player.getAttributeValue(Attributes.MOVEMENT_SPEED),
                                        surface.friction(),
                                        1.0F,
                                        1.0F,
                                        player.hasEffect(MobEffects.SLOW_FALLING),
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
            || state.is(Blocks.COBWEB)
            || state.is(Blocks.SWEET_BERRY_BUSH)
            || state.is(Blocks.POWDER_SNOW)
            || state.is(Blocks.HONEY_BLOCK)
            || state.is(Blocks.SLIME_BLOCK)
            || state.is(Blocks.BUBBLE_COLUMN);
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
