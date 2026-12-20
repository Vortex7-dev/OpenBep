package bep.hax.util.printer;

import bep.hax.util.RotationUtils;
import java.util.Set;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.TripWireHookBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;

public final class PlacementSolver {
    private static final Set<String> IGNORED = Set.of(
        "waterlogged",
        "powered",
        "power",
        "lit",
        "distance",
        "persistent",
        "note",
        "instrument",
        "age",
        "stage",
        "snowy",
        "bottom",
        "occupied",
        "signal_fire",
        "extended",
        "triggered",
        "locked",
        "delay",
        "in_wall",
        "shape",
        "open",
        "enabled",
        "inverted",
        "mode",
        "unstable",
        "has_record",
        "has_book",
        "has_bottle_0",
        "has_bottle_1",
        "has_bottle_2",
        "eye",
        "charges",
        "slot_0_occupied",
        "slot_1_occupied",
        "slot_2_occupied",
        "slot_3_occupied",
        "slot_4_occupied",
        "slot_5_occupied",
        "level",
        "bites",
        "honey_level",
        "hatch",
        "berries",
        "leaves",
        "tilt",
        "cracked",
        "crafting",
        "hydration",
        "bloom",
        "can_summon",
        "shrieking",
        "sculk_sensor_phase",
        "natural",
        "creaking_heart_state",
        "copper_golem_pose",
        "thickness",
        "side_chain",
        "tip"
    );
    private static final Set<String> CONNECTION = Set.of("north", "south", "east", "west", "up", "down");
    private static final Set<String> COUNT = Set.of("layers", "candles", "pickles", "eggs", "flower_amount", "segment_amount");
    private static final double[] SAMPLES = new double[]{0.5, 0.25, 0.75, 0.1, 0.9};
    private static final float JITTER_MARGIN = 0.25F;
    private static final int[] K_ORDER = new int[]{0, 1, -1, 2, -2, 3, -3, 4};
    private static final float[] LATTICE_PITCHES = new float[]{30.0F, -30.0F, 75.0F, -75.0F};
    private static final double[] LATTICE_SAMPLES = new double[]{0.5, 0.25, 0.75};
    private static final float LATTICE_MARGIN = 1.0F;
    private static final int LATTICE_SIM_BUDGET = 800;
    private static int latticeBudget;
    private static final float[][] ANY_ROTATION_GRID = new float[][]{
        {0.0F, 30.0F},
        {90.0F, 30.0F},
        {180.0F, 30.0F},
        {-90.0F, 30.0F},
        {0.0F, -30.0F},
        {90.0F, -30.0F},
        {180.0F, -30.0F},
        {-90.0F, -30.0F},
        {0.0F, 75.0F},
        {90.0F, 75.0F},
        {180.0F, 75.0F},
        {-90.0F, 75.0F},
        {0.0F, -75.0F},
        {90.0F, -75.0F},
        {180.0F, -75.0F},
        {-90.0F, -75.0F}
    };

    private PlacementSolver() {
    }

    public static PlacementSolver.Solution solve(BlockPos target, BlockState desired, ItemStack stack, double reach, boolean allowFace, boolean allowAir) {
        if (MeteorClient.mc.player == null || MeteorClient.mc.level == null) {
            return null;
        } else if (!(stack.getItem() instanceof BlockItem)) {
            return null;
        } else {
            Vec3 eye = MeteorClient.mc.player.getEyePosition();
            double reachSq = reach * reach;
            if (allowFace) {
                BlockState ws = MeteorClient.mc.level.getBlockState(target);
                if (!ws.isAir() && !clickTriggersAction(ws.getBlock())) {
                    PlacementSolver.Solution self = solveFaces(target, desired, stack, eye, reachSq, target, false);
                    if (self != null) {
                        return self;
                    }
                }

                PlacementSolver.Solution real = solveAgainstFace(target, desired, stack, eye, reachSq);
                if (real != null) {
                    return real;
                }
            }

            return allowAir ? solveFaces(target, desired, stack, eye, reachSq, target, true) : null;
        }
    }

    public static PlacementSolver.Solution solveAnyRotation(BlockPos target, BlockState desired, ItemStack stack, double reach) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            if (!(stack.getItem() instanceof BlockItem)) {
                return null;
            } else {
                Vec3 eye = MeteorClient.mc.player.getEyePosition();
                double reachSq = reach * reach;
                latticeBudget = 400;
                BlockState ws = MeteorClient.mc.level.getBlockState(target);
                if (!ws.isAir() && clickTriggersAction(ws.getBlock())) {
                    return null;
                } else {
                    for (Direction face : Direction.values()) {
                        Vec3 faceCenter = Vec3.atCenterOf(target).add(normal(face).scale(0.5));

                        for (double u : LATTICE_SAMPLES) {
                            for (double v : LATTICE_SAMPLES) {
                                if (latticeBudget <= 0) {
                                    return null;
                                }

                                Vec3 sample = faceOffset(faceCenter, face, u - 0.5, v - 0.5);
                                PlacementSolver.Solution s = tryAnyRotation(target, desired, stack, eye, reachSq, target, face, sample);
                                if (s != null) {
                                    return s;
                                }
                            }
                        }
                    }

                    return null;
                }
            }
        } else {
            return null;
        }
    }

    private static PlacementSolver.Solution tryAnyRotation(
        BlockPos target, BlockState desired, ItemStack stack, Vec3 eye, double reachSq, BlockPos hitBlock, Direction clickFace, Vec3 sample
    ) {
        if (!faceVisible(eye, hitBlock, clickFace)) {
            return null;
        } else if (sample.subtract(eye).lengthSqr() < 1.0E-6) {
            return null;
        } else if (eye.distanceToSqr(sample) > reachSq) {
            return null;
        } else {
            BlockHitResult hit = new BlockHitResult(sample, clickFace, hitBlock, true);
            BlockState result = null;

            for (float[] look : ANY_ROTATION_GRID) {
                latticeBudget--;
                result = simulate(hit, stack, look[0], look[1], target);
                if (result == null || !placementMatches(desired, result, target)) {
                    return null;
                }
            }

            return !cursorIndependent(hit, stack, MeteorClient.mc.player.getYRot(), MeteorClient.mc.player.getXRot(), target, result)
                ? null
                : new PlacementSolver.Solution(
                    hit, InteractionHand.MAIN_HAND, MeteorClient.mc.player.getYRot(), MeteorClient.mc.player.getXRot(), result, null, true
                );
        }
    }

    public static PlacementSolver.Solution solveMoving(
        BlockPos target, BlockState desired, ItemStack stack, double reach, boolean allowFace, boolean allowAir, boolean sprinting, boolean slow
    ) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            if (!(stack.getItem() instanceof BlockItem)) {
                return null;
            } else {
                Vec3 eye = MeteorClient.mc.player.getEyePosition();
                double reachSq = reach * reach;
                float realYaw = MeteorClient.mc.player.getYRot();
                latticeBudget = 800;

                for (int k : K_ORDER) {
                    if (PlacementRules.allowsLattice(k, sprinting, slow)) {
                        for (float pitch : LATTICE_PITCHES) {
                            float yaw = realYaw + k * 45.0F;
                            if (allowFace) {
                                BlockState ws = MeteorClient.mc.level.getBlockState(target);
                                if (!ws.isAir() && !clickTriggersAction(ws.getBlock())) {
                                    PlacementSolver.Solution self = latticeFaces(target, desired, stack, eye, reachSq, target, false, yaw, pitch, k);
                                    if (self != null) {
                                        return self;
                                    }
                                }

                                for (Direction face : Direction.values()) {
                                    BlockPos neighbor = target.relative(face);
                                    BlockState neighborState = MeteorClient.mc.level.getBlockState(neighbor);
                                    if (!neighborState.canBeReplaced()
                                        && !neighborState.getCollisionShape(MeteorClient.mc.level, neighbor).isEmpty()
                                        && !clickTriggersAction(neighborState.getBlock())) {
                                        PlacementSolver.Solution s = latticeSamples(
                                            target, desired, stack, eye, reachSq, neighbor, face.getOpposite(), false, yaw, pitch, k
                                        );
                                        if (s != null) {
                                            return s;
                                        }
                                    }
                                }
                            }

                            if (allowAir) {
                                PlacementSolver.Solution s = latticeFaces(target, desired, stack, eye, reachSq, target, true, yaw, pitch, k);
                                if (s != null) {
                                    return s;
                                }
                            }

                            if (latticeBudget <= 0) {
                                return null;
                            }
                        }
                    }
                }

                return null;
            }
        } else {
            return null;
        }
    }

    private static PlacementSolver.Solution latticeFaces(
        BlockPos target,
        BlockState desired,
        ItemStack stack,
        Vec3 eye,
        double reachSq,
        BlockPos hitBlock,
        boolean inside,
        float yaw,
        float pitch,
        int k
    ) {
        for (Direction face : Direction.values()) {
            PlacementSolver.Solution s = latticeSamples(target, desired, stack, eye, reachSq, hitBlock, face, inside, yaw, pitch, k);
            if (s != null) {
                return s;
            }
        }

        return null;
    }

    private static PlacementSolver.Solution latticeSamples(
        BlockPos target,
        BlockState desired,
        ItemStack stack,
        Vec3 eye,
        double reachSq,
        BlockPos hitBlock,
        Direction clickFace,
        boolean inside,
        float yaw,
        float pitch,
        int k
    ) {
        Vec3 faceCenter = Vec3.atCenterOf(hitBlock).add(normal(clickFace).scale(0.5));

        for (double u : LATTICE_SAMPLES) {
            for (double v : LATTICE_SAMPLES) {
                Vec3 sample = faceOffset(faceCenter, clickFace, u - 0.5, v - 0.5);
                PlacementSolver.Solution s = tryLattice(target, desired, stack, eye, reachSq, hitBlock, clickFace, sample, inside, yaw, pitch, k);
                if (s != null) {
                    return s;
                }
            }
        }

        return null;
    }

    private static PlacementSolver.Solution tryLattice(
        BlockPos target,
        BlockState desired,
        ItemStack stack,
        Vec3 eye,
        double reachSq,
        BlockPos hitBlock,
        Direction clickFace,
        Vec3 sample,
        boolean inside,
        float yaw,
        float pitch,
        int k
    ) {
        if (latticeBudget <= 0) {
            return null;
        } else if (inside && !faceVisible(eye, hitBlock, clickFace)) {
            return null;
        } else if (sample.subtract(eye).lengthSqr() < 1.0E-6) {
            return null;
        } else if (eye.distanceToSqr(sample) > reachSq) {
            return null;
        } else {
            Vec3 hitVec = validateRay(eye, sample, hitBlock, clickFace, inside);
            if (hitVec != null && !(eye.distanceToSqr(hitVec) > reachSq)) {
                BlockHitResult hit = new BlockHitResult(hitVec, clickFace, hitBlock, inside);
                latticeBudget -= 3;
                BlockState result = simulate(hit, stack, yaw, pitch, target);
                if (result != null && placementMatches(desired, result, target)) {
                    if (!inside) {
                        latticeBudget -= 8;
                        if (!cursorIndependent(hit, stack, yaw, pitch, target, result)) {
                            BlockHitResult traced = traceLook(yaw, pitch, Math.sqrt(reachSq));
                            if (!sameFace(hit, traced)) {
                                return null;
                            }

                            hit = traced;
                            result = simulate(traced, stack, yaw, pitch, target);
                            if (result == null || !placementMatches(desired, result, target)) {
                                return null;
                            }
                        }
                    }

                    for (float dy : new float[]{-1.0F, 1.0F}) {
                        BlockState drifted = simulate(hit, stack, yaw + dy, pitch, target);
                        if (drifted == null || !placementMatches(desired, drifted, target)) {
                            return null;
                        }
                    }

                    PlacementSolver.Solution candidate = new PlacementSolver.Solution(hit, InteractionHand.MAIN_HAND, yaw, pitch, result, k, false);
                    return confirmLook(candidate, target, desired, stack, yaw, pitch) ? candidate : null;
                } else {
                    return null;
                }
            } else {
                return null;
            }
        }
    }

    public static PlacementSolver.Solution prepareSent(PlacementSolver.Solution s, BlockPos target, BlockState desired, ItemStack stack, double reach) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && !stack.isEmpty()) {
            RotationUtils rot = RotationUtils.getInstance();
            BlockHitResult hit = s.hit();
            if (!hit.isInside()) {
                BlockState solved = s.latticeK() == null ? null : simulate(hit, stack, rot.getServerYaw(), rot.getServerPitch(), target);
                if (solved == null || !cursorIndependent(hit, stack, rot.getServerYaw(), rot.getServerPitch(), target, solved)) {
                    BlockHitResult traced = traceLook(rot.getServerYaw(), rot.getServerPitch(), reach);
                    if (!sameFace(hit, traced)) {
                        return null;
                    }

                    hit = traced;
                    if (!sameFace(traced, traceLook(rot.getSentYaw(), rot.getSentPitch(), reach))) {
                        return null;
                    }
                }
            }

            BlockState result = simulate(hit, stack, rot.getServerYaw(), rot.getServerPitch(), target);
            if (result != null && placementMatches(desired, result, target)) {
                PlacementSolver.Solution prepared = new PlacementSolver.Solution(hit, s.hand(), s.yaw(), s.pitch(), result, s.latticeK(), s.anyRotation());
                return confirmSent(prepared, target, desired, stack) ? prepared : null;
            } else {
                return null;
            }
        } else {
            return null;
        }
    }

    public static boolean confirmSent(PlacementSolver.Solution s, BlockPos target, BlockState desired, ItemStack stack) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && !stack.isEmpty()) {
            RotationUtils rot = RotationUtils.getInstance();
            return confirmLook(s, target, desired, stack, rot.getServerYaw(), rot.getServerPitch())
                && confirmLook(s, target, desired, stack, rot.getSentYaw(), rot.getSentPitch());
        } else {
            return false;
        }
    }

    private static boolean confirmLook(PlacementSolver.Solution s, BlockPos target, BlockState desired, ItemStack stack, float yaw, float pitch) {
        BlockState result = simulate(s.hit(), stack, yaw, pitch, target);
        if (result != null && result.equals(s.predicted()) && placementMatches(desired, result, target)) {
            Vec3 eye = MeteorClient.mc.player.getEyePosition();
            Vec3 end = eye.add(RotationUtils.getRotationVector(pitch, yaw).scale(MeteorClient.mc.player.blockInteractionRange() + 3.0));
            Vec3 cursor = (Vec3)new AABB(s.hit().getBlockPos()).clip(eye, end).orElse(null);
            if (cursor == null) {
                if (!s.hit().isInside() && s.latticeK() == null || !cursorIndependent(s.hit(), stack, yaw, pitch, target, result)) {
                    return false;
                }

                cursor = Vec3.atLowerCornerOf(s.hit().getBlockPos());
            }

            if (s.hit().getDirection().getAxis() != Axis.Y
                && (result.hasProperty(BlockStateProperties.SLAB_TYPE) || result.hasProperty(BlockStateProperties.HALF))) {
                int y = s.hit().getBlockPos().getY();
                if (!PlacementRules.sameCursorHalf(s.hit().getLocation().y - y, cursor.y - y)) {
                    return false;
                }
            }

            BlockHitResult reconstructed = new BlockHitResult(cursor, s.hit().getDirection(), s.hit().getBlockPos(), false);
            return result.equals(simulate(reconstructed, stack, yaw, pitch, target));
        } else {
            return false;
        }
    }

    private static boolean cursorIndependent(BlockHitResult hit, ItemStack stack, float yaw, float pitch, BlockPos target, BlockState result) {
        for (int x = 0; x <= 1; x++) {
            for (int y = 0; y <= 1; y++) {
                for (int z = 0; z <= 1; z++) {
                    Vec3 cursor = Vec3.atLowerCornerOf(hit.getBlockPos()).add(x, y, z);
                    BlockHitResult corner = new BlockHitResult(cursor, hit.getDirection(), hit.getBlockPos(), false);
                    if (!result.equals(simulate(corner, stack, yaw, pitch, target))) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    private static BlockHitResult traceLook(float yaw, float pitch, double reach) {
        Vec3 eye = MeteorClient.mc.player.getEyePosition();
        Vec3 end = eye.add(RotationUtils.getRotationVector(pitch, yaw).scale(reach));
        return MeteorClient.mc.level.clip(new ClipContext(eye, end, Block.OUTLINE, Fluid.NONE, MeteorClient.mc.player));
    }

    private static boolean sameFace(BlockHitResult expected, BlockHitResult traced) {
        return traced.getType() == Type.BLOCK
            && expected.getBlockPos().equals(traced.getBlockPos())
            && expected.getDirection() == traced.getDirection();
    }

    public static PlacementSolver.Solution revalidate(
        PlacementSolver.Solution s, BlockPos target, BlockState desired, ItemStack stack, double reach, boolean sprinting, boolean slow
    ) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            Vec3 eye = MeteorClient.mc.player.getEyePosition();
            double reachSq = reach * reach;
            BlockHitResult h = s.hit();
            if (s.anyRotation()) {
                latticeBudget = 400;
                return tryAnyRotation(target, desired, stack, eye, reachSq, h.getBlockPos(), h.getDirection(), h.getLocation());
            } else if (s.latticeK() == null) {
                return tryCandidate(target, desired, stack, eye, reachSq, h.getBlockPos(), h.getDirection(), h.getLocation(), h.isInside());
            } else {
                float realYaw = MeteorClient.mc.player.getYRot();
                latticeBudget = 800;

                for (int k : K_ORDER) {
                    if (PlacementRules.allowsLattice(k, sprinting, slow)) {
                        for (float pitch : LATTICE_PITCHES) {
                            PlacementSolver.Solution r = tryLattice(
                                target,
                                desired,
                                stack,
                                eye,
                                reachSq,
                                h.getBlockPos(),
                                h.getDirection(),
                                h.getLocation(),
                                h.isInside(),
                                realYaw + k * 45.0F,
                                pitch,
                                k
                            );
                            if (r != null) {
                                return r;
                            }
                        }
                    }
                }

                return null;
            }
        } else {
            return null;
        }
    }

    private static PlacementSolver.Solution solveAgainstFace(BlockPos target, BlockState desired, ItemStack stack, Vec3 eye, double reachSq) {
        for (Direction face : Direction.values()) {
            BlockPos neighbor = target.relative(face);
            BlockState neighborState = MeteorClient.mc.level.getBlockState(neighbor);
            if (!neighborState.canBeReplaced()
                && !neighborState.getCollisionShape(MeteorClient.mc.level, neighbor).isEmpty()
                && !clickTriggersAction(neighborState.getBlock())) {
                PlacementSolver.Solution s = trySamples(target, desired, stack, eye, reachSq, neighbor, face.getOpposite(), false);
                if (s != null) {
                    return s;
                }
            }
        }

        return null;
    }

    private static PlacementSolver.Solution solveFaces(
        BlockPos target, BlockState desired, ItemStack stack, Vec3 eye, double reachSq, BlockPos hitBlock, boolean inside
    ) {
        for (Direction face : Direction.values()) {
            PlacementSolver.Solution s = trySamples(target, desired, stack, eye, reachSq, hitBlock, face, inside);
            if (s != null) {
                return s;
            }
        }

        return null;
    }

    private static PlacementSolver.Solution trySamples(
        BlockPos target, BlockState desired, ItemStack stack, Vec3 eye, double reachSq, BlockPos hitBlock, Direction clickFace, boolean inside
    ) {
        Vec3 faceCenter = Vec3.atCenterOf(hitBlock).add(normal(clickFace).scale(0.5));

        for (double u : SAMPLES) {
            for (double v : SAMPLES) {
                Vec3 sample = faceOffset(faceCenter, clickFace, u - 0.5, v - 0.5);
                PlacementSolver.Solution s = tryCandidate(target, desired, stack, eye, reachSq, hitBlock, clickFace, sample, inside);
                if (s != null) {
                    return s;
                }
            }
        }

        return null;
    }

    private static PlacementSolver.Solution tryCandidate(
        BlockPos target,
        BlockState desired,
        ItemStack stack,
        Vec3 eye,
        double reachSq,
        BlockPos hitBlock,
        Direction clickFace,
        Vec3 sample,
        boolean inside
    ) {
        if (inside && !faceVisible(eye, hitBlock, clickFace)) {
            return null;
        } else if (sample.subtract(eye).lengthSqr() < 1.0E-6) {
            return null;
        } else if (eye.distanceToSqr(sample) > reachSq) {
            return null;
        } else {
            Vec3 hitVec = validateRay(eye, sample, hitBlock, clickFace, inside);
            if (hitVec != null && !(eye.distanceToSqr(hitVec) > reachSq)) {
                float[] rot = RotationUtils.getRotationsTo(eye, hitVec);
                BlockHitResult hit = new BlockHitResult(hitVec, clickFace, hitBlock, inside);
                BlockState result = simulate(hit, stack, rot[0], rot[1], target);
                if (result != null && placementMatches(desired, result, target)) {
                    float[] candidate = new float[]{-0.25F, 0.25F};
                    int var15 = candidate.length;
                    int var16 = 0;

                    while (var16 < var15) {
                        float d = candidate[var16];
                        BlockState jitteredYaw = simulate(hit, stack, rot[0] + d, rot[1], target);
                        if (jitteredYaw != null && placementMatches(desired, jitteredYaw, target)) {
                            BlockState jitteredPitch = simulate(hit, stack, rot[0], Math.clamp(rot[1] + d, -90.0F, 90.0F), target);
                            if (jitteredPitch != null && placementMatches(desired, jitteredPitch, target)) {
                                var16++;
                                continue;
                            }

                            return null;
                        }

                        return null;
                    }

                    PlacementSolver.Solution candidatex = new PlacementSolver.Solution(hit, InteractionHand.MAIN_HAND, rot[0], rot[1], result, null, false);
                    return confirmLook(candidatex, target, desired, stack, rot[0], rot[1]) ? candidatex : null;
                } else {
                    return null;
                }
            } else {
                return null;
            }
        }
    }

    private static Vec3 validateRay(Vec3 eye, Vec3 sample, BlockPos hitBlock, Direction clickFace, boolean inside) {
        if (inside) {
            return sample;
        } else {
            Vec3 dir = sample.subtract(eye);
            Vec3 end = eye.add(dir.scale(1.0 + 0.01 / dir.length()));
            BlockHitResult clip = MeteorClient.mc
                .level
                .clip(new ClipContext(eye, end, Block.OUTLINE, Fluid.NONE, MeteorClient.mc.player));
            if (clip.getType() != Type.BLOCK) {
                return null;
            } else {
                return clip.getBlockPos().equals(hitBlock) && clip.getDirection() == clickFace ? clip.getLocation() : null;
            }
        }
    }

    private static boolean faceVisible(Vec3 eye, BlockPos pos, Direction face) {
        return switch (face) {
            case DOWN -> eye.y < pos.getY();
            case UP -> eye.y > pos.getY() + 1.0;
            case NORTH -> eye.z < pos.getZ();
            case SOUTH -> eye.z > pos.getZ() + 1.0;
            case WEST -> eye.x < pos.getX();
            case EAST -> eye.x > pos.getX() + 1.0;
            default -> throw new MatchException(null, null);
        };
    }

    public static boolean faceVisible(Vec3 eye, Vec3 hitVec, Direction face) {
        return switch (face) {
            case DOWN -> eye.y < hitVec.y;
            case UP -> eye.y > hitVec.y;
            case NORTH -> eye.z < hitVec.z;
            case SOUTH -> eye.z > hitVec.z;
            case WEST -> eye.x < hitVec.x;
            case EAST -> eye.x > hitVec.x;
            default -> throw new MatchException(null, null);
        };
    }

    private static Vec3 faceOffset(Vec3 center, Direction face, double du, double dv) {
        return switch (face.getAxis()) {
            case X -> center.add(0.0, dv, du);
            case Y -> center.add(du, 0.0, dv);
            case Z -> center.add(du, dv, 0.0);
            default -> throw new MatchException(null, null);
        };
    }

    private static BlockState simulate(BlockHitResult hit, ItemStack stack, float yaw, float pitch, BlockPos target) {
        if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem) {
            if (hit.isInside()) {
                hit = new BlockHitResult(hit.getLocation(), hit.getDirection(), hit.getBlockPos(), false);
            }

            BlockPlaceContext ctx = new PlacementContextSim(MeteorClient.mc.player, InteractionHand.MAIN_HAND, stack, hit, yaw, pitch);
            if (!ctx.canPlace()) {
                return null;
            } else {
                ctx = blockItem.updatePlacementContext(ctx);
                return ctx != null && ctx.getClickedPos().equals(target) ? blockItem.getPlacementState(ctx) : null;
            }
        } else {
            return null;
        }
    }

    private static boolean clickTriggersAction(net.minecraft.world.level.block.Block block) {
        return BlockUtils.isClickable(block)
            || block instanceof RespawnAnchorBlock
            || block instanceof DragonEggBlock
            || block instanceof CakeBlock
            || block instanceof CandleCakeBlock
            || block instanceof FlowerPotBlock
            || block instanceof ComposterBlock
            || block instanceof AbstractCauldronBlock
            || block instanceof DiodeBlock
            || block instanceof LeverBlock
            || block instanceof SweetBerryBushBlock
            || block instanceof CaveVines;
    }

    public static boolean statesMatch(BlockState desired, BlockState actual, BlockPos pos) {
        return matches(desired, actual, pos, false);
    }

    public static boolean placementMatches(BlockState desired, BlockState result, BlockPos target) {
        return matches(desired, result, target, true);
    }

    private static boolean matches(BlockState desired, BlockState actual, BlockPos pos, boolean partial) {
        if (desired.getBlock() != actual.getBlock()) {
            return false;
        } else {
            boolean faces = faceDefinedByPlacement(desired);

            for (Property<?> prop : desired.getProperties()) {
                String name = prop.getName();
                if (!IGNORED.contains(name) && (faces || !CONNECTION.contains(name)) && !volatileFor(desired.getBlock(), name)) {
                    Comparable<?> want = desired.getValue(prop);
                    Comparable<?> have = actual.getValue(prop);
                    if (!want.equals(have)
                        && (
                            !partial
                                || prop != BlockStateProperties.SLAB_TYPE
                                || want != SlabType.DOUBLE
                                || have != SlabType.TOP && have != SlabType.BOTTOM
                        )) {
                        if (prop == BlockStateProperties.CHEST_TYPE) {
                            if (have != ChestType.SINGLE || partnerPresent(desired, pos)) {
                                return false;
                            }
                        } else if (partial && COUNT.contains(name)) {
                            if ((Integer)have >= (Integer)want) {
                                return false;
                            }
                        } else {
                            if (!partial || !faces || !CONNECTION.contains(name)) {
                                return false;
                            }

                            if (!Boolean.FALSE.equals(have)) {
                                return false;
                            }
                        }
                    }
                }
            }

            return true;
        }
    }

    private static boolean volatileFor(net.minecraft.world.level.block.Block block, String name) {
        return switch (name) {
            case "attached", "disarmed" -> block instanceof TripWireBlock || block instanceof TripWireHookBlock;
            default -> false;
        };
    }

    private static boolean partnerPresent(BlockState desired, BlockPos pos) {
        return desired.getValue(BlockStateProperties.CHEST_TYPE) == ChestType.SINGLE
            ? false
            : MeteorClient.mc.level.getBlockState(pos.relative(ChestBlock.getConnectedDirection(desired))).is(desired.getBlock());
    }

    public static boolean faceDefinedByPlacement(BlockState state) {
        return state.getBlock() instanceof MultifaceBlock;
    }

    private static Vec3 normal(Direction d) {
        return new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    public record Solution(BlockHitResult hit, InteractionHand hand, float yaw, float pitch, BlockState predicted, Integer latticeK, boolean anyRotation) {
    }
}
