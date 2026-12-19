package bep.hax.modules.arealoader.modes;

import bep.hax.Bep;
import bep.hax.modules.arealoader.AreaLoader;
import bep.hax.modules.arealoader.AreaLoaderMode;
import bep.hax.modules.arealoader.AreaLoaderModes;
import bep.hax.util.Lang;
import bep.hax.util.Utils;
import java.io.File;
import java.io.FileReader;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.AutoReconnect;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import net.minecraft.util.math.BlockPos;
import net.minecraft.text.Text;
import net.minecraft.network.packet.s2c.common.DisconnectS2CPacket;

public class Rectangle extends AreaLoaderMode {
    private Rectangle.PathingDataRectangle pd;
    private BlockPos nextWaypointTarget = null;

    public Rectangle() {
        super(AreaLoaderModes.Rectangle);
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
                    this.pd = (Rectangle.PathingDataRectangle)GSON.fromJson(reader, Rectangle.PathingDataRectangle.class);
                } catch (Throwable var6) {
                    try {
                        reader.close();
                    } catch (Throwable var5) {
                        var6.addSuppressed(var5);
                    }

                    throw var6;
                }

                reader.close();
                if (this.pd == null || this.pd.initialPos == null || this.pd.targetPos == null || this.pd.currPos == null) {
                    ChatUtils.error("SAVE FILE APPEARS CORRUPTED: missing required positions.", new Object[0]);
                    ChatUtils.error("NOT starting fresh to protect your progress. Please fix or clear the save file.", new Object[0]);
                    ChatUtils.error("Save file location: %s", new Object[]{file.getAbsolutePath()});
                    ChatUtils.error("Disabling module to prevent data loss.", new Object[0]);
                    this.pd = null;
                    this.disable();
                    return;
                }

                this.debugInfo("Loaded saved Rectangle successfully. Current position: " + this.pd.currPos.toShortString());
                this.printRectangleEstimate();
            } catch (Exception var7) {
                ChatUtils.error("Failed to load saved Rectangle data: %s", new Object[]{var7.getMessage()});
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
            this.debugInfo(
                "Rectangle starting at "
                    + this.pd.currPos.toShortString()
                    + ". Will scan from "
                    + this.pd.initialPos.toShortString()
                    + " to "
                    + this.pd.targetPos.toShortString()
            );
        }

        this.initializeFlightModes();
    }

    private Rectangle.PathingDataRectangle freshState() {
        BlockPos playerPos = this.mc.player.getBlockPos();
        BlockPos startPos = (BlockPos)this.searchArea.startPos.get();
        BlockPos targetPos = (BlockPos)this.searchArea.targetPos.get();
        if (startPos.equals(BlockPos.ORIGIN)) {
            startPos = playerPos;
            this.debugInfo("Start position not configured, using player position: " + playerPos.toShortString());
        }

        if (targetPos.equals(BlockPos.ORIGIN)) {
            targetPos = startPos.add(10000, 0, 10000);
            this.debugInfo("End position not configured, using default offset: " + targetPos.toShortString());
        }

        float initialYaw = startPos.getX() < targetPos.getX() ? -90.0F : 90.0F;
        return new Rectangle.PathingDataRectangle(startPos, targetPos, startPos, initialYaw, true, startPos.getZ());
    }

    @Override
    public void resetState() {
        this.pd = null;
        super.resetState();
    }

    private void printRectangleEstimate() {
        double speedBPS = (Double)this.searchArea.boatFlySpeed.get();
        double rowDistance = Math.abs(this.pd.initialPos.getX() - this.pd.targetPos.getX());
        int blockGap = 16 * (Integer)this.searchArea.rowGap.get();
        int remainingZDistance = Math.abs(this.pd.currPos.getZ() - this.pd.targetPos.getZ());
        int rowCount = remainingZDistance / blockGap;
        double totalBlocks = rowCount * (rowDistance + blockGap);
        long totalSeconds = (long)(totalBlocks / speedBPS);
        long hours = totalSeconds / 3600L;
        long minutes = totalSeconds % 3600L / 60L;
        long seconds = totalSeconds % 60L;
        this.debugInfo(
            "Completion will take an estimated %02d hours %02d minutes %02d seconds with boatfly at a speed of %.2f and a gap of %d chunks between paths.",
            new Object[]{hours, minutes, seconds, speedBPS, this.searchArea.rowGap.get()}
        );
    }

    @Override
    protected void onTickOverworld() {
        if (!this.tickOverworldGoToStart()) {
            Utils.setPressed(this.mc.options.forwardKey, true);
            this.mc.player.setYaw(this.pd.yawDirection);
            if (this.pd.mainPath
                && (
                    this.pd.yawDirection == -90.0F
                            && this.mc.player.getX() >= Math.max(this.pd.initialPos.getX(), this.pd.targetPos.getX())
                        || this.pd.yawDirection == 90.0F
                            && this.mc.player.getX() <= Math.min(this.pd.initialPos.getX(), this.pd.targetPos.getX())
                )) {
                if (this.isFinalRow()) {
                    this.onComplete();
                    return;
                }

                this.pd.yawDirection = this.mc.player.getZ() < this.pd.targetPos.getZ() ? 0.0F : 180.0F;
                this.pd.mainPath = false;
            } else if (!this.pd.mainPath
                && Math.abs(this.mc.player.getZ() - this.pd.lastCompleteRowZ) >= 16 * (Integer)this.searchArea.rowGap.get()) {
                this.pd.lastCompleteRowZ = (int)this.mc.player.getZ();
                this.pd.yawDirection = this.mc.player.getX() > (this.pd.initialPos.getX() + this.pd.targetPos.getX()) / 2.0
                    ? 90.0F
                    : -90.0F;
                this.pd.mainPath = true;
            }
        }
    }

    @Override
    protected void onTickNether() {
        if (this.searchArea.netherPathMode.get() != AreaLoader.NetherPathMode.BARITONE_ELYTRA) {
            this.mc.player.setYaw(this.pd.yawDirection);
        } else {
            int blockGap = 16 * (Integer)this.searchArea.rowGap.get();
            int reachDist = (Integer)this.searchArea.netherWaypointReachDistance.get();
            if (!this.tickNetherRecovery(reachDist)) {
                if (!this.tickNetherGoToStart(reachDist)) {
                    if (this.nextWaypointTarget == null) {
                        this.calculateNextWaypoint();
                        if (this.nextWaypointTarget != null) {
                            this.debugInfo(
                                "Rectangle: New waypoint at X=%d Z=%d (mainPath=%b, yaw=%.1f)",
                                new Object[]{
                                    this.nextWaypointTarget.getX(), this.nextWaypointTarget.getZ(), this.pd.mainPath, this.pd.yawDirection
                                }
                            );
                            this.setBaritoneGoal(this.nextWaypointTarget);
                        }
                    } else if (!this.isElytraRecastRecovering()) {
                        if (!this.inNetherRecoveryCooldown(this.nextWaypointTarget)) {
                            if (!this.tickNetherOffTrack(this.getRectangleOffTrackDistance(), reachDist)) {
                                double distToWaypoint = this.horizontalDistanceTo(this.nextWaypointTarget);
                                if (distToWaypoint < reachDist) {
                                    this.debugInfo(
                                        "Rectangle: Reached waypoint at X=%d Z=%d",
                                        new Object[]{this.nextWaypointTarget.getX(), this.nextWaypointTarget.getZ()}
                                    );
                                    if (this.pd.mainPath) {
                                        int rowEndX = this.pd.yawDirection == -90.0F
                                            ? Math.max(this.pd.initialPos.getX(), this.pd.targetPos.getX())
                                            : Math.min(this.pd.initialPos.getX(), this.pd.targetPos.getX());
                                        boolean reachedRowEnd = Math.abs(this.nextWaypointTarget.getX() - rowEndX) < reachDist;
                                        if (reachedRowEnd) {
                                            if (this.isFinalRow()) {
                                                this.onComplete();
                                                return;
                                            }

                                            this.pd.yawDirection = this.nextWaypointTarget.getZ() < this.pd.targetPos.getZ() ? 0.0F : 180.0F;
                                            this.pd.mainPath = false;
                                            this.debugInfo("Rectangle: Reached row end, turning to yaw=%.1f", new Object[]{this.pd.yawDirection});
                                        }
                                    } else {
                                        int targetRowZ = this.pd.lastCompleteRowZ + (this.pd.yawDirection == 0.0F ? blockGap : -blockGap);
                                        boolean reachedNextRow = Math.abs(this.nextWaypointTarget.getZ() - targetRowZ) < reachDist;
                                        if (reachedNextRow) {
                                            this.pd.lastCompleteRowZ = this.nextWaypointTarget.getZ();
                                            this.pd.yawDirection = this.nextWaypointTarget.getX()
                                                    > (this.pd.initialPos.getX() + this.pd.targetPos.getX()) / 2.0
                                                ? 90.0F
                                                : -90.0F;
                                            this.pd.mainPath = true;
                                            this.debugInfo(
                                                "Rectangle: Reached next row at Z=%d, turning to yaw=%.1f",
                                                new Object[]{this.pd.lastCompleteRowZ, this.pd.yawDirection}
                                            );
                                        }
                                    }

                                    this.pd.currPos = this.nextWaypointTarget;
                                    this.lastKnownGoodPosition = this.nextWaypointTarget;
                                    super.saveToJsonExact(this.pd);
                                    this.nextWaypointTarget = null;
                                    this.calculateNextWaypoint();
                                    if (this.nextWaypointTarget != null) {
                                        this.debugInfo(
                                            "Rectangle: Next waypoint at X=%d Z=%d",
                                            new Object[]{this.nextWaypointTarget.getX(), this.nextWaypointTarget.getZ()}
                                        );
                                        this.setBaritoneGoal(this.nextWaypointTarget);
                                    }
                                } else if (this.needsNewGoal()) {
                                    this.debugInfo("Rectangle: Baritone needs new goal, resetting");
                                    this.setBaritoneGoal(this.nextWaypointTarget);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private void calculateNextWaypoint() {
        int blockGap = 16 * (Integer)this.searchArea.rowGap.get();
        BlockPos currentRef = this.pd.currPos != null ? this.pd.currPos : this.mc.player.getBlockPos();
        int targetX;
        int targetZ;
        if (this.pd.mainPath) {
            if (this.pd.yawDirection == -90.0F) {
                targetX = Math.max(this.pd.initialPos.getX(), this.pd.targetPos.getX());
            } else {
                targetX = Math.min(this.pd.initialPos.getX(), this.pd.targetPos.getX());
            }

            targetZ = this.pd.lastCompleteRowZ;
        } else {
            targetX = currentRef.getX();
            if (this.pd.yawDirection == 0.0F) {
                targetZ = this.pd.lastCompleteRowZ + blockGap;
            } else {
                targetZ = this.pd.lastCompleteRowZ - blockGap;
            }
        }

        this.nextWaypointTarget = new BlockPos(targetX, this.mc.player.getBlockY(), targetZ);
        this.updateGoalWaypoint(this.nextWaypointTarget);
    }

    private boolean isFinalRow() {
        int targetZ = this.pd.targetPos.getZ();
        return 2 * Math.abs(targetZ - this.pd.lastCompleteRowZ) <= 16 * (Integer)this.searchArea.rowGap.get()
            || Integer.signum(this.pd.lastCompleteRowZ - targetZ) * Integer.signum(this.pd.initialPos.getZ() - targetZ) < 0;
    }

    private void onComplete() {
        Utils.setPressed(this.mc.options.forwardKey, false);
        this.searchArea.toggle();
        if ((Boolean)this.searchArea.disconnectOnCompletion.get()) {
            AutoReconnect autoReconnect = (AutoReconnect)Modules.get().get(AutoReconnect.class);
            if (autoReconnect.isActive()) {
                autoReconnect.toggle();
            }

            this.mc.player.networkHandler.onDisconnect(new DisconnectS2CPacket(Text.literal(Lang.tr("[Search Area] Path is complete"))));
        }
    }

    private double getRectangleOffTrackDistance() {
        if (this.pd == null) {
            return 0.0;
        } else {
            BlockPos currentPos = this.mc.player.getBlockPos();
            if (this.pd.mainPath) {
                return Math.abs(currentPos.getZ() - this.pd.lastCompleteRowZ);
            } else {
                return this.nextWaypointTarget != null ? Math.abs(currentPos.getX() - this.nextWaypointTarget.getX()) : 0.0;
            }
        }
    }

    public static class PathingDataRectangle extends AreaLoaderMode.PathingData {
        public BlockPos targetPos;
        public int lastCompleteRowZ;

        public PathingDataRectangle(BlockPos initialPos, BlockPos targetPos, BlockPos currPos, float yawDirection, boolean mainPath, int lastCompleteRowZ) {
            this.initialPos = initialPos;
            this.targetPos = targetPos;
            this.currPos = currPos;
            this.yawDirection = yawDirection;
            this.mainPath = mainPath;
            this.lastCompleteRowZ = lastCompleteRowZ;
        }
    }
}
