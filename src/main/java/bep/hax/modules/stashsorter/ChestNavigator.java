package bep.hax.modules.stashsorter;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalComposite;
import baritone.api.pathing.goals.GoalNear;
import bep.hax.util.ContainerGeometry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public final class ChestNavigator {
    private static final int SPOT_RADIUS = 4;
    private static final int SPOT_UP = 3;
    private static final int SPOT_DOWN = 3;
    private static final double SPOT_REACH = 3.8;
    private static final double OPEN_REACH = 4.2;
    private static final double EYE_HEIGHT = 1.62;
    private static final int MAX_SPOTS = 16;
    private static final int MAX_TRACES = 64;
    private static final int MAX_ATTEMPTS = 3;
    private static final int ISSUE_GRACE = 20;
    private static final int STALL_TICKS = 400;
    private static final int COARSE_RANGE = 3;
    private BlockPos target;
    private Goal issued;
    private boolean issuedPrecise;
    private int sinceIssue;
    private int attempts;
    private double bestDist = Double.MAX_VALUE;
    private int stallTicks;
    private String failure = "";
    private Boolean savedAllowBreak;
    private Boolean savedAllowPlace;

    public ChestNavigator() {
    }

    public String failure() {
        return this.failure;
    }

    public String goalDescription() {
        return this.issued == null ? "no goal" : this.issued.toString();
    }

    public ChestNavigator.Status travelTo(BlockPos canonical) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && canonical != null) {
            if (!canonical.equals(this.target)) {
                this.stop();
                this.target = canonical;
                this.attempts = 0;
                this.stallTicks = 0;
                this.bestDist = Double.MAX_VALUE;
                this.failure = "";
            }

            if (this.openHit(canonical) != null) {
                this.stop();
                return ChestNavigator.Status.ARRIVED;
            } else {
                IBaritone b = baritone();
                if (b == null) {
                    this.failure = "Baritone is unavailable";
                    return ChestNavigator.Status.UNREACHABLE;
                } else {
                    this.sinceIssue++;
                    boolean precise = regionLoaded(canonical);
                    boolean phaseChanged = this.issued != null && precise != this.issuedPrecise;
                    boolean idle = this.issued != null
                        && !phaseChanged
                        && this.sinceIssue > 20
                        && !b.getPathingBehavior().isPathing()
                        && !b.getCustomGoalProcess().isActive();
                    if (this.issued == null || phaseChanged || idle) {
                        if (phaseChanged) {
                            this.attempts = 0;
                        }

                        if (idle) {
                            BlockPos feet = MeteorClient.mc.player.blockPosition();
                            if (this.issuedPrecise && this.issued.isInGoal(feet.getX(), feet.getY(), feet.getZ())) {
                                this.failure = "reached it but there's no clear click from the only spots near it";
                                return ChestNavigator.Status.UNREACHABLE;
                            }

                            if (++this.attempts > 3) {
                                this.failure = "Baritone couldn't find a way there";
                                return ChestNavigator.Status.UNREACHABLE;
                            }
                        }

                        Goal goal = (Goal)(precise ? this.preciseGoal(canonical) : new GoalNear(canonical, 3));
                        if (goal == null) {
                            this.failure = "nowhere to stand within reach of it";
                            return ChestNavigator.Status.UNREACHABLE;
                        }

                        this.issued = goal;
                        this.issuedPrecise = precise;
                        this.sinceIssue = 0;
                        b.getCustomGoalProcess().setGoalAndPath(goal);
                    }

                    double dist = MeteorClient.mc.player.position().distanceTo(Vec3.atCenterOf(canonical));
                    if (dist < this.bestDist - 0.5) {
                        this.bestDist = dist;
                        this.stallTicks = 0;
                    } else if (++this.stallTicks > 400) {
                        this.failure = "stopped making progress towards it";
                        return ChestNavigator.Status.UNREACHABLE;
                    }

                    return ChestNavigator.Status.TRAVELLING;
                }
            }
        } else {
            this.failure = "not in a world";
            return ChestNavigator.Status.UNREACHABLE;
        }
    }

    public void stop() {
        this.target = null;
        this.issued = null;
        this.sinceIssue = 0;

        try {
            IBaritone b = baritone();
            if (b != null && (b.getPathingBehavior().isPathing() || b.getCustomGoalProcess().isActive())) {
                b.getPathingBehavior().cancelEverything();
            }
        } catch (Throwable var2) {
        }
    }

    @Nullable
    public BlockHitResult openHit(BlockPos canonical) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && canonical != null) {
            Vec3 eye = MeteorClient.mc.player.getEyePosition();
            BlockHitResult best = null;
            double bestD = Double.MAX_VALUE;

            for (BlockPos half : halves(canonical)) {
                double d = cubeDistance(eye, half);
                if (!(d > 4.2) && !(d >= bestD)) {
                    BlockHitResult hit = trace(eye, half);
                    if (hit != null) {
                        best = hit;
                        bestD = d;
                    }
                }
            }

            return best;
        } else {
            return null;
        }
    }

    public void setSafePathing(boolean on) {
        if (!on) {
            this.restorePathing();
        } else {
            try {
                Settings s = BaritoneAPI.getSettings();
                if (this.savedAllowBreak == null) {
                    this.savedAllowBreak = (Boolean)s.allowBreak.value;
                    this.savedAllowPlace = (Boolean)s.allowPlace.value;
                }

                s.allowBreak.value = false;
                s.allowPlace.value = false;
            } catch (Throwable var3) {
            }
        }
    }

    public void restorePathing() {
        if (this.savedAllowBreak != null) {
            try {
                Settings s = BaritoneAPI.getSettings();
                s.allowBreak.value = this.savedAllowBreak;
                s.allowPlace.value = this.savedAllowPlace;
            } catch (Throwable var2) {
            }

            this.savedAllowBreak = null;
            this.savedAllowPlace = null;
        }
    }

    @Nullable
    private Goal preciseGoal(BlockPos canonical) {
        List<BlockPos> spots = this.standSpots(canonical);
        if (spots.isEmpty()) {
            return null;
        } else if (spots.size() == 1) {
            return new GoalBlock(spots.get(0));
        } else {
            Goal[] goals = new Goal[spots.size()];

            for (int i = 0; i < goals.length; i++) {
                goals[i] = new GoalBlock(spots.get(i));
            }

            return new GoalComposite(goals);
        }
    }

    private List<BlockPos> standSpots(BlockPos canonical) {
        List<BlockPos> halves = halves(canonical);
        Set<BlockPos> seen = new HashSet<>();
        List<BlockPos> candidates = new ArrayList<>();

        for (BlockPos half : halves) {
            for (int dy = -3; dy <= 3; dy++) {
                for (int dx = -4; dx <= 4; dx++) {
                    for (int dz = -4; dz <= 4; dz++) {
                        BlockPos p = half.offset(dx, dy, dz);
                        if (seen.add(p) && standable(p) && inReach(eyeAt(p), halves)) {
                            candidates.add(p.immutable());
                        }
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            return List.of();
        } else {
            Vec3 me = MeteorClient.mc.player.position();
            candidates.sort(Comparator.comparingDouble(px -> me.distanceToSqr(Vec3.atCenterOf(px))));
            List<BlockPos> visible = new ArrayList<>();
            int traced = 0;

            for (BlockPos p : candidates) {
                if (visible.size() >= 16 || traced >= 64) {
                    break;
                }

                traced++;
                Vec3 eye = eyeAt(p);

                for (BlockPos half : halves) {
                    if (cubeDistance(eye, half) <= 3.8 && trace(eye, half) != null) {
                        visible.add(p);
                        break;
                    }
                }
            }

            if (!visible.isEmpty()) {
                return visible;
            } else {
                return candidates.size() <= 16 ? candidates : candidates.subList(0, 16);
            }
        }
    }

    private static List<BlockPos> halves(BlockPos canonical) {
        BlockPos other = ContainerGeometry.otherHalf(MeteorClient.mc.level, canonical);
        return other == null ? List.of(canonical) : List.of(canonical, other);
    }

    private static Vec3 eyeAt(BlockPos feet) {
        return new Vec3(feet.getX() + 0.5, feet.getY() + 1.62, feet.getZ() + 0.5);
    }

    private static boolean inReach(Vec3 eye, List<BlockPos> halves) {
        for (BlockPos half : halves) {
            if (cubeDistance(eye, half) <= 3.8) {
                return true;
            }
        }

        return false;
    }

    private static double cubeDistance(Vec3 eye, BlockPos pos) {
        double dx = Math.max(Math.max(pos.getX() - eye.x, 0.0), eye.x - (pos.getX() + 1));
        double dy = Math.max(Math.max(pos.getY() - eye.y, 0.0), eye.y - (pos.getY() + 1));
        double dz = Math.max(Math.max(pos.getZ() - eye.z, 0.0), eye.z - (pos.getZ() + 1));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Nullable
    private static BlockHitResult trace(Vec3 eye, BlockPos pos) {
        VoxelShape shape = MeteorClient.mc.level.getBlockState(pos).getShape(MeteorClient.mc.level, pos);
        AABB box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos.getX(), pos.getY(), pos.getZ());
        Vec3 aim = new Vec3(
            clamp(eye.x, box.minX, box.maxX),
            clamp(eye.y, box.minY, box.maxY),
            clamp(eye.z, box.minZ, box.maxZ)
        );
        Vec3 dir = aim.subtract(eye);
        double len = dir.length();
        if (len < 1.0E-4) {
            return null;
        } else {
            Vec3 end = aim.add(dir.scale(0.1 / len));
            BlockHitResult hit = MeteorClient.mc
                .level
                .clip(new ClipContext(eye, end, Block.OUTLINE, Fluid.NONE, MeteorClient.mc.player));
            return hit.getType() == Type.BLOCK && hit.getBlockPos().equals(pos) ? hit : null;
        }
    }

    private static boolean standable(BlockPos pos) {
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

    private static boolean regionLoaded(BlockPos pos) {
        return MeteorClient.mc.level.isLoaded(pos)
            && MeteorClient.mc.level.isLoaded(pos.offset(4, 0, 4))
            && MeteorClient.mc.level.isLoaded(pos.offset(4, 0, -4))
            && MeteorClient.mc.level.isLoaded(pos.offset(-4, 0, 4))
            && MeteorClient.mc.level.isLoaded(pos.offset(-4, 0, -4));
    }

    private static double clamp(double v, double min, double max) {
        return v < min ? min : Math.min(v, max);
    }

    @Nullable
    private static IBaritone baritone() {
        try {
            return BaritoneAPI.getProvider().getPrimaryBaritone();
        } catch (Throwable var1) {
            return null;
        }
    }

    public static enum Status {
        TRAVELLING,
        ARRIVED,
        UNREACHABLE;

        private Status() {
        }
    }
}
