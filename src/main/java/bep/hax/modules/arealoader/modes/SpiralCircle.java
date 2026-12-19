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

public class SpiralCircle extends AreaLoaderMode {
    private static final double TWO_PI = Math.PI * 2;
    private static final double QUARTER_TURN = Math.PI / 2;
    private static final int MAX_WAYPOINT_SKIP = 16;
    private SpiralCircle.PathingDataSpiralCircle pd;
    private BlockPos legStartPoint = null;
    private BlockPos nextWaypoint = null;
    private long lastWaypointSaveTime = 0L;
    private static final long WAYPOINT_SAVE_INTERVAL_MS = 3000L;

    public SpiralCircle() {
        super(AreaLoaderModes.SpiralCircle);
    }

    @Override
    protected AreaLoaderMode.PathingData pathingData() {
        return this.pd;
    }

    @Override
    protected void clearLegTargets() {
        this.legStartPoint = null;
        this.nextWaypoint = null;
    }

    @Override
    public void onActivate() {
        super.onActivate();
        this.legStartPoint = null;
        this.nextWaypoint = null;
        this.lastWaypointSaveTime = 0L;
        File file = this.getJsonFile(this.saveFileName());
        if (file == null) {
            this.debugInfo("Error: Cannot create save file path. Check save-name setting.");
            this.pd = new SpiralCircle.PathingDataSpiralCircle(this.mc.player.getBlockPos(), this.mc.player.getBlockPos(), 0.0, 0.0);
            this.goingToStart = false;
        } else if (!file.exists()) {
            this.pd = new SpiralCircle.PathingDataSpiralCircle(this.mc.player.getBlockPos(), this.mc.player.getBlockPos(), 0.0, 0.0);
            this.goingToStart = false;
            this.debugInfo(
                "Circle spiral started from origin: " + this.pd.spiralOrigin.toShortString() + " (no save file found at: " + file.getAbsolutePath() + ")"
            );
        } else {
            try {
                this.debugInfo("Loading save file: " + file.getAbsolutePath() + " (" + file.length() + " bytes)");
                FileReader reader = new FileReader(file);

                try {
                    this.pd = (SpiralCircle.PathingDataSpiralCircle)GSON.fromJson(reader, SpiralCircle.PathingDataSpiralCircle.class);
                } catch (Throwable var8) {
                    try {
                        reader.close();
                    } catch (Throwable var7) {
                        var8.addSuppressed(var7);
                    }

                    throw var8;
                }

                reader.close();
                boolean var10 = false;
                String corruptionReason = "";
                if (this.pd == null) {
                    var10 = true;
                    corruptionReason = "pd is null";
                } else if (this.pd.spiralOrigin == null && this.pd.initialPos == null) {
                    var10 = true;
                    corruptionReason = "both spiralOrigin and initialPos are null";
                } else if (this.pd.currPos == null) {
                    var10 = true;
                    corruptionReason = "currPos is null";
                } else if (!Double.isNaN(this.pd.theta) && !Double.isNaN(this.pd.legStartTheta) && !(this.pd.theta < 0.0) && !(this.pd.legStartTheta < 0.0)) {
                    BlockPos origin = this.pd.spiralOrigin != null ? this.pd.spiralOrigin : this.pd.initialPos;
                    if (this.pd.legStartTheta == 0.0 && this.pd.theta == 0.0) {
                        double distFromOrigin = Math.sqrt(this.pd.currPos.getSquaredDistance(origin));
                        if (distFromOrigin > 1000.0) {
                            var10 = true;
                            corruptionReason = String.format("theta is 0 but currPos is %.0f blocks from origin - save may have been reset", distFromOrigin);
                        }
                    }
                } else {
                    var10 = true;
                    corruptionReason = "theta values are invalid (theta=" + this.pd.theta + ", legStartTheta=" + this.pd.legStartTheta + ")";
                }

                if (var10) {
                    ChatUtils.error("SAVE FILE APPEARS CORRUPTED: %s", new Object[]{corruptionReason});
                    ChatUtils.error("NOT starting fresh to protect your progress. Please fix the save file manually.", new Object[0]);
                    ChatUtils.error("Save file location: %s", new Object[]{file.getAbsolutePath()});
                    ChatUtils.error("Disabling module to prevent data loss.", new Object[0]);
                    this.pd = null;
                    this.disable();
                    return;
                }

                if (this.pd.spiralOrigin == null) {
                    this.pd.spiralOrigin = this.pd.initialPos;
                    this.debugInfo("Loaded legacy save - set origin to: " + this.pd.spiralOrigin.toShortString());
                }

                if (this.pd.legStartTheta > this.pd.theta) {
                    this.pd.legStartTheta = this.pd.theta;
                }

                this.debugInfo(
                    "Loaded saved path successfully. Origin: " + this.pd.spiralOrigin.toShortString() + ", Current: " + this.pd.currPos.toShortString()
                );
                this.debugInfo(
                    "Circle spiral state: theta=%.3f rad (%.1f loops), radius=%.0f",
                    new Object[]{this.pd.theta, this.pd.theta / (Math.PI * 2), radiusPerRadian(this.blockGap()) * this.pd.theta}
                );
            } catch (Exception var9) {
                ChatUtils.error("Failed to load saved path: %s", new Object[]{var9.getMessage()});
                ChatUtils.error("NOT starting fresh to protect your progress. Please check the save file.", new Object[0]);
                ChatUtils.error("Save file location: %s", new Object[]{file.getAbsolutePath()});
                Bep.LOG.error("Unexpected failure", var9);
                this.pd = null;
                this.disable();
                return;
            }
        }

        this.initializeFlightModes();
    }

    @Override
    public void resetState() {
        this.pd = null;
        this.lastWaypointSaveTime = 0L;
        super.resetState();
    }

    @Override
    protected void onTickOverworld() {
        if (!this.tickOverworldGoToStart()) {
            if (!this.tickOverworldRecovery()) {
                int blockGap = this.blockGap();
                double arcStep = ((Integer)this.searchArea.circleSegmentLength.get()).intValue();
                int reachSetting = (Integer)this.searchArea.spiralCornerReachDistance.get();
                this.ensureWaypoint(blockGap, arcStep);
                boolean advanced = false;

                for (int i = 0; i < 16 && this.hasReachedWaypoint(reachSetting); i++) {
                    this.advanceWaypoint(blockGap, arcStep);
                    advanced = true;
                }

                if (advanced) {
                    this.pd.currPos = this.legStartPoint;
                    this.debugInfo(
                        "Circle spiral: waypoint reached, now heading to X=%d Z=%d (theta=%.3f, %.2f loops, radius=%.0f)",
                        new Object[]{
                            this.nextWaypoint.getX(),
                            this.nextWaypoint.getZ(),
                            this.pd.theta,
                            this.pd.theta / (Math.PI * 2),
                            radiusPerRadian(blockGap) * this.pd.theta
                        }
                    );
                    long now = System.currentTimeMillis();
                    if (now - this.lastWaypointSaveTime >= 3000L) {
                        this.lastWaypointSaveTime = now;
                        super.saveToJsonExact(this.pd);
                    }
                }

                this.updateGoalWaypoint(this.nextWaypoint);
                BlockPos expectedPos = this.calculateExpectedPosition();
                double offTrackDistance = this.getOffTrackDistance(expectedPos);
                if (offTrackDistance > ((Integer)this.searchArea.spiralMaxOffTrackDistance.get()).intValue()) {
                    this.debugInfo(
                        "Off-track by %.0f blocks! Expected near X=%d Z=%d. Saving state and initiating recovery...",
                        new Object[]{offTrackDistance, expectedPos.getX(), expectedPos.getZ()}
                    );
                    this.startRecovery(expectedPos);
                } else {
                    Utils.setPressed(this.mc.options.forwardKey, true);
                    float yawToTarget = (float)Rotations.getYaw(this.nextWaypoint.toCenterPos());
                    this.mc.player.setYaw(yawToTarget);
                    this.pd.yawDirection = normalizeYaw(yawToTarget);
                    this.supposedYaw = this.pd.yawDirection;
                    if (radiusPerRadian(blockGap) * this.pd.legStartTheta >= 100.0) {
                        this.checkTurnDrift(offTrackDistance, expectedPos);
                    } else {
                        this.resetDriftDetectors();
                    }
                }
            }
        }
    }

    @Override
    protected void onTickNether() {
        if (this.searchArea.netherPathMode.get() == AreaLoader.NetherPathMode.BARITONE_ELYTRA) {
            int blockGap = this.blockGap();
            double arcStep = Math.max((Integer)this.searchArea.circleSegmentLength.get(), (Integer)this.searchArea.netherWaypointDistance.get());
            int reachDist = (Integer)this.searchArea.netherWaypointReachDistance.get();
            if (!this.tickNetherGoToStart(reachDist)) {
                if (this.nextWaypoint == null) {
                    this.ensureWaypoint(blockGap, arcStep);
                    this.updateGoalWaypoint(this.nextWaypoint);
                    this.setBaritoneGoal(this.nextWaypoint);
                } else {
                    boolean advanced = false;

                    for (int i = 0; i < 16 && this.hasReachedWaypoint(reachDist); i++) {
                        this.advanceWaypoint(blockGap, arcStep);
                        advanced = true;
                    }

                    if (advanced) {
                        this.pd.currPos = this.legStartPoint;
                        super.saveToJsonExact(this.pd);
                        this.updateGoalWaypoint(this.nextWaypoint);
                        this.setBaritoneGoal(this.nextWaypoint);
                        this.debugInfo(
                            "Circle spiral: reached waypoint, next target X=%d Z=%d (theta=%.3f, radius=%.0f) (saved)",
                            new Object[]{
                                this.nextWaypoint.getX(), this.nextWaypoint.getZ(), this.pd.theta, radiusPerRadian(blockGap) * this.pd.theta
                            }
                        );
                    } else if (this.needsNewGoal()) {
                        this.debugInfo("Circle spiral: Baritone needs new goal, resetting to waypoint target");
                        this.setBaritoneGoal(this.nextWaypoint);
                    }
                }
            }
        }
    }

    private void ensureWaypoint(int blockGap, double arcStep) {
        if (this.pd.theta <= this.pd.legStartTheta + 1.0E-9) {
            this.pd.theta = this.nextTheta(this.pd.legStartTheta, blockGap, arcStep);
            this.legStartPoint = null;
            this.nextWaypoint = null;
        }

        if (this.legStartPoint == null) {
            this.legStartPoint = this.pointAt(this.pd.legStartTheta, blockGap);
        }

        if (this.nextWaypoint == null) {
            this.nextWaypoint = this.pointAt(this.pd.theta, blockGap);
        }
    }

    private void advanceWaypoint(int blockGap, double arcStep) {
        this.pd.legStartTheta = this.pd.theta;
        this.pd.theta = this.nextTheta(this.pd.theta, blockGap, arcStep);
        this.legStartPoint = this.pointAt(this.pd.legStartTheta, blockGap);
        this.nextWaypoint = this.pointAt(this.pd.theta, blockGap);
    }

    private boolean hasReachedWaypoint(int reachSetting) {
        double chord = distanceXZ(
            this.legStartPoint.getX(), this.legStartPoint.getZ(), this.nextWaypoint.getX(), this.nextWaypoint.getZ()
        );
        double distToWaypoint = Math.sqrt(
            this.mc
                .player
                .getBlockPos()
                .getSquaredDistance(this.nextWaypoint.getX(), this.mc.player.getY(), this.nextWaypoint.getZ())
        );
        if (distToWaypoint > Math.max((double)((Integer)this.searchArea.spiralMaxOffTrackDistance.get()).intValue(), chord * 1.5)) {
            return false;
        } else {
            double reach = Math.min((double)reachSetting, Math.max(2.0, chord * 0.5));
            return distToWaypoint < reach ? true : this.projectionAlongLeg() >= 1.0;
        }
    }

    private double projectionAlongLeg() {
        double dx = this.nextWaypoint.getX() - this.legStartPoint.getX();
        double dz = this.nextWaypoint.getZ() - this.legStartPoint.getZ();
        double lenSq = dx * dx + dz * dz;
        return lenSq < 1.0E-6
            ? 1.0
            : (
                    (this.mc.player.getX() - this.legStartPoint.getX()) * dx
                        + (this.mc.player.getZ() - this.legStartPoint.getZ()) * dz
                )
                / lenSq;
    }

    private BlockPos calculateExpectedPosition() {
        double t = Math.max(0.0, Math.min(1.0, this.projectionAlongLeg()));
        double dx = this.nextWaypoint.getX() - this.legStartPoint.getX();
        double dz = this.nextWaypoint.getZ() - this.legStartPoint.getZ();
        return new BlockPos(
            (int)Math.round(this.legStartPoint.getX() + t * dx),
            this.mc.player.getBlockY(),
            (int)Math.round(this.legStartPoint.getZ() + t * dz)
        );
    }

    private double getOffTrackDistance(BlockPos expectedPos) {
        return distanceXZ(expectedPos.getX(), expectedPos.getZ(), this.mc.player.getX(), this.mc.player.getZ());
    }

    private int blockGap() {
        return 16 * (Integer)this.searchArea.rowGap.get();
    }

    private static double radiusPerRadian(int blockGap) {
        return blockGap / (Math.PI * 2);
    }

    private static double arcLengthAt(double theta, double b) {
        double s = Math.sqrt(1.0 + theta * theta);
        return 0.5 * b * (theta * s + Math.log(theta + s));
    }

    private static double thetaAfterArc(double theta, double arc, double b) {
        if (!(arc <= 0.0) && !(b <= 0.0)) {
            double target = arcLengthAt(theta, b) + arc;
            double t = theta + arc / (b * Math.sqrt(1.0 + theta * theta));

            for (int i = 0; i < 40; i++) {
                double slope = b * Math.sqrt(1.0 + t * t);
                if (slope < 1.0E-9) {
                    break;
                }

                double step = (arcLengthAt(t, b) - target) / slope;
                t -= step;
                if (Math.abs(step) < 1.0E-9) {
                    break;
                }
            }

            return Math.max(theta, t);
        } else {
            return theta;
        }
    }

    private double nextTheta(double theta, int blockGap, double arcStep) {
        double b = radiusPerRadian(blockGap);
        double byArc = thetaAfterArc(theta, arcStep, b) - theta;
        double byTurn = Math.toRadians(((Integer)this.searchArea.circleTurnStep.get()).intValue()) / (1.0 + 1.0 / (1.0 + theta * theta));
        return theta + Math.max(1.0E-4, Math.min(byArc, byTurn));
    }

    private BlockPos pointAt(double theta, int blockGap) {
        return spiralPoint(
            this.pd.spiralOrigin.getX(),
            this.pd.spiralOrigin.getZ(),
            theta,
            blockGap,
            this.mc.player != null ? this.mc.player.getBlockY() : 64
        );
    }

    private static BlockPos spiralPoint(int originX, int originZ, double theta, int blockGap, int y) {
        double r = radiusPerRadian(blockGap) * theta;
        return new BlockPos((int)Math.round(originX + r * Math.cos(theta)), y, (int)Math.round(originZ + r * Math.sin(theta)));
    }

    private static double thetaForPosition(int originX, int originZ, int x, int z, int blockGap) {
        double b = radiusPerRadian(blockGap);
        double dx = x - originX;
        double dz = z - originZ;
        double r = Math.sqrt(dx * dx + dz * dz);
        if (!(r < 1.0E-6) && !(b <= 0.0)) {
            double raw = Math.atan2(dz, dx);
            double theta = raw + Math.round((r / b - raw) / (Math.PI * 2)) * (Math.PI * 2);

            while (theta < 0.0) {
                theta += Math.PI * 2;
            }

            return theta;
        } else {
            return 0.0;
        }
    }

    private static double distanceFromPath(int originX, int originZ, int x, int z, int blockGap, double theta) {
        double dx = x - originX;
        double dz = z - originZ;
        double r = Math.sqrt(dx * dx + dz * dz);
        return Math.abs(r - radiusPerRadian(blockGap) * theta);
    }

    private String getDirectionName(double theta) {
        double tangent = theta + Math.atan(theta);
        float yaw = normalizeYaw((float)Math.toDegrees(Math.atan2(-Math.cos(tangent), Math.sin(tangent))));
        if (yaw >= 315.0F || yaw < 45.0F) {
            return "South (+Z)";
        } else if (yaw < 135.0F) {
            return "West (-X)";
        } else {
            return yaw < 225.0F ? "North (-Z)" : "East (+X)";
        }
    }

    public boolean validateManualCoordinates(int originX, int originZ, int targetX, int targetZ, int blockGap, boolean apply) {
        if (blockGap <= 0) {
            ChatUtils.error("Path gap must be greater than zero.", new Object[0]);
            return false;
        } else {
            double theta = thetaForPosition(originX, originZ, targetX, targetZ, blockGap);
            double offPath = distanceFromPath(originX, originZ, targetX, targetZ, blockGap, theta);
            BlockPos projected = spiralPoint(originX, originZ, theta, blockGap, 64);
            this.debugInfo("Circle spiral position:");
            this.debugInfo("  Origin: (%d, %d)", new Object[]{originX, originZ});
            this.debugInfo(
                "  Loop %.2f (theta=%.3f rad), expected radius %.0f blocks", new Object[]{theta / (Math.PI * 2), theta, radiusPerRadian(blockGap) * theta}
            );
            this.debugInfo("  Heading there: %s", new Object[]{this.getDirectionName(theta)});
            this.debugInfo("  Distance from path: %.0f blocks", new Object[]{offPath});
            if (offPath > blockGap / 2.0) {
                this.debugInfo("  Projected position onto path: (%d, %d)", new Object[]{projected.getX(), projected.getZ()});
            }

            if (apply) {
                if (offPath > blockGap * 2.0) {
                    ChatUtils.error(
                        "Position is too far from the circle spiral path (%.0f blocks). Max tolerance: %d blocks.", new Object[]{offPath, blockGap * 2}
                    );
                    ChatUtils.error("Make sure you entered the correct origin coordinates where the spiral started.", new Object[0]);
                    return false;
                } else {
                    int resumeX = offPath < 50.0 ? targetX : projected.getX();
                    int resumeZ = offPath < 50.0 ? targetZ : projected.getZ();
                    SpiralCircle.PathingDataSpiralCircle newPd = new SpiralCircle.PathingDataSpiralCircle(
                        new BlockPos(originX, 64, originZ), new BlockPos(resumeX, 64, resumeZ), theta, theta
                    );
                    if (!this.writeState(newPd)) {
                        return false;
                    } else {
                        this.debugInfo("SAVED circle spiral recovery state:");
                        this.debugInfo("  Origin: (%d, %d)", new Object[]{originX, originZ});
                        this.debugInfo("  Resume from: (%d, %d)", new Object[]{resumeX, resumeZ});
                        this.debugInfo("  Resuming at loop %.2f heading %s", new Object[]{theta / (Math.PI * 2), this.getDirectionName(theta)});
                        this.debugInfo("Enable the module to resume the circle spiral.");
                        return true;
                    }
                }
            } else {
                return offPath < blockGap / 2.0;
            }
        }
    }

    public int[] snapToNearestCorner(int originX, int originZ, int targetX, int targetZ, int blockGap) {
        if (blockGap <= 0) {
            ChatUtils.error("Path gap must be greater than zero.", new Object[0]);
            return null;
        } else {
            double theta = thetaForPosition(originX, originZ, targetX, targetZ, blockGap);
            BlockPos projected = spiralPoint(originX, originZ, theta, blockGap, 64);
            double offPath = distanceFromPath(originX, originZ, targetX, targetZ, blockGap, theta);
            this.debugInfo("Snapped to loop %.2f at position (%d, %d)", new Object[]{theta / (Math.PI * 2), projected.getX(), projected.getZ()});
            this.debugInfo("  Was %.0f blocks off the circle spiral path", new Object[]{offPath});
            this.debugInfo("  Heading there: %s", new Object[]{this.getDirectionName(theta)});
            return new int[]{projected.getX(), projected.getZ()};
        }
    }

    public int[] snapToNextCorner(int originX, int originZ, int targetX, int targetZ, int blockGap) {
        if (blockGap <= 0) {
            ChatUtils.error("Path gap must be greater than zero.", new Object[0]);
            return null;
        } else {
            double theta = nextQuarterTurn(thetaForPosition(originX, originZ, targetX, targetZ, blockGap));
            BlockPos corner = spiralPoint(originX, originZ, theta, blockGap, 64);
            this.debugInfo("=== SNAP TO NEXT QUARTER TURN ===");
            this.debugInfo(
                "Next quarter turn at loop %.2f: (%d, %d), heading %s",
                new Object[]{theta / (Math.PI * 2), corner.getX(), corner.getZ(), this.getDirectionName(theta)}
            );
            return new int[]{corner.getX(), corner.getZ()};
        }
    }

    public boolean applyFromNextCorner(int originX, int originZ, int targetX, int targetZ, int blockGap) {
        if (blockGap <= 0) {
            ChatUtils.error("Path gap must be greater than zero.", new Object[0]);
            return false;
        } else {
            double theta = nextQuarterTurn(thetaForPosition(originX, originZ, targetX, targetZ, blockGap));
            BlockPos corner = spiralPoint(originX, originZ, theta, blockGap, 64);
            SpiralCircle.PathingDataSpiralCircle newPd = new SpiralCircle.PathingDataSpiralCircle(new BlockPos(originX, 64, originZ), corner, theta, theta);
            if (!this.writeState(newPd)) {
                return false;
            } else {
                this.debugInfo("=== SAVED ===");
                this.debugInfo("Go to (%d, %d) and enable the module.", new Object[]{corner.getX(), corner.getZ()});
                this.debugInfo("It will resume at loop %.2f heading %s", new Object[]{theta / (Math.PI * 2), this.getDirectionName(theta)});
                return true;
            }
        }
    }

    private static double nextQuarterTurn(double theta) {
        return Math.floor(theta / (Math.PI / 2) + 1.0E-9) * (Math.PI / 2) + (Math.PI / 2);
    }

    public static class PathingDataSpiralCircle extends AreaLoaderMode.PathingData {
        public BlockPos spiralOrigin;
        public double theta = 0.0;
        public double legStartTheta = 0.0;

        public PathingDataSpiralCircle(BlockPos spiralOrigin, BlockPos currPos, double legStartTheta, double theta) {
            this.spiralOrigin = spiralOrigin;
            this.initialPos = spiralOrigin;
            this.currPos = currPos;
            this.yawDirection = 0.0F;
            this.mainPath = true;
            this.legStartTheta = legStartTheta;
            this.theta = theta;
        }
    }
}
