package bep.hax.modules.arealoader.modes;

import bep.hax.Bep;
import bep.hax.modules.arealoader.AreaLoader;
import bep.hax.modules.arealoader.AreaLoaderMode;
import bep.hax.modules.arealoader.AreaLoaderModes;
import bep.hax.util.Utils;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

public class Spiral extends AreaLoaderMode {
    private Spiral.PathingDataSpiral pd;
    private BlockPos nextCornerTarget = null;

    public Spiral() {
        super(AreaLoaderModes.Spiral);
    }

    @Override
    protected AreaLoaderMode.PathingData pathingData() {
        return this.pd;
    }

    @Override
    protected void clearLegTargets() {
        this.nextCornerTarget = null;
    }

    @Override
    public void onActivate() {
        super.onActivate();
        this.nextCornerTarget = null;
        File file = this.getJsonFile(this.saveFileName());
        if (file == null) {
            this.debugInfo("Error: Cannot create save file path. Check save-name setting.");
            this.pd = new Spiral.PathingDataSpiral(this.mc.player.getBlockPos(), this.mc.player.getBlockPos(), -90.0F, true, 0, 0);
            this.goingToStart = false;
        } else if (!file.exists()) {
            this.pd = new Spiral.PathingDataSpiral(this.mc.player.getBlockPos(), this.mc.player.getBlockPos(), -90.0F, true, 0, 0);
            this.goingToStart = false;
            this.debugInfo("Spiral started from origin: " + this.pd.spiralOrigin.toShortString() + " (no save file found at: " + file.getAbsolutePath() + ")");
        } else {
            try {
                this.debugInfo("Loading save file: " + file.getAbsolutePath() + " (" + file.length() + " bytes)");
                FileReader reader = new FileReader(file);

                try {
                    this.pd = (Spiral.PathingDataSpiral)GSON.fromJson(reader, Spiral.PathingDataSpiral.class);
                } catch (Throwable var9) {
                    try {
                        reader.close();
                    } catch (Throwable var8) {
                        var9.addSuppressed(var8);
                    }

                    throw var9;
                }

                reader.close();
                boolean var11 = false;
                String corruptionReason = "";
                if (this.pd == null) {
                    var11 = true;
                    corruptionReason = "pd is null";
                } else if (this.pd.spiralOrigin == null && this.pd.initialPos == null) {
                    var11 = true;
                    corruptionReason = "both spiralOrigin and initialPos are null";
                } else if (this.pd.currPos == null) {
                    var11 = true;
                    corruptionReason = "currPos is null";
                } else if (this.pd.spiralOrigin != null && this.pd.spiralWidth == 0 && this.pd.spiralHeight == 0) {
                    BlockPos origin = this.pd.spiralOrigin;
                    BlockPos curr = this.pd.currPos;
                    double distFromOrigin = Math.sqrt(curr.getSquaredDistance(origin));
                    if (distFromOrigin > 1000.0) {
                        var11 = true;
                        corruptionReason = String.format(
                            "spiralWidth/Height are 0 but currPos is %.0f blocks from origin - save may have been reset", distFromOrigin
                        );
                    }
                }

                if (var11) {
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

                this.debugInfo(
                    "Loaded saved path successfully. Origin: " + this.pd.spiralOrigin.toShortString() + ", Current: " + this.pd.currPos.toShortString()
                );
                this.debugInfo(
                    "Spiral state: width=%d, height=%d, yaw=%.1f, mainPath=%b",
                    new Object[]{this.pd.spiralWidth, this.pd.spiralHeight, this.pd.yawDirection, this.pd.mainPath}
                );
            } catch (Exception var10) {
                ChatUtils.error("Failed to load saved path: %s", new Object[]{var10.getMessage()});
                ChatUtils.error("NOT starting fresh to protect your progress. Please check the save file.", new Object[0]);
                ChatUtils.error("Save file location: %s", new Object[]{file.getAbsolutePath()});
                Bep.LOG.error("Unexpected failure", var10);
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
        super.resetState();
    }

    @Override
    protected void onTickOverworld() {
        if (!this.tickOverworldGoToStart()) {
            if (!this.tickOverworldRecovery()) {
                int blockGap = 16 * (Integer)this.searchArea.rowGap.get();
                if (this.nextCornerTarget == null) {
                    this.nextCornerTarget = this.calculateExactCornerTarget(blockGap);
                }

                this.updateGoalWaypoint(this.nextCornerTarget);
                BlockPos expectedPos = this.calculateExpectedPosition(blockGap);
                double offTrackDistance = this.getOffTrackDistance(expectedPos);
                if (offTrackDistance > ((Integer)this.searchArea.spiralMaxOffTrackDistance.get()).intValue()) {
                    this.debugInfo(
                        "Off-track by %.0f blocks! Expected near X=%d Z=%d. Saving state and initiating recovery...",
                        new Object[]{offTrackDistance, expectedPos.getX(), expectedPos.getZ()}
                    );
                    this.startRecovery(expectedPos);
                } else {
                    if (this.hasReachedCorner(this.nextCornerTarget)) {
                        BlockPos snappedCorner = this.nextCornerTarget;
                        this.pd.turn(snappedCorner, blockGap);
                        this.mc
                            .player
                            .setYaw(this.mc.player.getYaw() + MathHelper.wrapDegrees(this.pd.yawDirection - this.mc.player.getYaw()));
                        this.resetDriftDetectors();
                        this.supposedYaw = this.pd.yawDirection;
                        this.nextCornerTarget = null;
                        super.saveToJsonExact(this.pd);
                        this.debugInfo(
                            "Spiral: Turned corner at X=%d Z=%d (yaw=%.1f, mainPath=%b, width=%d, height=%d)",
                            new Object[]{
                                snappedCorner.getX(),
                                snappedCorner.getZ(),
                                this.pd.yawDirection,
                                this.pd.mainPath,
                                this.pd.spiralWidth,
                                this.pd.spiralHeight
                            }
                        );
                    } else {
                        Utils.setPressed(this.mc.options.forwardKey, true);
                        float yawToTarget = (float)Rotations.getYaw(this.nextCornerTarget.toCenterPos());
                        this.mc.player.setYaw(yawToTarget);
                        this.supposedYaw = normalizeYaw(yawToTarget);
                        this.checkTurnDrift(offTrackDistance, expectedPos);
                    }
                }
            }
        }
    }

    private BlockPos calculateExactCornerTarget(int blockGap) {
        int[] end = this.pd.legEnd(blockGap);
        return new BlockPos(end[0], this.mc.player.getBlockY(), end[1]);
    }

    private boolean hasReachedCorner(BlockPos corner) {
        return this.horizontalDistanceTo(corner) < ((Integer)this.searchArea.spiralCornerReachDistance.get()).intValue() ? true : this.hasPassedCorner(corner);
    }

    private boolean hasPassedCorner(BlockPos corner) {
        if (this.pd.mainPath) {
            boolean goingPositive = corner.getX() >= this.pd.initialPos.getX();
            return goingPositive ? this.mc.player.getX() >= corner.getX() : this.mc.player.getX() <= corner.getX();
        } else {
            boolean goingPositive = corner.getZ() >= this.pd.initialPos.getZ();
            return goingPositive ? this.mc.player.getZ() >= corner.getZ() : this.mc.player.getZ() <= corner.getZ();
        }
    }

    private BlockPos calculateExpectedPosition(int blockGap) {
        int[] end = this.pd.legEnd(blockGap);
        if (this.pd.mainPath) {
            int expectedX = this.clamp(
                this.mc.player.getBlockX(), Math.min(this.pd.initialPos.getX(), end[0]), Math.max(this.pd.initialPos.getX(), end[0])
            );
            return new BlockPos(expectedX, this.mc.player.getBlockY(), this.pd.initialPos.getZ());
        } else {
            int expectedZ = this.clamp(
                this.mc.player.getBlockZ(), Math.min(this.pd.initialPos.getZ(), end[1]), Math.max(this.pd.initialPos.getZ(), end[1])
            );
            return new BlockPos(this.pd.initialPos.getX(), this.mc.player.getBlockY(), expectedZ);
        }
    }

    private double getOffTrackDistance(BlockPos expectedPos) {
        return this.pd.mainPath
            ? Math.abs(this.mc.player.getZ() - expectedPos.getZ())
            : Math.abs(this.mc.player.getX() - expectedPos.getX());
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override
    protected void onTickNether() {
        if (this.searchArea.netherPathMode.get() == AreaLoader.NetherPathMode.BARITONE_ELYTRA) {
            int blockGap = 16 * (Integer)this.searchArea.rowGap.get();
            int reachDist = (Integer)this.searchArea.netherWaypointReachDistance.get();
            if (!this.tickNetherGoToStart(reachDist)) {
                if (this.nextCornerTarget == null) {
                    this.nextCornerTarget = this.calculateExactCornerTarget(blockGap);
                    this.updateGoalWaypoint(this.nextCornerTarget);
                    this.debugInfo(
                        "Spiral: Next corner target at X=%d, Z=%d (yaw=%.1f, mainPath=%b)",
                        new Object[]{
                            this.nextCornerTarget.getX(), this.nextCornerTarget.getZ(), normalizeYaw(this.pd.yawDirection), this.pd.mainPath
                        }
                    );
                    this.setBaritoneGoal(this.nextCornerTarget);
                } else {
                    double distToCorner = this.horizontalDistanceTo(this.nextCornerTarget);
                    if (distToCorner < reachDist || this.hasPassedCorner(this.nextCornerTarget)) {
                        BlockPos snappedCorner = this.nextCornerTarget;
                        this.debugInfo(
                            "Spiral: Reached corner at X=%d Z=%d, yaw was %.1f",
                            new Object[]{snappedCorner.getX(), snappedCorner.getZ(), this.pd.yawDirection}
                        );
                        this.pd.turn(snappedCorner, blockGap);
                        this.nextCornerTarget = null;
                        super.saveToJsonExact(this.pd);
                        this.debugInfo(
                            "Spiral: Turned to yaw=%.1f, mainPath=%b, width=%d, height=%d (saved)",
                            new Object[]{this.pd.yawDirection, this.pd.mainPath, this.pd.spiralWidth, this.pd.spiralHeight}
                        );
                    } else if (this.needsNewGoal()) {
                        this.debugInfo("Spiral: Baritone needs new goal, resetting to corner target");
                        this.setBaritoneGoal(this.nextCornerTarget);
                    }
                }
            }
        }
    }

    private List<Spiral.SpiralLegInfo> generateSpiralLegs(int originX, int originZ, int blockGap, int maxLegs) {
        List<Spiral.SpiralLegInfo> legs = new ArrayList<>();
        BlockPos origin = new BlockPos(originX, 0, originZ);
        Spiral.PathingDataSpiral walk = new Spiral.PathingDataSpiral(origin, origin, 270.0F, true, 0, 0);

        for (int legNum = 0; legNum < maxLegs; legNum++) {
            int[] end = walk.legEnd(blockGap);
            legs.add(
                new Spiral.SpiralLegInfo(
                    walk.initialPos.getX(),
                    walk.initialPos.getZ(),
                    end[0],
                    end[1],
                    walk.spiralWidth,
                    walk.spiralHeight,
                    walk.yawDirection,
                    walk.mainPath,
                    legNum
                )
            );
            walk.turn(new BlockPos(end[0], 0, end[1]), blockGap);
        }

        return legs;
    }

    private Spiral.SpiralLegInfo findClosestLeg(int originX, int originZ, int targetX, int targetZ, int blockGap) {
        int dxFromOrigin = Math.abs(targetX - originX);
        int dzFromOrigin = Math.abs(targetZ - originZ);
        int maxCoordDist = Math.max(dxFromOrigin, dzFromOrigin);
        int estimatedLegs = (maxCoordDist / blockGap + 1) * 4 + 500;
        estimatedLegs = Math.max(500, Math.min(estimatedLegs, 500000));
        this.debugInfo("Search params: origin=(%d,%d) target=(%d,%d) gap=%d", new Object[]{originX, originZ, targetX, targetZ, blockGap});
        this.debugInfo("Generating %d spiral legs (max coord dist = %d)", new Object[]{estimatedLegs, maxCoordDist});
        List<Spiral.SpiralLegInfo> legs = this.generateSpiralLegs(originX, originZ, blockGap, estimatedLegs);
        this.debugInfo("First 4 legs of generated spiral:");

        for (int i = 0; i < Math.min(4, legs.size()); i++) {
            Spiral.SpiralLegInfo l = legs.get(i);
            this.debugInfo(
                "  Leg %d: (%d,%d)->(%d,%d) yaw=%.0f mp=%b w=%d h=%d",
                new Object[]{i, l.startX, l.startZ, l.endX, l.endZ, l.yaw, l.mainPath, l.spiralWidth, l.spiralHeight}
            );
        }

        List<Spiral.SpiralLegInfo> nearbyLegs = new ArrayList<>();

        for (Spiral.SpiralLegInfo leg : legs) {
            if (leg.distanceToLeg(targetX, targetZ) < blockGap * 3) {
                nearbyLegs.add(leg);
            }
        }

        if (!nearbyLegs.isEmpty()) {
            this.debugInfo("Legs near target position (%d found):", new Object[]{nearbyLegs.size()});

            for (int i = 0; i < Math.min(5, nearbyLegs.size()); i++) {
                Spiral.SpiralLegInfo l = nearbyLegs.get(i);
                this.debugInfo(
                    "  Leg %d: (%d,%d)->(%d,%d) dist=%.0f yaw=%.0f mp=%b",
                    new Object[]{l.legNumber, l.startX, l.startZ, l.endX, l.endZ, l.distanceToLeg(targetX, targetZ), l.yaw, l.mainPath}
                );
            }
        }

        double tolerance = blockGap * 1.5;
        List<Spiral.SpiralLegInfo> candidates = new ArrayList<>();

        for (Spiral.SpiralLegInfo legx : legs) {
            double dist = legx.distanceToLeg(targetX, targetZ);
            if (dist <= tolerance) {
                candidates.add(legx);
            }
        }

        this.debugInfo("Found %d candidate legs within tolerance %.0f blocks", new Object[]{candidates.size(), tolerance});
        if (candidates.isEmpty()) {
            Spiral.SpiralLegInfo closest = null;
            double closestDist = Double.MAX_VALUE;

            for (Spiral.SpiralLegInfo legxx : legs) {
                double dist = legxx.distanceToLeg(targetX, targetZ);
                if (dist < closestDist) {
                    closestDist = dist;
                    closest = legxx;
                }
            }

            this.debugInfo(
                "No candidates within tolerance, using closest leg #%d at distance %.0f", new Object[]{closest != null ? closest.legNumber : -1, closestDist}
            );
            return closest;
        } else {
            List<Spiral.SpiralLegInfo> notPastEnd = new ArrayList<>();

            for (Spiral.SpiralLegInfo legxxx : candidates) {
                int[] proj = legxxx.projectOntoLeg(targetX, targetZ);
                double legLength = distanceXZ(legxxx.startX, legxxx.startZ, legxxx.endX, legxxx.endZ);
                double projDist = distanceXZ(legxxx.startX, legxxx.startZ, proj[0], proj[1]);
                if (projDist < legLength * 0.95) {
                    notPastEnd.add(legxxx);
                }
            }

            List<Spiral.SpiralLegInfo> pool = notPastEnd.isEmpty() ? candidates : notPastEnd;
            Spiral.SpiralLegInfo best = null;

            for (Spiral.SpiralLegInfo legxxxx : pool) {
                if (best == null || legxxxx.legNumber > best.legNumber) {
                    best = legxxxx;
                }
            }

            if (best != null) {
                double distToBest = best.distanceToLeg(targetX, targetZ);
                double closestPossible = Double.MAX_VALUE;

                for (Spiral.SpiralLegInfo legxxxxx : legs) {
                    double dist = legxxxxx.distanceToLeg(targetX, targetZ);
                    if (dist < closestPossible) {
                        closestPossible = dist;
                    }
                }

                if (distToBest > closestPossible * 2.0 + 50.0) {
                    for (Spiral.SpiralLegInfo legxxxxxx : legs) {
                        if (legxxxxxx.distanceToLeg(targetX, targetZ) <= closestPossible + 10.0) {
                            this.debugInfo(
                                "Selected Leg #%d (closest): (%d,%d)->(%d,%d) dist=%.0f",
                                new Object[]{
                                    legxxxxxx.legNumber,
                                    legxxxxxx.startX,
                                    legxxxxxx.startZ,
                                    legxxxxxx.endX,
                                    legxxxxxx.endZ,
                                    legxxxxxx.distanceToLeg(targetX, targetZ)
                                }
                            );
                            return legxxxxxx;
                        }
                    }
                }
            }

            if (best != null) {
                this.debugInfo(
                    "Selected Leg #%d (best candidate): (%d,%d)->(%d,%d) dist=%.0f",
                    new Object[]{best.legNumber, best.startX, best.startZ, best.endX, best.endZ, best.distanceToLeg(targetX, targetZ)}
                );
            }

            return best;
        }
    }

    public boolean validateManualCoordinates(int originX, int originZ, int targetX, int targetZ, int blockGap, boolean apply) {
        this.debugInfo(
            "Finding spiral leg for position (%d, %d) with origin (%d, %d), gap=%d blocks", new Object[]{targetX, targetZ, originX, originZ, blockGap}
        );
        Spiral.SpiralLegInfo closestLeg = this.findClosestLeg(originX, originZ, targetX, targetZ, blockGap);
        if (closestLeg == null) {
            ChatUtils.error("Could not calculate spiral path. Check your settings.", new Object[0]);
            return false;
        } else {
            double distanceToLeg = closestLeg.distanceToLeg(targetX, targetZ);
            int[] projected = closestLeg.projectOntoLeg(targetX, targetZ);
            this.debugInfo("Found Leg #%d:", new Object[]{closestLeg.legNumber});
            this.debugInfo("  Start: (%d, %d)", new Object[]{closestLeg.startX, closestLeg.startZ});
            this.debugInfo("  End:   (%d, %d)", new Object[]{closestLeg.endX, closestLeg.endZ});
            this.debugInfo("  Direction: yaw=%.0f (%s), mainPath=%b", new Object[]{closestLeg.yaw, this.getDirectionName(closestLeg.yaw), closestLeg.mainPath});
            this.debugInfo("  Spiral state: width=%d, height=%d", new Object[]{closestLeg.spiralWidth, closestLeg.spiralHeight});
            this.debugInfo("  Distance from path: %.0f blocks", new Object[]{distanceToLeg});
            if (distanceToLeg > blockGap / 2) {
                this.debugInfo("  Projected position onto leg: (%d, %d)", new Object[]{projected[0], projected[1]});
            }

            if (apply) {
                if (distanceToLeg > blockGap * 2) {
                    ChatUtils.error("Position is too far from spiral path (%.0f blocks). Max tolerance: %d blocks.", new Object[]{distanceToLeg, blockGap * 2});
                    ChatUtils.error("Make sure you entered the correct origin coordinates where the spiral started.", new Object[0]);
                    return false;
                } else {
                    int resumeX = distanceToLeg < 50.0 ? targetX : projected[0];
                    int resumeZ = distanceToLeg < 50.0 ? targetZ : projected[1];
                    Spiral.PathingDataSpiral newPd = new Spiral.PathingDataSpiral(
                        new BlockPos(closestLeg.startX, 64, closestLeg.startZ),
                        new BlockPos(resumeX, 64, resumeZ),
                        closestLeg.yaw,
                        closestLeg.mainPath,
                        closestLeg.spiralWidth,
                        closestLeg.spiralHeight
                    );
                    newPd.spiralOrigin = new BlockPos(originX, 64, originZ);
                    if (!this.writeState(newPd)) {
                        return false;
                    } else {
                        this.debugInfo("SAVED spiral recovery state:");
                        this.debugInfo("  Origin: (%d, %d)", new Object[]{originX, originZ});
                        this.debugInfo("  Resume from: (%d, %d)", new Object[]{resumeX, resumeZ});
                        this.debugInfo("  Initial pos (leg start): (%d, %d)", new Object[]{closestLeg.startX, closestLeg.startZ});
                        this.debugInfo(
                            "  Next target: (%d, %d) going %s", new Object[]{closestLeg.endX, closestLeg.endZ, this.getDirectionName(closestLeg.yaw)}
                        );
                        this.debugInfo("Enable the module to resume the spiral.");
                        return true;
                    }
                }
            } else {
                return distanceToLeg < blockGap / 2;
            }
        }
    }

    private String getDirectionName(float yaw) {
        float norm = normalizeYaw(yaw);
        if (norm >= 315.0F || norm < 45.0F) {
            return "South (+Z)";
        } else if (norm >= 45.0F && norm < 135.0F) {
            return "West (-X)";
        } else {
            return norm >= 135.0F && norm < 225.0F ? "North (-Z)" : "East (+X)";
        }
    }

    public int[] snapToNearestCorner(int originX, int originZ, int targetX, int targetZ, int blockGap) {
        this.debugInfo("Snapping position (%d, %d) to spiral path...", new Object[]{targetX, targetZ});
        Spiral.SpiralLegInfo closestLeg = this.findClosestLeg(originX, originZ, targetX, targetZ, blockGap);
        if (closestLeg == null) {
            ChatUtils.error("Could not calculate spiral path.", new Object[0]);
            return null;
        } else {
            int[] projected = closestLeg.projectOntoLeg(targetX, targetZ);
            double distance = closestLeg.distanceToLeg(targetX, targetZ);
            this.debugInfo("Snapped to Leg #%d at position (%d, %d)", new Object[]{closestLeg.legNumber, projected[0], projected[1]});
            this.debugInfo("  Was %.0f blocks off the spiral path", new Object[]{distance});
            this.debugInfo(
                "  This leg goes from (%d, %d) to (%d, %d) heading %s",
                new Object[]{closestLeg.startX, closestLeg.startZ, closestLeg.endX, closestLeg.endZ, this.getDirectionName(closestLeg.yaw)}
            );
            return projected;
        }
    }

    public int[] snapToNextCorner(int originX, int originZ, int targetX, int targetZ, int blockGap) {
        this.debugInfo("=== SNAP TO NEXT CORNER ===");
        this.debugInfo("Input: origin=(%d, %d), target=(%d, %d), blockGap=%d", new Object[]{originX, originZ, targetX, targetZ, blockGap});
        Spiral.SpiralLegInfo closestLeg = this.findClosestLeg(originX, originZ, targetX, targetZ, blockGap);
        if (closestLeg == null) {
            ChatUtils.error("Could not calculate spiral path.", new Object[0]);
            return null;
        } else {
            int nextCornerX = closestLeg.endX;
            int nextCornerZ = closestLeg.endZ;
            this.debugInfo(
                "Found Leg #%d: (%d, %d) -> (%d, %d)",
                new Object[]{closestLeg.legNumber, closestLeg.startX, closestLeg.startZ, closestLeg.endX, closestLeg.endZ}
            );
            this.debugInfo("Next corner: (%d, %d) going %s", new Object[]{nextCornerX, nextCornerZ, this.getDirectionName(closestLeg.yaw)});
            return new int[]{nextCornerX, nextCornerZ};
        }
    }

    public boolean applyFromNextCorner(int originX, int originZ, int targetX, int targetZ, int blockGap) {
        this.debugInfo("=== APPLY FROM NEXT CORNER ===");
        this.debugInfo("Input: origin=(%d, %d), target=(%d, %d), blockGap=%d", new Object[]{originX, originZ, targetX, targetZ, blockGap});
        Spiral.SpiralLegInfo closestLeg = this.findClosestLeg(originX, originZ, targetX, targetZ, blockGap);
        if (closestLeg == null) {
            ChatUtils.error("Could not find your position on the spiral.", new Object[0]);
            return false;
        } else {
            int cornerX = closestLeg.endX;
            int cornerZ = closestLeg.endZ;
            BlockPos legStart = new BlockPos(closestLeg.startX, 64, closestLeg.startZ);
            Spiral.PathingDataSpiral newPd = new Spiral.PathingDataSpiral(
                legStart, legStart, closestLeg.yaw, closestLeg.mainPath, closestLeg.spiralWidth, closestLeg.spiralHeight
            );
            newPd.turn(new BlockPos(cornerX, 64, cornerZ), blockGap);
            newPd.spiralOrigin = new BlockPos(originX, 64, originZ);
            int[] nextTarget = newPd.legEnd(blockGap);
            this.debugInfo("Current position near leg #%d", new Object[]{closestLeg.legNumber});
            this.debugInfo("Will snap to corner: (%d, %d)", new Object[]{cornerX, cornerZ});
            this.debugInfo("After turn, next target: (%d, %d) going %s", new Object[]{nextTarget[0], nextTarget[1], this.getDirectionName(newPd.yawDirection)});
            this.debugInfo(
                "New state: yaw=%.0f, mainPath=%b, width=%d, height=%d",
                new Object[]{newPd.yawDirection, newPd.mainPath, newPd.spiralWidth, newPd.spiralHeight}
            );
            if (!this.writeState(newPd)) {
                return false;
            } else {
                this.debugInfo("=== SAVED ===");
                this.debugInfo("Go to (%d, %d) and enable the module.", new Object[]{cornerX, cornerZ});
                this.debugInfo("It will head toward (%d, %d)", new Object[]{nextTarget[0], nextTarget[1]});
                return true;
            }
        }
    }

    public static class PathingDataSpiral extends AreaLoaderMode.PathingData {
        public BlockPos spiralOrigin;
        public int spiralWidth = 0;
        public int spiralHeight = 0;

        public PathingDataSpiral(BlockPos initialPos, BlockPos currPos, float yawDirection, boolean mainPath, int spiralWidth, int spiralHeight) {
            this.spiralOrigin = initialPos;
            this.initialPos = initialPos;
            this.currPos = currPos;
            this.yawDirection = yawDirection;
            this.mainPath = mainPath;
            this.spiralWidth = spiralWidth;
            this.spiralHeight = spiralHeight;
        }

        public int[] legEnd(int blockGap) {
            float yaw = normalizeYaw(this.yawDirection);
            if (this.mainPath) {
                int length = blockGap + this.spiralWidth;
                int endX = yaw >= 225.0F && yaw < 315.0F ? this.initialPos.getX() + length : this.initialPos.getX() - length;
                return new int[]{endX, this.initialPos.getZ()};
            } else {
                int length = blockGap + this.spiralHeight;
                int endZ = !(yaw >= 315.0F) && !(yaw < 45.0F) ? this.initialPos.getZ() - length : this.initialPos.getZ() + length;
                return new int[]{this.initialPos.getX(), endZ};
            }
        }

        public void turn(BlockPos corner, int blockGap) {
            this.yawDirection = normalizeYaw(this.yawDirection + 90.0F);
            this.initialPos = new BlockPos(corner.getX(), this.initialPos.getY(), corner.getZ());
            if (this.mainPath) {
                this.spiralWidth += blockGap;
            } else {
                this.spiralHeight += blockGap;
            }

            this.mainPath = !this.mainPath;
            this.currPos = corner;
        }
    }

    public static class SpiralLegInfo {
        public int startX;
        public int startZ;
        public int endX;
        public int endZ;
        public int spiralWidth;
        public int spiralHeight;
        public float yaw;
        public boolean mainPath;
        public int legNumber;

        SpiralLegInfo(int sx, int sz, int ex, int ez, int w, int h, float y, boolean mp, int num) {
            this.startX = sx;
            this.startZ = sz;
            this.endX = ex;
            this.endZ = ez;
            this.spiralWidth = w;
            this.spiralHeight = h;
            this.yaw = y;
            this.mainPath = mp;
            this.legNumber = num;
        }

        double distanceToLeg(int px, int pz) {
            double dx = this.endX - this.startX;
            double dz = this.endZ - this.startZ;
            double legLengthSq = dx * dx + dz * dz;
            if (legLengthSq == 0.0) {
                return Math.sqrt((px - this.startX) * (px - this.startX) + (pz - this.startZ) * (pz - this.startZ));
            } else {
                double t = Math.max(0.0, Math.min(1.0, ((px - this.startX) * dx + (pz - this.startZ) * dz) / legLengthSq));
                double projX = this.startX + t * dx;
                double projZ = this.startZ + t * dz;
                return Math.sqrt((px - projX) * (px - projX) + (pz - projZ) * (pz - projZ));
            }
        }

        int[] projectOntoLeg(int px, int pz) {
            double dx = this.endX - this.startX;
            double dz = this.endZ - this.startZ;
            double legLengthSq = dx * dx + dz * dz;
            if (legLengthSq == 0.0) {
                return new int[]{this.startX, this.startZ};
            } else {
                double t = ((px - this.startX) * dx + (pz - this.startZ) * dz) / legLengthSq;
                t = Math.max(0.0, Math.min(1.0, t));
                int projX = (int)Math.round(this.startX + t * dx);
                int projZ = (int)Math.round(this.startZ + t * dz);
                return new int[]{projX, projZ};
            }
        }
    }
}
