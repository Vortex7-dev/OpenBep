package bep.hax.util.printer;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalComposite;
import baritone.api.pathing.goals.GoalNear;
import baritone.api.pathing.goals.GoalXZ;
import bep.hax.config.BepSettings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class PrinterNavigator {
    private static final int SPOT_RADIUS = 4;
    private static final int SPOT_UP = 3;
    private static final int SPOT_DOWN = 3;
    private static final double REACH_MARGIN = 0.5;
    private static final double EYE_HEIGHT = 1.62;
    private static final int MAX_SPOTS = 16;
    private static final int MAX_TRACES = 64;
    private static final int ISSUE_GRACE = 20;
    private static final int STALL_TICKS = 300;
    private static final int NEAR_RANGE = 3;
    private BlockPos target;
    private boolean column;
    private double reach;
    private Goal issued;
    private int tier;
    private int sinceIssue;
    private int ticks;
    private int budget = -1;
    private double bestDist = Double.MAX_VALUE;
    private int stallTicks;
    private String failure = "";
    private Boolean savedAllowBreak;
    private Boolean savedAllowPlace;

    public PrinterNavigator() {
    }

    public String failure() {
        return this.failure;
    }

    public boolean isTravelling() {
        return this.target != null;
    }

    public boolean externalPathing() {
        if (this.target != null) {
            return false;
        } else {
            IBaritone b = baritone();
            return b != null && (b.getPathingBehavior().isPathing() || b.getPathingControlManager().mostRecentInControl().isPresent());
        }
    }

    public void start(BlockPos target, boolean column, double reach) {
        this.stop();
        this.target = target.immutable();
        this.column = column;
        this.reach = reach;
        this.tier = 0;
        this.sinceIssue = 0;
        this.ticks = 0;
        this.budget = -1;
        this.stallTicks = 0;
        this.bestDist = Double.MAX_VALUE;
        this.failure = "";
        this.setSafePathing(true);
    }

    public PrinterNavigator.Status travel() {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && this.target != null) {
            IBaritone b = baritone();
            if (b == null) {
                this.failure = "Baritone is unavailable";
                this.stop();
                return PrinterNavigator.Status.UNREACHABLE;
            } else if (this.issued != null && b.getCustomGoalProcess().isActive() && b.getCustomGoalProcess().getGoal() != this.issued) {
                this.failure = "Baritone was given another goal";
                this.target = null;
                this.issued = null;
                this.setSafePathing(false);
                return PrinterNavigator.Status.UNREACHABLE;
            } else {
                if (this.budget < 0) {
                    this.budget = BepSettings.navTimeout() + (int)(this.distanceToTarget() * 10.0);
                }

                if (++this.ticks > this.budget) {
                    this.failure = "couldn't reach it in time";
                    this.stop();
                    return PrinterNavigator.Status.UNREACHABLE;
                } else {
                    this.sinceIssue++;
                    BlockPos feet = MeteorClient.mc.player.blockPosition();
                    boolean idle = this.issued != null
                        && this.sinceIssue > 20
                        && !b.getPathingBehavior().isPathing()
                        && b.getPathingBehavior().getInProgress().isEmpty()
                        && !b.getCustomGoalProcess().isActive();
                    if (idle && this.issued.isInGoal(feet)) {
                        this.stop();
                        return PrinterNavigator.Status.ARRIVED;
                    } else {
                        if (this.issued == null || idle) {
                            if (idle) {
                                this.tier++;
                            }

                            Goal goal = this.goalFor(this.tier);
                            if (goal == null) {
                                this.failure = "Baritone couldn't find a way there";
                                this.stop();
                                return PrinterNavigator.Status.UNREACHABLE;
                            }

                            if (goal.isInGoal(feet)) {
                                this.stop();
                                return PrinterNavigator.Status.ARRIVED;
                            }

                            this.issued = goal;
                            this.sinceIssue = 0;
                            b.getCustomGoalProcess().setGoalAndPath(goal);
                        }

                        double dist = this.distanceToTarget();
                        if (dist < this.bestDist - 0.5) {
                            this.bestDist = dist;
                            this.stallTicks = 0;
                        } else if (++this.stallTicks > 300) {
                            this.failure = "stopped making progress towards it";
                            this.stop();
                            return PrinterNavigator.Status.UNREACHABLE;
                        }

                        return PrinterNavigator.Status.TRAVELLING;
                    }
                }
            }
        } else {
            this.failure = "not in a world";
            this.stop();
            return PrinterNavigator.Status.UNREACHABLE;
        }
    }

    private double distanceToTarget() {
        return this.column
            ? Math.hypot(
                MeteorClient.mc.player.getX() - (this.target.getX() + 0.5),
                MeteorClient.mc.player.getZ() - (this.target.getZ() + 0.5)
            )
            : MeteorClient.mc.player.position().distanceTo(Vec3.atCenterOf(this.target));
    }

    public void stop() {
        boolean travelling = this.target != null;
        this.target = null;
        this.issued = null;
        this.sinceIssue = 0;

        try {
            IBaritone b = travelling ? baritone() : null;
            if (b != null && (b.getPathingBehavior().isPathing() || b.getPathingBehavior().getInProgress().isPresent() || b.getCustomGoalProcess().isActive())) {
                b.getPathingBehavior().cancelEverything();
            }
        } catch (Throwable var3) {
        }

        this.setSafePathing(false);
    }

    @Nullable
    private Goal goalFor(int attempt) {
        if (this.column) {
            return attempt == 0 ? new GoalXZ(this.target.getX(), this.target.getZ()) : null;
        } else {
            if (attempt == 0) {
                List<BlockPos> spots = standSpots(this.target, this.reach - 0.5);
                if (!spots.isEmpty()) {
                    return composite(spots);
                }

                this.tier = 1;
            }

            return attempt <= 1 ? new GoalNear(this.target, 3) : null;
        }
    }

    private static Goal composite(List<BlockPos> spots) {
        if (spots.size() == 1) {
            return new GoalBlock(spots.get(0));
        } else {
            Goal[] goals = new Goal[spots.size()];

            for (int i = 0; i < goals.length; i++) {
                goals[i] = new GoalBlock(spots.get(i));
            }

            return new GoalComposite(goals);
        }
    }

    static List<BlockPos> standSpots(BlockPos target, double reach) {
        Vec3 centre = Vec3.atCenterOf(target);
        double reachSq = reach * reach;
        List<BlockPos> candidates = new ArrayList<>();

        for (int dy = -3; dy <= 3; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    BlockPos p = target.offset(dx, dy, dz);
                    if ((dx != 0 || dz != 0 || dy < -1 || dy > 1) && !(eyeAt(p).distanceToSqr(centre) > reachSq) && standable(p)) {
                        candidates.add(p.immutable());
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
                if (clearLine(eyeAt(p), target)) {
                    visible.add(p);
                }
            }

            if (!visible.isEmpty()) {
                return visible;
            } else {
                return candidates.size() <= 16 ? candidates : candidates.subList(0, 16);
            }
        }
    }

    private static Vec3 eyeAt(BlockPos feet) {
        return new Vec3(feet.getX() + 0.5, feet.getY() + 1.62, feet.getZ() + 0.5);
    }

    private static boolean clearLine(Vec3 eye, BlockPos target) {
        BlockHitResult hit = MeteorClient.mc
            .level
            .clip(new ClipContext(eye, Vec3.atCenterOf(target), Block.COLLIDER, Fluid.NONE, MeteorClient.mc.player));
        return hit.getType() != Type.BLOCK || hit.getBlockPos().equals(target);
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

    private void setSafePathing(boolean on) {
        try {
            Settings s = BaritoneAPI.getSettings();
            if (on) {
                if (this.savedAllowBreak == null) {
                    this.savedAllowBreak = (Boolean)s.allowBreak.value;
                    this.savedAllowPlace = (Boolean)s.allowPlace.value;
                }

                s.allowBreak.value = false;
                s.allowPlace.value = false;
            } else if (this.savedAllowBreak != null) {
                s.allowBreak.value = this.savedAllowBreak;
                s.allowPlace.value = this.savedAllowPlace;
                this.savedAllowBreak = null;
                this.savedAllowPlace = null;
            }
        } catch (Throwable var3) {
        }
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
