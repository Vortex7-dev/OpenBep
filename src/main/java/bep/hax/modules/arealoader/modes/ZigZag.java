package bep.hax.modules.arealoader.modes;

import bep.hax.Bep;
import bep.hax.modules.arealoader.AreaLoader;
import bep.hax.modules.arealoader.AreaLoaderMode;
import bep.hax.modules.arealoader.AreaLoaderModes;
import bep.hax.util.Utils;
import java.io.File;
import java.io.FileReader;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import net.minecraft.util.math.BlockPos;

public class ZigZag extends AreaLoaderMode {
    private ZigZag.PathingDataZigZag pd;
    private BlockPos nextWaypointTarget = null;
    private static final int OVERWORLD_WAYPOINT_REACH = 10;

    public ZigZag() {
        super(AreaLoaderModes.ZigZag);
    }

    @Override
    protected AreaLoaderMode.PathingData pathingData() {
        return this.pd;
    }

    @Override
    protected void clearLegTargets() {
        this.nextWaypointTarget = null;
    }

    @Override
    public void onActivate() {
        super.onActivate();
        this.nextWaypointTarget = null;
        File file = this.getJsonFile(this.saveFileName());
        if (file != null && file.exists()) {
            try {
                this.debugInfo("Loading save file: " + file.getAbsolutePath() + " (" + file.length() + " bytes)");
                FileReader reader = new FileReader(file);

                try {
                    this.pd = (ZigZag.PathingDataZigZag)GSON.fromJson(reader, ZigZag.PathingDataZigZag.class);
                } catch (Throwable var6) {
                    try {
                        reader.close();
                    } catch (Throwable var5) {
                        var6.addSuppressed(var5);
                    }

                    throw var6;
                }

                reader.close();
                if (this.pd == null || this.pd.initialPos == null || this.pd.currPos == null) {
                    ChatUtils.error("SAVE FILE APPEARS CORRUPTED: missing required positions.", new Object[0]);
                    ChatUtils.error("NOT starting fresh to protect your progress. Please fix or clear the save file.", new Object[0]);
                    ChatUtils.error("Save file location: %s", new Object[]{file.getAbsolutePath()});
                    ChatUtils.error("Disabling module to prevent data loss.", new Object[0]);
                    this.pd = null;
                    this.disable();
                    return;
                }

                if (this.pd.legStartPos == null) {
                    this.pd.legStartPos = this.pd.currPos;
                }

                ChatUtils.info(
                    "Loaded saved ZigZag successfully. Current: %s, Legs completed: %s", new Object[]{this.pd.currPos.toShortString(), this.pd.legsCompleted}
                );
            } catch (Exception var7) {
                ChatUtils.error("Failed to load saved ZigZag path: %s", new Object[]{var7.getMessage()});
                ChatUtils.error("NOT starting fresh to protect your progress. Please check the save file.", new Object[0]);
                ChatUtils.error("Save file location: %s", new Object[]{file.getAbsolutePath()});
                Bep.LOG.error("Unexpected failure", var7);
                this.pd = null;
                this.disable();
                return;
            }
        } else {
            if (file == null) {
                this.debugInfo("Error: Cannot create save file path. Check save-name setting.");
            }

            this.pd = this.freshState();
            this.goingToStart = false;
            ChatUtils.info(
                "ZigZag started from origin: %s. Main direction: %.0f, Side direction: %.0f, Leg length: %d",
                new Object[]{this.pd.initialPos.toShortString(), this.pd.mainYaw, this.pd.sideYaw, this.searchArea.zigzagLegLength.get()}
            );
        }

        this.initializeFlightModes();
    }

    private ZigZag.PathingDataZigZag freshState() {
        float mainYaw = this.normalizeToCardinal(this.mc.player.getYaw());
        float sideYaw = normalizeYaw(mainYaw + 90.0F);
        return new ZigZag.PathingDataZigZag(this.mc.player.getBlockPos(), this.mc.player.getBlockPos(), mainYaw, mainYaw, sideYaw, true, true, 0);
    }

    @Override
    public void resetState() {
        this.pd = null;
        super.resetState();
    }

    @Override
    protected void onTickOverworld() {
        if (!this.tickOverworldGoToStart()) {
            int legLength = (Integer)this.searchArea.zigzagLegLength.get();
            int rowGap = (Integer)this.searchArea.zigzagRowGap.get();
            if (this.nextWaypointTarget == null) {
                this.calculateNextWaypoint(legLength, rowGap);
            }

            if (this.hasReachedOverworldWaypoint()) {
                this.turnAtWaypoint(this.nextWaypointTarget);
                this.calculateNextWaypoint(legLength, rowGap);
            } else {
                Utils.setPressed(this.mc.options.forwardKey, true);
                this.mc.player.setYaw((float)Rotations.getYaw(this.nextWaypointTarget.toCenterPos()));
            }
        }
    }

    private boolean hasReachedOverworldWaypoint() {
        if (this.horizontalDistanceTo(this.nextWaypointTarget) < 10.0) {
            return true;
        } else {
            float yaw = normalizeYaw(this.pd.yawDirection);
            if (yaw >= 315.0F || yaw < 45.0F) {
                return this.mc.player.getZ() >= this.nextWaypointTarget.getZ();
            } else if (yaw < 135.0F) {
                return this.mc.player.getX() <= this.nextWaypointTarget.getX();
            } else {
                return yaw < 225.0F
                    ? this.mc.player.getZ() <= this.nextWaypointTarget.getZ()
                    : this.mc.player.getX() >= this.nextWaypointTarget.getX();
            }
        }
    }

    private void turnAtWaypoint(BlockPos waypoint) {
        if (this.pd.onMainLeg) {
            this.pd.yawDirection = this.pd.sideYaw;
            this.pd.onMainLeg = false;
            this.pd.legStartPos = waypoint;
            this.pd.legsCompleted++;
            this.debugInfo("ZigZag: Finished main leg #%d, turning to side yaw=%.1f", new Object[]{this.pd.legsCompleted, this.pd.sideYaw});
        } else {
            this.pd.goingForward = !this.pd.goingForward;
            this.pd.yawDirection = this.pd.goingForward ? this.pd.mainYaw : normalizeYaw(this.pd.mainYaw + 180.0F);
            this.pd.onMainLeg = true;
            this.pd.legStartPos = waypoint;
            this.debugInfo("ZigZag: Finished side leg, turning to yaw=%.1f (goingForward=%b)", new Object[]{this.pd.yawDirection, this.pd.goingForward});
        }

        this.pd.currPos = waypoint;
        this.lastKnownGoodPosition = waypoint;
        super.saveToJsonExact(this.pd);
        this.nextWaypointTarget = null;
    }

    @Override
    protected void onTickNether() {
        if (this.searchArea.netherPathMode.get() != AreaLoader.NetherPathMode.BARITONE_ELYTRA) {
            this.mc.player.setYaw(this.pd.yawDirection);
        } else {
            int legLength = (Integer)this.searchArea.zigzagLegLength.get();
            int rowGap = (Integer)this.searchArea.zigzagRowGap.get();
            int reachDist = (Integer)this.searchArea.netherWaypointReachDistance.get();
            if (!this.tickNetherRecovery(reachDist)) {
                if (!this.tickNetherGoToStart(reachDist)) {
                    if (this.nextWaypointTarget == null) {
                        this.calculateNextWaypoint(legLength, rowGap);
                        if (this.nextWaypointTarget != null) {
                            this.debugInfo(
                                "ZigZag: New waypoint at X=%d Z=%d (onMainLeg=%b, yaw=%.1f)",
                                new Object[]{
                                    this.nextWaypointTarget.getX(), this.nextWaypointTarget.getZ(), this.pd.onMainLeg, this.pd.yawDirection
                                }
                            );
                            this.setBaritoneGoal(this.nextWaypointTarget);
                        }
                    } else if (!this.isElytraRecastRecovering()) {
                        if (!this.inNetherRecoveryCooldown(this.nextWaypointTarget)) {
                            if (!this.tickNetherOffTrack(this.getZigZagOffTrackDistance(), reachDist)) {
                                if (this.horizontalDistanceTo(this.nextWaypointTarget) < reachDist) {
                                    this.debugInfo(
                                        "ZigZag: Reached waypoint at X=%d Z=%d",
                                        new Object[]{this.nextWaypointTarget.getX(), this.nextWaypointTarget.getZ()}
                                    );
                                    this.turnAtWaypoint(this.nextWaypointTarget);
                                    this.calculateNextWaypoint(legLength, rowGap);
                                    if (this.nextWaypointTarget != null) {
                                        this.debugInfo(
                                            "ZigZag: Next waypoint at X=%d Z=%d",
                                            new Object[]{this.nextWaypointTarget.getX(), this.nextWaypointTarget.getZ()}
                                        );
                                        this.setBaritoneGoal(this.nextWaypointTarget);
                                    }
                                } else if (this.needsNewGoal()) {
                                    this.debugInfo("ZigZag: Baritone needs new goal, resetting");
                                    this.setBaritoneGoal(this.nextWaypointTarget);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private void calculateNextWaypoint(int legLength, int rowGap) {
        int distance = this.pd.onMainLeg ? legLength : rowGap;
        BlockPos startRef = this.pd.legStartPos != null ? this.pd.legStartPos : this.mc.player.getBlockPos();
        this.nextWaypointTarget = this.offsetByYaw(startRef, this.pd.yawDirection, distance);
        this.updateGoalWaypoint(this.nextWaypointTarget);
    }

    private BlockPos offsetByYaw(BlockPos from, float yawDirection, int distance) {
        return offsetByYaw(from, yawDirection, distance, this.mc.player.getBlockY());
    }

    public static BlockPos offsetByYaw(BlockPos from, float yawDirection, int distance, int y) {
        float yaw = normalizeYaw(yawDirection);
        int x = from.getX();
        int z = from.getZ();
        if (yaw >= 315.0F || yaw < 45.0F) {
            z += distance;
        } else if (yaw < 135.0F) {
            x -= distance;
        } else if (yaw < 225.0F) {
            z -= distance;
        } else {
            x += distance;
        }

        return new BlockPos(x, y, z);
    }

    public static BlockPos legStart(BlockPos origin, float mainYaw, float sideYaw, int legsCompleted, boolean goingForward, int legLength, int rowGap) {
        return offsetByYaw(
            offsetByYaw(origin, sideYaw, legsCompleted * rowGap, origin.getY()), mainYaw, goingForward ? 0 : legLength, origin.getY()
        );
    }

    private float normalizeToCardinal(float yaw) {
        yaw = normalizeYaw(yaw);
        if (yaw >= 315.0F || yaw < 45.0F) {
            return 0.0F;
        } else if (yaw >= 45.0F && yaw < 135.0F) {
            return 90.0F;
        } else {
            return yaw >= 135.0F && yaw < 225.0F ? 180.0F : 270.0F;
        }
    }

    private double getZigZagOffTrackDistance() {
        if (this.pd != null && this.pd.legStartPos != null && this.nextWaypointTarget != null) {
            BlockPos currentPos = this.mc.player.getBlockPos();
            float yaw = normalizeYaw(this.pd.yawDirection);
            boolean movingNS = yaw >= 315.0F || yaw < 45.0F || yaw >= 135.0F && yaw < 225.0F;
            return movingNS
                ? Math.abs(currentPos.getX() - this.pd.legStartPos.getX())
                : Math.abs(currentPos.getZ() - this.pd.legStartPos.getZ());
        } else {
            return 0.0;
        }
    }

    public static class PathingDataZigZag extends AreaLoaderMode.PathingData {
        public float mainYaw;
        public float sideYaw;
        public boolean goingForward;
        public boolean onMainLeg;
        public int legsCompleted;
        public BlockPos legStartPos;

        public PathingDataZigZag(
            BlockPos initialPos,
            BlockPos currPos,
            float yawDirection,
            float mainYaw,
            float sideYaw,
            boolean goingForward,
            boolean onMainLeg,
            int legsCompleted
        ) {
            this.initialPos = initialPos;
            this.currPos = currPos;
            this.yawDirection = yawDirection;
            this.mainYaw = mainYaw;
            this.sideYaw = sideYaw;
            this.goingForward = goingForward;
            this.onMainLeg = onMainLeg;
            this.legsCompleted = legsCompleted;
            this.legStartPos = currPos;
        }
    }
}
