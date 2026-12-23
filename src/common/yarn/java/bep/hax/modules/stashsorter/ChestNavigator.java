package bep.hax.modules.stashsorter;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalComposite;
import baritone.api.pathing.goals.GoalNear;
import bep.hax.util.BepCompat;
import bep.hax.util.ContainerGeometry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.block.BlockState;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.world.RaycastContext;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.world.RaycastContext.FluidHandling;
import net.minecraft.world.RaycastContext.ShapeType;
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
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null && canonical != null) {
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
                            BlockPos feet = MeteorClient.mc.player.getBlockPos();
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

                    double dist = BepCompat.pos(MeteorClient.mc.player).distanceTo(Vec3d.ofCenter(canonical));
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
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null && canonical != null) {
            Vec3d eye = MeteorClient.mc.player.getEyePos();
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
                        BlockPos p = half.add(dx, dy, dz);
                        if (seen.add(p) && standable(p) && inReach(eyeAt(p), halves)) {
                            candidates.add(p.toImmutable());
                        }
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            return List.of();
        } else {
            Vec3d me = BepCompat.pos(MeteorClient.mc.player);
            candidates.sort(Comparator.comparingDouble(px -> me.squaredDistanceTo(Vec3d.ofCenter(px))));
            List<BlockPos> visible = new ArrayList<>();
            int traced = 0;

            for (BlockPos p : candidates) {
                if (visible.size() >= 16 || traced >= 64) {
                    break;
                }

                traced++;
                Vec3d eye = eyeAt(p);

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
        BlockPos other = ContainerGeometry.otherHalf(MeteorClient.mc.world, canonical);
        return other == null ? List.of(canonical) : List.of(canonical, other);
    }

    private static Vec3d eyeAt(BlockPos feet) {
        return new Vec3d(feet.getX() + 0.5, feet.getY() + 1.62, feet.getZ() + 0.5);
    }

    private static boolean inReach(Vec3d eye, List<BlockPos> halves) {
        for (BlockPos half : halves) {
            if (cubeDistance(eye, half) <= 3.8) {
                return true;
            }
        }

        return false;
    }

    private static double cubeDistance(Vec3d eye, BlockPos pos) {
        double dx = Math.max(Math.max(pos.getX() - eye.x, 0.0), eye.x - (pos.getX() + 1));
        double dy = Math.max(Math.max(pos.getY() - eye.y, 0.0), eye.y - (pos.getY() + 1));
        double dz = Math.max(Math.max(pos.getZ() - eye.z, 0.0), eye.z - (pos.getZ() + 1));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Nullable
    private static BlockHitResult trace(Vec3d eye, BlockPos pos) {
        VoxelShape shape = MeteorClient.mc.world.getBlockState(pos).getOutlineShape(MeteorClient.mc.world, pos);
        Box box = shape.isEmpty() ? new Box(pos) : shape.getBoundingBox().offset(pos.getX(), pos.getY(), pos.getZ());
        Vec3d aim = new Vec3d(
            clamp(eye.x, box.minX, box.maxX),
            clamp(eye.y, box.minY, box.maxY),
            clamp(eye.z, box.minZ, box.maxZ)
        );
        Vec3d dir = aim.subtract(eye);
        double len = dir.length();
        if (len < 1.0E-4) {
            return null;
        } else {
            Vec3d end = aim.add(dir.multiply(0.1 / len));
            BlockHitResult hit = MeteorClient.mc
                .world
                .raycast(new RaycastContext(eye, end, ShapeType.OUTLINE, FluidHandling.NONE, MeteorClient.mc.player));
            return hit.getType() == Type.BLOCK && hit.getBlockPos().equals(pos) ? hit : null;
        }
    }

    private static boolean standable(BlockPos pos) {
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

    private static boolean regionLoaded(BlockPos pos) {
        return MeteorClient.mc.world.isPosLoaded(pos)
            && MeteorClient.mc.world.isPosLoaded(pos.add(4, 0, 4))
            && MeteorClient.mc.world.isPosLoaded(pos.add(4, 0, -4))
            && MeteorClient.mc.world.isPosLoaded(pos.add(-4, 0, 4))
            && MeteorClient.mc.world.isPosLoaded(pos.add(-4, 0, -4));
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
