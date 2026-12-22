package bep.hax.modules.arealoader;

import bep.hax.Bep;
import baritone.api.BaritoneAPI;
import baritone.api.pathing.goals.GoalXZ;
import baritone.api.process.IElytraProcess;
import bep.hax.config.BepSettings;
import bep.hax.modules.ElytraRecast;
import bep.hax.modules.Pitch40;
import bep.hax.modules.RocketFly;
import bep.hax.modules.TridentFly;
import bep.hax.util.BaritoneHelper;
import bep.hax.util.MapUtil;
import bep.hax.util.Utils;
import bep.hax.util.XaeroWaypointManager;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import net.minecraft.world.World;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.RegistryKey;

public abstract class AreaLoaderMode {
    protected static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    protected static final String WAYPOINT_CATEGORY = "AreaLoader";
    protected final AreaLoader searchArea;
    protected final MinecraftClient mc;
    private final AreaLoaderModes type;
    protected BlockPos currentGoalWaypoint = null;
    private String currentGoalDimension;
    protected AreaLoaderMode.CurrentDimension currentDimension = AreaLoaderMode.CurrentDimension.UNKNOWN;
    private String lastKnownDimensionSuffix = null;
    private String activeDimension = null;
    private File activeSaveFile = null;
    private boolean dimensionStopped = false;
    protected boolean isInNether = false;
    protected boolean flightModesInitialized = false;
    private boolean oldAutoBoundAdjustValue = false;
    private boolean pitch40BoundAdjustModified = false;
    private boolean pitch40FireworkModified = false;
    private AreaLoader.OverworldFlightMode enabledOverworldMode = null;
    private boolean weEnabledPitch40 = false;
    private boolean weEnabledRocketFly = false;
    private boolean weEnabledTridentFly = false;
    private boolean tridentTravel = false;
    protected BlockPos currentBaritoneGoal = null;
    protected boolean baritoneElytraStarted = false;
    private long lastGoalSetTime = 0L;
    private static final long GOAL_SET_COOLDOWN_MS = 2000L;
    private BlockPos lastPlayerPos = null;
    private long lastMovementCheckTime = 0L;
    private int stuckCounter = 0;
    private static final int STUCK_THRESHOLD = 10;
    protected boolean goingToStart = true;
    private static final double POINT_PASS_RADIUS = 60.0;
    protected boolean recovering = false;
    protected BlockPos recoveryTarget = null;
    private long startTime;
    private static final long PERIODIC_SAVE_NANOS = 600000000000L;
    private long lastSaveLogTime = 0L;
    private static final long SAVE_LOG_INTERVAL_MS = 30000L;
    private BlockPos lastTickPos = null;
    private String lastTickDimension = null;
    private static final int TELEPORT_THRESHOLD = 100;
    private static final int TELEPORT_STABLE_TICKS = 100;
    private static final double TELEPORT_AUTO_RESUME_MAX = 5000.0;
    private boolean teleportPaused = false;
    private int teleportStableTicks = 0;
    private double teleportJumpDistance = 0.0;
    protected float supposedYaw = Float.NaN;
    private double lastOffTrackDistance = 0.0;
    private int overshootGrowTicks = 0;
    private int headingDriftTicks = 0;
    private static final int OVERSHOOT_GROW_TRIP_TICKS = 20;
    private static final int HEADING_DRIFT_TRIP_TICKS = 60;
    private static final float HEADING_DRIFT_DEGREES = 45.0F;
    protected BlockPos lastKnownGoodPosition = null;
    protected int offTrackCounter = 0;
    protected static final int OFF_TRACK_THRESHOLD = 10;
    protected static final int MAX_OFF_TRACK_DISTANCE = 200;
    private ElytraRecast elytraRecast = null;
    private long recoveryCompletedTime = 0L;
    private static final long RECOVERY_COOLDOWN_MS = 5000L;
    private WeakReference<World> lastSeenLevel = new WeakReference<>(null);
    private long baritoneReadyAt = 0L;
    private static final long WORLD_SETTLE_MS = 5000L;
    private static final long CANCEL_SETTLE_MS = 1000L;

    public AreaLoaderMode(AreaLoaderModes type) {
        this.searchArea = (AreaLoader)Modules.get().get(AreaLoader.class);
        this.mc = MinecraftClient.getInstance();
        this.type = type;
    }

    protected abstract AreaLoaderMode.PathingData pathingData();

    protected abstract void clearLegTargets();

    protected abstract void onTickOverworld();

    protected abstract void onTickNether();

    protected String saveFileName() {
        return this.type.fileName();
    }

    protected void debugInfo(String message) {
        if (BepSettings.debug()) {
            ChatUtils.info(message, new Object[0]);
        }
    }

    protected void debugInfo(String format, Object... args) {
        if (BepSettings.debug()) {
            ChatUtils.info(format, args);
        }
    }

    protected void updateGoalWaypoint(BlockPos target) {
        if (!(Boolean)this.searchArea.showGoalWaypoint.get()) {
            this.clearGoalWaypoint();
        } else if (target == null) {
            this.clearGoalWaypoint();
        } else if (this.currentGoalWaypoint == null
            || this.currentGoalWaypoint.getX() != target.getX()
            || this.currentGoalWaypoint.getZ() != target.getZ()) {
            this.clearGoalWaypoint();
            this.currentGoalWaypoint = target;
            this.currentGoalDimension = XaeroWaypointManager.getCurrentDimension();
            XaeroWaypointManager.addWaypoint("AreaLoader", target, "Goal", "\u2192", MapUtil.WpColor.Aqua, true, this.currentGoalDimension);
        }
    }

    protected void clearGoalWaypoint() {
        if (this.currentGoalWaypoint != null) {
            int x = this.currentGoalWaypoint.getX();
            int z = this.currentGoalWaypoint.getZ();
            XaeroWaypointManager.removeWaypointsInArea("AreaLoader", x, z, x, z, this.currentGoalDimension);
            this.currentGoalWaypoint = null;
            this.currentGoalDimension = null;
        }
    }

    protected boolean isNether() {
        return this.mc.world != null && this.mc.world.getRegistryKey().equals(World.NETHER);
    }

    protected boolean isEnd() {
        return this.mc.world != null && this.mc.world.getRegistryKey().equals(World.END);
    }

    protected boolean isSurvival() {
        return this.mc.player != null && this.mc.interactionManager != null ? this.mc.interactionManager.getCurrentGameMode().isSurvivalLike() : false;
    }

    protected AreaLoaderMode.CurrentDimension getDimension() {
        if (this.mc.world == null) {
            return AreaLoaderMode.CurrentDimension.UNKNOWN;
        } else if (this.isNether()) {
            return AreaLoaderMode.CurrentDimension.NETHER;
        } else {
            return this.isEnd() ? AreaLoaderMode.CurrentDimension.END : AreaLoaderMode.CurrentDimension.OVERWORLD;
        }
    }

    protected boolean checkDimensionChange() {
        if (!this.dimensionStopped && this.isWorldReady()) {
            if (this.activeDimension != null && !this.activeDimension.equals(this.mc.world.getRegistryKey().getValue().toString())) {
                this.dimensionStopped = true;
                Utils.setPressed(this.mc.options.forwardKey, false);
                this.cleanupFlightModes();
                this.clearGoalWaypoint();
                this.clearLegTargets();
                this.saveToJson(this.goingToStart, this.pathingData());
                ChatUtils.info(
                    "AreaLoader stopped after a dimension change. Progress stays in the original dimension; enable again to load this dimension's route.",
                    new Object[0]
                );
                this.disable();
                return false;
            } else {
                if (!this.flightModesInitialized) {
                    this.initializeFlightModes();
                }

                return true;
            }
        } else {
            return false;
        }
    }

    private boolean isWorldReady() {
        if (this.mc.world != null && this.mc.player != null) {
            try {
                RegistryKey<World> key = this.mc.world.getRegistryKey();
                return key != null && key.getValue() != null;
            } catch (Exception var2) {
                return false;
            }
        } else {
            return false;
        }
    }

    protected void initializeFlightModes() {
        if (!this.flightModesInitialized) {
            if (!this.isWorldReady()) {
                this.debugInfo("AreaLoader: World not ready, deferring flight mode initialization.");
            } else {
                this.currentDimension = this.getDimension();
                this.isInNether = this.currentDimension == AreaLoaderMode.CurrentDimension.NETHER;
                if (!this.isSurvival()) {
                    this.debugInfo("AreaLoader: Not in survival mode, deferring flight mode initialization.");
                } else {
                    this.flightModesInitialized = true;
                    this.enabledOverworldMode = null;
                    this.debugInfo(
                        "AreaLoader: Initializing flight modes. currentDimension=%s, dimension=%s",
                        this.currentDimension,
                        this.mc.world.getRegistryKey().getValue().toString()
                    );
                    if (this.currentDimension == AreaLoaderMode.CurrentDimension.NETHER) {
                        this.debugInfo("AreaLoader: In Nether, skipping overworld flight modules.");
                        if (this.searchArea.netherPathMode.get() == AreaLoader.NetherPathMode.BARITONE_ELYTRA) {
                            try {
                                Class.forName("baritone.api.BaritoneAPI");
                                this.debugInfo("AreaLoader: Nether detected, using Baritone elytra mode.");
                            } catch (ClassNotFoundException var3) {
                                this.debugInfo("AreaLoader: Baritone is required for Nether pathing. Disabling.");
                                this.disable();
                            }
                        }
                    } else {
                        if (this.currentDimension == AreaLoaderMode.CurrentDimension.END) {
                            this.debugInfo("AreaLoader: In End dimension, using overworld flight mode.");
                        }

                        this.enabledOverworldMode = (AreaLoader.OverworldFlightMode)this.searchArea.overworldFlightMode.get();
                        if (this.enabledOverworldMode == AreaLoader.OverworldFlightMode.PITCH40) {
                            Pitch40 pitch40Module = (Pitch40)Modules.get().get(Pitch40.class);
                            if (pitch40Module != null) {
                                if (!pitch40Module.isActive()) {
                                    pitch40Module.toggle();
                                    this.weEnabledPitch40 = true;
                                    this.debugInfo("AreaLoader: Pitch40 enabled.");
                                }

                                if ((Boolean)this.searchArea.pitch40AutoFirework.get() && pitch40Module.rockets.get() == Pitch40.Rockets.Off) {
                                    pitch40Module.rockets.set(Pitch40.Rockets.Keep);
                                    this.pitch40FireworkModified = true;
                                }

                                Setting<Boolean> autoBoundAdjustSetting = (Setting<Boolean>)pitch40Module.settings.get("auto-bound-adjust");
                                if (autoBoundAdjustSetting != null) {
                                    this.oldAutoBoundAdjustValue = (Boolean)autoBoundAdjustSetting.get();
                                    autoBoundAdjustSetting.set(false);
                                    this.pitch40BoundAdjustModified = true;
                                }
                            }
                        } else if (this.enabledOverworldMode == AreaLoader.OverworldFlightMode.ROCKETS) {
                            RocketFly rocketFly = (RocketFly)Modules.get().get(RocketFly.class);
                            if (rocketFly != null && !rocketFly.isActive()) {
                                rocketFly.toggle();
                                this.weEnabledRocketFly = true;
                                this.debugInfo("AreaLoader: RocketFly enabled.");
                            }
                        } else if (this.enabledOverworldMode == AreaLoader.OverworldFlightMode.TRIDENT) {
                            TridentFly tridentFly = (TridentFly)Modules.get().get(TridentFly.class);
                            if (tridentFly != null) {
                                if (!tridentFly.isActive()) {
                                    tridentFly.toggle();
                                    this.weEnabledTridentFly = true;
                                    this.debugInfo("AreaLoader: TridentFly enabled.");
                                }

                                tridentFly.startTravel();
                                this.tridentTravel = true;
                            }
                        }
                    }
                }
            }
        }
    }

    protected void cleanupFlightModes() {
        if (this.baritoneElytraStarted) {
            try {
                BaritoneAPI.getProvider().getPrimaryBaritone().getCommandManager().execute("cancel");
                this.debugInfo("AreaLoader: Baritone cancelled.");
            } catch (Exception var2) {
            }

            this.baritoneReadyAt = Math.max(this.baritoneReadyAt, System.currentTimeMillis() + 1000L);
        }

        this.cleanupOverworldModules();
        this.flightModesInitialized = false;
        this.baritoneElytraStarted = false;
        this.currentBaritoneGoal = null;
        this.lastGoalSetTime = 0L;
        this.lastPlayerPos = null;
        this.lastMovementCheckTime = 0L;
        this.stuckCounter = 0;
        this.enabledOverworldMode = null;
    }

    private void cleanupOverworldModules() {
        Pitch40 pitch40Module = (Pitch40)Modules.get().get(Pitch40.class);
        if (pitch40Module != null) {
            if (this.pitch40FireworkModified) {
                pitch40Module.rockets.set(Pitch40.Rockets.Off);
                this.pitch40FireworkModified = false;
            }

            if (this.pitch40BoundAdjustModified) {
                Setting<Boolean> autoBoundAdjustSetting = (Setting<Boolean>)pitch40Module.settings.get("auto-bound-adjust");
                if (autoBoundAdjustSetting != null) {
                    autoBoundAdjustSetting.set(this.oldAutoBoundAdjustValue);
                }

                this.pitch40BoundAdjustModified = false;
            }

            if (this.weEnabledPitch40 && pitch40Module.isActive()) {
                pitch40Module.toggle();
                this.debugInfo("AreaLoader: Pitch40 disabled.");
            }

            this.weEnabledPitch40 = false;
        }

        RocketFly rocketFly = (RocketFly)Modules.get().get(RocketFly.class);
        if (rocketFly != null) {
            if (this.weEnabledRocketFly && rocketFly.isActive()) {
                rocketFly.resetYLock();
                rocketFly.toggle();
                this.debugInfo("AreaLoader: RocketFly disabled.");
            }

            this.weEnabledRocketFly = false;
        }

        TridentFly tridentFly = (TridentFly)Modules.get().get(TridentFly.class);
        if (tridentFly != null) {
            if (this.tridentTravel) {
                tridentFly.stopTravel();
                this.tridentTravel = false;
            }

            if (this.weEnabledTridentFly && tridentFly.isActive()) {
                tridentFly.toggle();
                this.debugInfo("AreaLoader: TridentFly disabled.");
            }

            this.weEnabledTridentFly = false;
        }
    }

    protected void setBaritoneGoal(BlockPos goal) {
        if (this.searchArea.netherPathMode.get() == AreaLoader.NetherPathMode.BARITONE_ELYTRA) {
            if (goal != null) {
                if (!BaritoneHelper.hasElytraProcess()) {
                    this.debugInfo("Baritone with elytra support required for elytra pathfinding");
                } else {
                    this.trackWorldChange();
                    long settleWait = this.baritoneReadyAt - System.currentTimeMillis();
                    if (settleWait > 0L) {
                        this.debugInfo("Waiting %d ms for the world to settle before elytra pathing", settleWait);
                    } else {
                        long now = System.currentTimeMillis();
                        if (!goal.equals(this.currentBaritoneGoal) || now - this.lastGoalSetTime >= 2000L) {
                            this.currentBaritoneGoal = goal;
                            this.lastGoalSetTime = now;
                            this.stuckCounter = 0;

                            try {
                                BaritoneAPI.getSettings().elytraTermsAccepted.value = true;
                                BaritoneAPI.getProvider().getPrimaryBaritone().getElytraProcess().pathTo(new GoalXZ(goal.getX(), goal.getZ()));
                                this.baritoneElytraStarted = true;
                                this.debugInfo("Baritone goal set to X=%d Z=%d", goal.getX(), goal.getZ());
                            } catch (Exception var7) {
                                this.debugInfo("Failed to set Baritone goal: " + var7.getMessage());
                            }
                        }
                    }
                }
            }
        }
    }

    protected boolean hasReachedBaritoneGoal() {
        return this.currentBaritoneGoal != null && this.mc.player != null
            ? this.horizontalDistanceTo(this.currentBaritoneGoal) < ((Integer)this.searchArea.netherWaypointReachDistance.get()).intValue()
            : false;
    }

    protected boolean isBaritoneIdle() {
        if (!BaritoneHelper.hasElytraProcess()) {
            return true;
        } else {
            try {
                IElytraProcess elytraProcess = BaritoneAPI.getProvider().getPrimaryBaritone().getElytraProcess();
                return elytraProcess.currentDestination() == null;
            } catch (Exception var2) {
                return true;
            }
        }
    }

    protected boolean isStuck() {
        if (this.mc.player != null && this.currentBaritoneGoal != null) {
            long now = System.currentTimeMillis();
            BlockPos currentPos = this.mc.player.getBlockPos();
            if (now - this.lastMovementCheckTime < 1000L) {
                return false;
            } else {
                this.lastMovementCheckTime = now;
                if (this.lastPlayerPos != null) {
                    double movedDistance = Math.sqrt(currentPos.getSquaredDistance(this.lastPlayerPos));
                    if (movedDistance < 5.0) {
                        this.stuckCounter++;
                        if (this.stuckCounter >= 10) {
                            this.debugInfo("Baritone appears stuck (no progress for %d checks)", this.stuckCounter);
                            return true;
                        }
                    } else {
                        this.stuckCounter = 0;
                    }
                }

                this.lastPlayerPos = currentPos;
                return false;
            }
        } else {
            return false;
        }
    }

    protected boolean needsNewGoal() {
        if (this.currentBaritoneGoal == null) {
            return true;
        } else if (this.hasReachedBaritoneGoal()) {
            return true;
        } else {
            long now = System.currentTimeMillis();
            if (now - this.lastGoalSetTime < 2000L) {
                return false;
            } else if (this.isBaritoneIdle()) {
                this.debugInfo("Baritone idle, needs new goal");
                return true;
            } else if (this.isStuck()) {
                this.stuckCounter = 0;
                return true;
            } else {
                return false;
            }
        }
    }

    private void trackWorldChange() {
        World level = this.mc.world;
        if (this.lastSeenLevel.get() != level) {
            this.lastSeenLevel = new WeakReference<>(level);
            if (level != null) {
                this.baritoneReadyAt = System.currentTimeMillis() + 5000L;
            }
        }
    }

    public void onTick() {
        if (this.mc.player != null && this.mc.world != null) {
            this.trackWorldChange();
            if (this.checkDimensionChange()) {
                if (this.isInNether && this.searchArea.netherPathMode.get() != AreaLoader.NetherPathMode.BARITONE_ELYTRA && this.baritoneElytraStarted) {
                    this.cleanupFlightModes();
                    this.clearLegTargets();
                }

                if (this.pathingData() != null) {
                    if (!this.tickTeleportGuard()) {
                        this.tickPeriodicSave();
                        if (this.isInNether) {
                            this.onTickNether();
                        } else {
                            this.onTickOverworld();
                        }
                    }
                }
            }
        }
    }

    public void onActivate() {
        this.resetSharedState();
        this.activeDimension = null;
        this.activeSaveFile = null;
        this.dimensionStopped = false;
        this.elytraRecast = (ElytraRecast)Modules.get().get(ElytraRecast.class);
        if (this.mc.world != null) {
            this.activeDimension = this.mc.world.getRegistryKey().getValue().toString();
            this.activeSaveFile = this.getJsonFileForDimension(this.saveFileName(), this.getDimensionSuffix());
        }
    }

    public void onDeactivate() {
        Utils.setPressed(this.mc.options.forwardKey, false);
        this.cleanupFlightModes();
        this.clearGoalWaypoint();
        this.saveToJson(this.goingToStart, this.pathingData());
        this.activeDimension = null;
        this.activeSaveFile = null;
    }

    public void resetState() {
        this.resetSharedState();
        this.activeDimension = null;
        this.activeSaveFile = null;
        this.dimensionStopped = false;
        this.clearLegTargets();
        this.debugInfo("%s state reset. Next activation will start fresh.", this.type);
    }

    protected void resetSharedState() {
        this.goingToStart = true;
        this.recovering = false;
        this.recoveryTarget = null;
        this.lastTickPos = null;
        this.lastTickDimension = null;
        this.teleportPaused = false;
        this.teleportStableTicks = 0;
        this.teleportJumpDistance = 0.0;
        this.lastKnownGoodPosition = null;
        this.offTrackCounter = 0;
        this.recoveryCompletedTime = 0L;
        this.startTime = System.nanoTime();
        this.resetDriftDetectors();
    }

    public void disable() {
        this.mc.execute(() -> {
            if (this.searchArea.isActive()) {
                this.searchArea.toggle();
            }
        });
    }

    protected double horizontalDistanceTo(BlockPos target) {
        return Math.sqrt(this.mc.player.getBlockPos().getSquaredDistance(target.getX(), this.mc.player.getY(), target.getZ()));
    }

    protected static float normalizeYaw(float yaw) {
        return AreaLoaderMode.PathingData.normalizeYaw(yaw);
    }

    protected static float yawDistance(float a, float b) {
        float d = Math.abs(normalizeYaw(a) - normalizeYaw(b)) % 360.0F;
        return d > 180.0F ? 360.0F - d : d;
    }

    protected static double distanceXZ(double x1, double z1, double x2, double z2) {
        double dx = x2 - x1;
        double dz = z2 - z1;
        return Math.sqrt(dx * dx + dz * dz);
    }

    protected void tickPeriodicSave() {
        if (System.nanoTime() - this.startTime > 600000000000L) {
            this.startTime = System.nanoTime();
            this.saveToJson(this.goingToStart, this.pathingData());
        }
    }

    protected boolean tickTeleportGuard() {
        AreaLoaderMode.PathingData pd = this.pathingData();
        BlockPos currentPos = this.mc.player.getBlockPos();
        String currentTickDim = this.mc.world.getRegistryKey().getValue().toString();
        if (!currentTickDim.equals(this.lastTickDimension)) {
            this.lastTickDimension = currentTickDim;
            this.lastTickPos = null;
        }

        double tickDistance = this.lastTickPos != null ? Math.sqrt(this.lastTickPos.getSquaredDistance(currentPos)) : 0.0;
        if (this.lastTickPos != null && !this.goingToStart && !this.recovering && !this.teleportPaused && tickDistance > 100.0) {
            this.debugInfo("TELEPORT DETECTED! Moved %.0f blocks in one tick. Pausing path to protect state.", tickDistance);
            this.debugInfo(
                "Last safe position: X=%d Z=%d. Current: X=%d Z=%d",
                this.lastTickPos.getX(),
                this.lastTickPos.getZ(),
                currentPos.getX(),
                currentPos.getZ()
            );
            pd.currPos = this.lastTickPos;
            this.saveToJsonExact(pd);
            this.teleportPaused = true;
            this.teleportJumpDistance = tickDistance;
            this.teleportStableTicks = 0;
            Utils.setPressed(this.mc.options.forwardKey, false);
            ChatUtils.info("%s PAUSED due to teleportation. State saved at last safe position.", new Object[]{this.type});
            if (tickDistance < 5000.0) {
                ChatUtils.info("Waiting for the position to stabilize, then auto-resuming from the saved position.", new Object[0]);
            } else {
                ChatUtils.info("Jump too large to auto-resume. Disable and re-enable the module to resume from saved position.", new Object[0]);
            }

            return true;
        } else {
            this.lastTickPos = currentPos;
            if (this.teleportPaused) {
                Utils.setPressed(this.mc.options.forwardKey, false);
                if (tickDistance > 100.0) {
                    this.teleportStableTicks = 0;
                } else {
                    this.teleportStableTicks++;
                }

                if (this.teleportJumpDistance < 5000.0 && this.teleportStableTicks >= 100) {
                    this.teleportPaused = false;
                    this.goingToStart = true;
                    this.clearLegTargets();
                    this.resetDriftDetectors();
                    ChatUtils.info(
                        "Position stable again. Auto-resuming: navigating back to saved position X=%d Z=%d.",
                        new Object[]{pd.currPos.getX(), pd.currPos.getZ()}
                    );
                }

                return true;
            } else {
                return false;
            }
        }
    }

    protected boolean tickOverworldGoToStart() {
        if (!this.goingToStart) {
            return false;
        } else {
            AreaLoaderMode.PathingData pd = this.pathingData();
            this.updateGoalWaypoint(pd.currPos);
            if (this.reachedPoint(pd.currPos, 5.0)) {
                this.goingToStart = false;
                this.clearLegTargets();
                this.resetDriftDetectors();
            } else {
                this.mc.player.setYaw((float)Rotations.getYaw(pd.currPos.toCenterPos()));
                Utils.setPressed(this.mc.options.forwardKey, true);
            }

            return true;
        }
    }

    protected boolean tickOverworldRecovery() {
        if (!this.recovering) {
            return false;
        } else if (this.recoveryTarget == null) {
            this.recovering = false;
            return true;
        } else {
            if (this.reachedPoint(this.recoveryTarget, 20.0)) {
                this.debugInfo("Recovery complete. Resuming path at X=%d Z=%d", this.recoveryTarget.getX(), this.recoveryTarget.getZ());
                this.recovering = false;
                this.recoveryTarget = null;
                this.clearLegTargets();
                this.resetDriftDetectors();
            } else {
                this.updateGoalWaypoint(this.recoveryTarget);
                this.mc.player.setYaw((float)Rotations.getYaw(this.recoveryTarget.toCenterPos()));
                Utils.setPressed(this.mc.options.forwardKey, true);
            }

            return true;
        }
    }

    protected void startRecovery(BlockPos target) {
        AreaLoaderMode.PathingData pd = this.pathingData();
        pd.currPos = target;
        this.saveToJsonExact(pd);
        ChatUtils.info("Saved recovery point at X=%d Z=%d. Navigating back to resume the path.", new Object[]{target.getX(), target.getZ()});
        this.recovering = true;
        this.recoveryTarget = target;
        this.clearLegTargets();
        this.resetDriftDetectors();
    }

    protected boolean reachedPoint(BlockPos target, double reach) {
        double distance = this.horizontalDistanceTo(target);
        if (distance < reach) {
            return true;
        } else if (distance >= 60.0) {
            return false;
        } else {
            Vec3d vel = this.mc.player.getVelocity();
            if (vel.x * vel.x + vel.z * vel.z < 0.04) {
                return false;
            } else {
                double dx = target.getX() + 0.5 - this.mc.player.getX();
                double dz = target.getZ() + 0.5 - this.mc.player.getZ();
                return vel.x * dx + vel.z * dz < 0.0;
            }
        }
    }

    protected void resetDriftDetectors() {
        this.supposedYaw = Float.NaN;
        this.lastOffTrackDistance = 0.0;
        this.overshootGrowTicks = 0;
        this.headingDriftTicks = 0;
    }

    protected void checkTurnDrift(double offTrackDistance, BlockPos expectedPos) {
        double overshootTrip = Math.max(60, (Integer)this.searchArea.spiralCornerReachDistance.get() * 3);
        if (offTrackDistance > overshootTrip && offTrackDistance > this.lastOffTrackDistance + 0.25) {
            this.overshootGrowTicks++;
        } else {
            this.overshootGrowTicks = 0;
        }

        this.lastOffTrackDistance = offTrackDistance;
        Vec3d vel = this.mc.player.getVelocity();
        double horizontalSpeedSq = vel.x * vel.x + vel.z * vel.z;
        if (!Float.isNaN(this.supposedYaw) && horizontalSpeedSq > 0.04) {
            float motionYaw = normalizeYaw((float)Math.toDegrees(Math.atan2(-vel.x, vel.z)));
            if (yawDistance(motionYaw, this.supposedYaw) > 45.0F) {
                this.headingDriftTicks++;
            } else {
                this.headingDriftTicks = 0;
            }
        } else {
            this.headingDriftTicks = 0;
        }

        if (this.overshootGrowTicks >= 20) {
            this.debugInfo(
                "Overdrift detected: off-track %.0f blocks and growing (supposed yaw %.0f). Recovering to the path.", offTrackDistance, this.supposedYaw
            );
            this.startRecovery(expectedPos);
        } else if (this.headingDriftTicks >= 60) {
            this.debugInfo("Heading drift detected: motion is >%.0f\u00b0 off the supposed yaw %.0f. Recovering to the path.", 45.0F, this.supposedYaw);
            this.startRecovery(expectedPos);
        }
    }

    protected boolean isElytraRecastRecovering() {
        return this.elytraRecast != null && this.elytraRecast.isActive() && this.elytraRecast.isRecovering();
    }

    protected boolean tickNetherGoToStart(int reachDist) {
        if (!this.goingToStart) {
            return false;
        } else {
            AreaLoaderMode.PathingData pd = this.pathingData();
            if (this.horizontalDistanceTo(pd.currPos) < reachDist) {
                this.goingToStart = false;
                this.lastKnownGoodPosition = pd.currPos;
                this.clearLegTargets();
                this.debugInfo("%s: Reached saved position X=%d Z=%d. Resuming.", this.type, pd.currPos.getX(), pd.currPos.getZ());
            } else if (this.needsNewGoal()) {
                this.setBaritoneGoal(pd.currPos);
            }

            return true;
        }
    }

    protected boolean tickNetherRecovery(int reachDist) {
        if (!this.recovering) {
            return false;
        } else if (this.recoveryTarget == null) {
            this.recovering = false;
            return false;
        } else if (this.isElytraRecastRecovering()) {
            this.debugInfo("%s: Waiting for ElytraRecast recovery to complete...", this.type);
            return true;
        } else {
            if (this.horizontalDistanceTo(this.recoveryTarget) < reachDist) {
                this.debugInfo(
                    "%s: Recovery complete. Resuming from X=%d Z=%d", this.type, this.recoveryTarget.getX(), this.recoveryTarget.getZ()
                );
                this.recovering = false;
                this.recoveryTarget = null;
                this.offTrackCounter = 0;
                this.recoveryCompletedTime = System.currentTimeMillis();
                this.lastKnownGoodPosition = this.mc.player.getBlockPos();
                this.clearLegTargets();
            } else if (this.needsNewGoal()) {
                this.setBaritoneGoal(this.recoveryTarget);
            }

            return true;
        }
    }

    protected boolean inNetherRecoveryCooldown(BlockPos currentTarget) {
        if (this.recoveryCompletedTime > 0L && System.currentTimeMillis() - this.recoveryCompletedTime < 5000L) {
            if (this.needsNewGoal()) {
                this.setBaritoneGoal(currentTarget);
            }

            return true;
        } else {
            return false;
        }
    }

    protected boolean tickNetherOffTrack(double offTrackDist, int reachDist) {
        if (offTrackDist > 200.0) {
            this.offTrackCounter++;
            if (this.offTrackCounter >= 10) {
                this.debugInfo("%s: Off-track by %.0f blocks. Saving state and initiating recovery...", this.type, offTrackDist);
                AreaLoaderMode.PathingData pd = this.pathingData();
                BlockPos currentPos = this.mc.player.getBlockPos();
                double distToLastGood = this.lastKnownGoodPosition != null ? Math.sqrt(currentPos.getSquaredDistance(this.lastKnownGoodPosition)) : Double.MAX_VALUE;
                if (this.lastKnownGoodPosition != null && distToLastGood > reachDist * 2) {
                    pd.currPos = this.lastKnownGoodPosition;
                    this.recoveryTarget = this.lastKnownGoodPosition;
                    ChatUtils.info(
                        "%s: Saved recovery point at X=%d Z=%d. Navigating back.",
                        new Object[]{this.type, this.lastKnownGoodPosition.getX(), this.lastKnownGoodPosition.getZ()}
                    );
                } else {
                    this.recoveryTarget = pd.currPos;
                    ChatUtils.info(
                        "%s: Recovering to last saved position X=%d Z=%d", new Object[]{this.type, pd.currPos.getX(), pd.currPos.getZ()}
                    );
                }

                this.saveToJsonExact(pd);
                this.recovering = true;
                this.clearLegTargets();
                this.offTrackCounter = 0;
                this.setBaritoneGoal(this.recoveryTarget);
                return true;
            }
        } else {
            this.offTrackCounter = 0;
            this.lastKnownGoodPosition = this.mc.player.getBlockPos();
        }

        return false;
    }

    protected String getDimensionSuffix() {
        if (this.mc.world == null) {
            return this.lastKnownDimensionSuffix != null ? this.lastKnownDimensionSuffix : null;
        } else {
            try {
                String suffix;
                if (this.mc.world.getRegistryKey().equals(World.NETHER)) {
                    suffix = "_nether";
                } else if (this.mc.world.getRegistryKey().equals(World.END)) {
                    suffix = "_end";
                } else {
                    suffix = "_overworld";
                }

                this.lastKnownDimensionSuffix = suffix;
                return suffix;
            } catch (Exception var2) {
                return this.lastKnownDimensionSuffix != null ? this.lastKnownDimensionSuffix : null;
            }
        }
    }

    protected File getJsonFile(String fileName) {
        try {
            if (this.activeDimension != null) {
                return this.activeSaveFile;
            } else {
                String dimensionSuffix = this.getDimensionSuffix();
                if (dimensionSuffix == null) {
                    this.debugInfo("Cannot determine dimension for save file - skipping save to prevent corruption");
                    return null;
                } else {
                    return this.getJsonFileForDimension(fileName, dimensionSuffix);
                }
            }
        } catch (Exception var3) {
            Bep.LOG.error("Unexpected failure", var3);
            return null;
        }
    }

    protected File getJsonFileForDimension(String fileName, String dimensionSuffix) {
        try {
            String saveName = (String)this.searchArea.saveLocation.get();
            if (saveName == null || saveName.trim().isEmpty()) {
                saveName = "default";
            }

            File baseDir = new File(MeteorClient.FOLDER, "arealoader");
            File saveDir = new File(baseDir, saveName);
            return new File(saveDir, fileName + dimensionSuffix + ".json");
        } catch (Exception var6) {
            Bep.LOG.error("Unexpected failure", var6);
            return null;
        }
    }

    protected void saveToJson(boolean goingToStart, AreaLoaderMode.PathingData pd) {
        if (pd != null) {
            if (!goingToStart && !this.recovering && !this.teleportPaused) {
                if (!this.dimensionStopped
                    && this.mc.player != null
                    && this.mc.world != null
                    && this.activeDimension != null
                    && this.activeDimension.equals(this.mc.world.getRegistryKey().getValue().toString())) {
                    pd.currPos = this.mc.player.getBlockPos();
                } else if (this.activeDimension != null && this.activeDimension.equals(this.lastTickDimension) && this.lastTickPos != null) {
                    pd.currPos = this.lastTickPos;
                }
            }

            this.saveToJsonExact(pd);
        }
    }

    protected void saveToJsonExact(AreaLoaderMode.PathingData pd) {
        if (pd != null) {
            File file = this.getJsonFile(this.saveFileName());
            if (file == null) {
                this.debugInfo("Skipping save: cannot determine correct dimension file (likely in queue/disconnected)");
            } else {
                if (writeJson(file, pd)) {
                    long now = System.currentTimeMillis();
                    if (now - this.lastSaveLogTime >= 30000L) {
                        this.lastSaveLogTime = now;
                        this.debugInfo("Progress saved to: " + file.getAbsolutePath());
                    }
                }
            }
        }
    }

    protected boolean writeState(AreaLoaderMode.PathingData pd) {
        File file = this.getJsonFile(this.saveFileName());
        if (file == null) {
            ChatUtils.error("Cannot determine the save file: no dimension known (join a world first).", new Object[0]);
            return false;
        } else {
            return writeJson(file, pd);
        }
    }

    JsonObject readSavedJson() {
        File file = this.getJsonFile(this.saveFileName());
        if (file != null && file.exists()) {
            try {
                JsonObject var3;
                try (Reader reader = new FileReader(file, StandardCharsets.UTF_8)) {
                    var3 = (JsonObject)GSON.fromJson(reader, JsonObject.class);
                }

                return var3;
            } catch (Exception var7) {
                return null;
            }
        } else {
            return null;
        }
    }

    protected static boolean writeJson(File file, Object data) {
        File dir = file.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) {
            ChatUtils.error("Failed to create save directory: %s", new Object[]{dir.getAbsolutePath()});
            return false;
        } else {
            File tmp = new File(dir, file.getName() + ".tmp");

            try {
                try (Writer writer = new FileWriter(tmp, StandardCharsets.UTF_8)) {
                    GSON.toJson(data, writer);
                }

                try {
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException var8) {
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }

                return true;
            } catch (Exception var10) {
                ChatUtils.error("Failed to save %s: %s", new Object[]{file.getName(), var10.getMessage()});
                return false;
            }
        }
    }

    public void clear() {
        File file = this.getJsonFile(this.saveFileName());
        if (file != null && file.exists()) {
            if (file.delete()) {
                this.debugInfo("\u2713 Cleared saved " + this.type + " progress from: " + file.getAbsolutePath());
                this.resetState();
            } else {
                this.debugInfo("\u2717 Failed to delete " + this.type + " save file: " + file.getAbsolutePath());
            }
        } else if (file != null) {
            this.debugInfo("No saved " + this.type + " progress to clear (file doesn't exist: " + file.getAbsolutePath() + ")");
            this.resetState();
        } else {
            this.debugInfo("No saved " + this.type + " progress to clear (invalid save path)");
        }
    }

    public void clearAll() {
        this.debugInfo("Clearing all AreaLoader saved progress (all dimensions)...");
        int deletedCount = 0;
        String[] dimensionSuffixes = new String[]{"_overworld", "_nether", "_end", ""};

        for (AreaLoaderModes mode : AreaLoaderModes.values()) {
            for (String suffix : dimensionSuffixes) {
                File file = this.getJsonFileForDimension(mode.fileName(), suffix);
                if (file != null && file.exists()) {
                    if (file.delete()) {
                        deletedCount++;
                        this.debugInfo("\u2713 Deleted " + mode.fileName() + suffix + ".json");
                    } else {
                        this.debugInfo("\u2717 Failed to delete " + mode.fileName() + suffix + ".json");
                    }
                }
            }
        }

        this.lastKnownDimensionSuffix = null;
        this.resetState();
        if (deletedCount == 0) {
            this.debugInfo("No save files found to clear, but in-memory state has been reset.");
        } else {
            this.debugInfo("Successfully deleted " + deletedCount + " save file(s) and reset state. Ready to start fresh!");
        }
    }

    @Override
    public String toString() {
        return this.type.toString();
    }

    protected static enum CurrentDimension {
        OVERWORLD,
        NETHER,
        END,
        UNKNOWN;

        private CurrentDimension() {
        }
    }

    protected static class PathingData {
        public BlockPos initialPos;
        public BlockPos currPos;
        public float yawDirection;
        public boolean mainPath;

        protected PathingData() {
        }

        public static float normalizeYaw(float yaw) {
            yaw %= 360.0F;
            if (yaw < 0.0F) {
                yaw += 360.0F;
            }

            return yaw;
        }
    }
}
