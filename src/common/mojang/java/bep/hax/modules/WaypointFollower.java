package bep.hax.modules;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.pathing.goals.GoalXZ;
import bep.hax.Bep;
import bep.hax.config.BepConfig;
import bep.hax.modules.arealoader.AreaLoader;
import bep.hax.util.BaritoneHelper;
import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.Utils;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.hud.minimap.BuiltInHudModules;
import xaero.hud.minimap.module.MinimapSession;
import xaero.hud.minimap.waypoint.WaypointColor;
import xaero.hud.minimap.waypoint.set.WaypointSet;
import xaero.hud.minimap.world.MinimapWorld;
import xaero.hud.path.XaeroPath;
import xaero.map.mods.SupportMods;

public class WaypointFollower extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgFlight = this.settings.createGroup("Flight");
    private final SettingGroup sgControl = this.settings.createGroup("Control");
    private final List<BlockPos> waypointsToFollow = new ArrayList<>();
    private boolean isInNether = false;
    private boolean isInEnd = false;
    private int currentWaypointIndex = 0;
    private BlockPos currentBaritoneTarget = null;
    private boolean isPaused = false;
    private int waypointsCompletedThisSession = 0;
    private double totalDistanceTraveled = 0.0;
    private Vec3 lastPlayerPos = null;
    private WaypointFollower.FlightMode activeFlightMode = WaypointFollower.FlightMode.None;
    private RocketFly rocketFly = null;
    private Pitch40 pitch40Util = null;
    private TridentFly tridentFly = null;
    private boolean ownsTridentFly;
    private boolean pitch40RocketsModified;
    private ElytraRecast elytraRecast = null;
    private boolean rocketRequested;
    private int lastKnownWaypointCount = 0;
    private int reloadCheckTimer = 0;
    private int startupDelayTicks = 0;
    private boolean startupRecastTriggered = false;
    private int glidingTicksAfterStartup = 0;
    private boolean baritoneActivatedAfterStartup = false;
    private boolean waypointsFullyLoaded = false;
    private String lastDimensionKey = "";
    private volatile String lastWaypointWorldKey = "";
    private Thread waypointLoadThread = null;
    private volatile int waypointLoadGeneration;
    private volatile boolean isDeactivating = false;
    private boolean wasInSurvival = false;
    private final Setting<String> waypointPrefix = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("waypoint-prefix")).description("Prefix for waypoints that should be followed (e.g., 'Hunt_')"))
                    .defaultValue("Hunt_"))
                .build()
        );
    private final Setting<WaypointFollower.FollowMode> followMode = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("follow-mode"))
                        .description("How to follow waypoints: Closest goes to nearest waypoint, Numerical follows in order"))
                    .defaultValue(WaypointFollower.FollowMode.Numerical))
                .build()
        );
    private final Setting<Double> reachDistance = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("reach-distance"))
                    .description("Horizontal distance to consider a waypoint reached (ignores Y level)"))
                .defaultValue(20.0)
                .range(1.0, 50.0)
                .sliderRange(1.0, 100.0)
                .build()
        );
    private final Setting<Boolean> showStatistics = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-statistics"))
                        .description("Show session statistics in info string"))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> showChatMessages = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-chat-messages"))
                        .description("Show chat notifications (disable to hide messages containing coordinates)"))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> completionSound = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("completion-sound"))
                        .description("Play a sound when all waypoints have been reached"))
                    .defaultValue(true))
                .build()
        );
    private final Setting<WaypointFollower.CompletionAction> completionAction = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("on-completion"))
                        .description("Action to run after disabling Waypoint Follower when it runs out of waypoints to follow."))
                    .defaultValue(WaypointFollower.CompletionAction.None))
                .build()
        );
    private final Setting<Keybind> addWaypointKey = this.sgControl
        .add(
            ((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)new meteordevelopment.meteorclient.settings.KeybindSetting.Builder()
                            .name("add-waypoint-key"))
                        .description("Key to add a hunt waypoint at mouse position on Xaero's map (works even when module is off)"))
                    .defaultValue(Keybind.fromKey(82)))
                .build()
        );
    private final Setting<Keybind> clearWaypoints = this.sgControl
        .add(
            ((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)new meteordevelopment.meteorclient.settings.KeybindSetting.Builder()
                            .name("clear-waypoints"))
                        .description("Clears all follow waypoints (only works when Xaero's world map is open)"))
                    .defaultValue(Keybind.none()))
                .action(() -> {
                    if (this.mc.gui.screen() != null && this.mc.gui.screen().getClass().getName().equals("xaero.map.gui.GuiMap")) {
                        if (!this.isTextFieldFocusedInXaeroMap()) {
                            this.clearAllFollowWaypoints();
                            this.waypointsToFollow.clear();
                            this.currentWaypointIndex = 0;
                            if ((Boolean)this.showChatMessages.get()) {
                                this.info("Cleared all hunt waypoints", new Object[0]);
                            }
                        }
                    }
                })
                .build()
        );
    private final Setting<Keybind> skipWaypointKey = this.sgControl
        .add(
            ((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)new meteordevelopment.meteorclient.settings.KeybindSetting.Builder()
                            .name("skip-waypoint"))
                        .description("Skip to next waypoint in the list"))
                    .defaultValue(Keybind.none()))
                .action(() -> {
                    if (!this.isTypingInTextField()) {
                        if (this.isActive() && !this.waypointsToFollow.isEmpty()) {
                            BlockPos current = this.getNextWaypoint();
                            if (current != null) {
                                this.removeCurrentWaypoint(current);
                                if ((Boolean)this.showChatMessages.get()) {
                                    this.info("Skipped waypoint. %s remaining.", new Object[]{this.waypointsToFollow.size()});
                                }
                            }
                        }
                    }
                })
                .build()
        );
    private final Setting<Keybind> pauseResumeKey = this.sgControl
        .add(
            ((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)((meteordevelopment.meteorclient.settings.KeybindSetting.Builder)new meteordevelopment.meteorclient.settings.KeybindSetting.Builder()
                            .name("pause-resume"))
                        .description("Pause or resume waypoint following"))
                    .defaultValue(Keybind.none()))
                .action(() -> {
                    if (!this.isTypingInTextField()) {
                        if (this.isActive()) {
                            this.isPaused = !this.isPaused;
                            if (this.isPaused) {
                                this.stopFlightMode();
                                this.stopBaritone();
                                if ((Boolean)this.showChatMessages.get()) {
                                    this.info("Waypoint following paused", new Object[0]);
                                }
                            } else if ((Boolean)this.showChatMessages.get()) {
                                this.info("Waypoint following resumed", new Object[0]);
                            }
                        }
                    }
                })
                .build()
        );
    private final Setting<WaypointFollower.NetherFlightMode> netherFlightMode = this.sgFlight
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("nether-flight-mode"))
                        .description("Flight mode to use in the Nether (Baritone uses elytra pathfinding, None only rotates yaw)"))
                    .defaultValue(WaypointFollower.NetherFlightMode.Baritone))
                .build()
        );
    private final Setting<WaypointFollower.FlightMode> overworldFlightMode = this.sgFlight
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("overworld-flight-mode"))
                        .description("Flight mode to use in the Overworld"))
                    .defaultValue(WaypointFollower.FlightMode.Pitch40))
                .build()
        );
    private final Setting<WaypointFollower.FlightMode> endFlightMode = this.sgFlight
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("end-flight-mode"))
                        .description("Flight mode to use in the End"))
                    .defaultValue(WaypointFollower.FlightMode.Pitch40))
                .build()
        );
    private final Setting<Boolean> snapRotation = this.sgFlight
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("snap-rotation"))
                        .description("Snap yaw instantly to the waypoint heading instead of easing in. No drift, but more detectable."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Double> rotationSpeed = this.sgFlight
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("rotation-speed"))
                        .description("Fraction of the yaw error corrected each tick (0.01 smooth, 0.2 snappy). Higher reduces drift on far waypoints."))
                    .defaultValue(0.1)
                    .range(0.01, 1.0)
                    .sliderRange(0.01, 0.5)
                    .visible(() -> !(Boolean)this.snapRotation.get()))
                .build()
        );
    private final Setting<Double> yawDeadzone = this.sgFlight
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("yaw-deadzone"))
                    .description("Yaw error in degrees below which no correction is applied. Lower = tighter tracking; 0 always corrects."))
                .defaultValue(0.5)
                .range(0.0, 10.0)
                .sliderRange(0.0, 5.0)
                .build()
        );
    private final Setting<Double> netherReachMultiplier = this.sgFlight
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("nether-reach-multiplier"))
                    .description("Multiplier for reach distance in the Nether (waypoints may be stored in overworld scale)"))
                .defaultValue(5.0)
                .range(1.0, 10.0)
                .sliderRange(1.0, 10.0)
                .build()
        );
    private final Setting<Boolean> autoStartFlight = this.sgFlight
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("auto-start-flight"))
                        .description("Automatically trigger ElytraRecast to start flying after relog/activation."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> startupDelay = this.sgFlight
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("startup-delay"))
                            .description("Ticks to wait after activation before starting flight."))
                        .defaultValue(5))
                    .range(0, 40)
                    .sliderRange(0, 40)
                    .visible(this.autoStartFlight::get))
                .build()
        );
    public static final String HUNT_SYMBOL = "H";
    public static final WaypointColor HUNT_COLOR = WaypointColor.AQUA;

    public WaypointFollower() {
        super(Bep.HUNT_CATEGORY, "waypoint-follower", "Advanced waypoint following system with multi-dimensional flight support");
    }

    public void onActivate() {
        if (this.mc.level != null && this.mc.player != null) {
            this.rocketFly = (RocketFly)Modules.get().get(RocketFly.class);
            this.pitch40Util = (Pitch40)Modules.get().get(Pitch40.class);
            this.tridentFly = (TridentFly)Modules.get().get(TridentFly.class);
            this.elytraRecast = (ElytraRecast)Modules.get().get(ElytraRecast.class);
            this.isDeactivating = false;
            this.isInNether = this.isInNether(this.mc.level);
            this.isInEnd = this.isInEnd(this.mc.level);
            this.isPaused = false;
            this.waypointsCompletedThisSession = 0;
            this.totalDistanceTraveled = 0.0;
            this.lastPlayerPos = this.mc.player.position();
            this.waypointsToFollow.clear();
            this.currentWaypointIndex = 0;
            this.startupDelayTicks = 0;
            this.startupRecastTriggered = false;
            this.glidingTicksAfterStartup = 0;
            this.baritoneActivatedAfterStartup = false;
            this.waypointsFullyLoaded = false;
            this.wasInSurvival = this.mc.gameMode == null || this.mc.gameMode.getPlayerMode() == GameType.SURVIVAL;
            this.lastDimensionKey = this.getCurrentDimensionKey();
            this.lastWaypointWorldKey = "";
            this.startAsyncWaypointLoad();
            this.activeFlightMode = WaypointFollower.FlightMode.None;
        }
    }

    public void onDeactivate() {
        this.isDeactivating = true;
        this.waypointLoadGeneration++;
        this.stopFlightMode();
        this.stopBaritone();
        if (this.waypointLoadThread != null && this.waypointLoadThread.isAlive()) {
            this.waypointLoadThread.interrupt();
        }

        if (this.rocketFly != null && this.rocketFly.isActive()) {
            this.rocketFly.toggle();
        }

        if (this.pitch40Util != null && this.pitch40Util.isActive()) {
            this.pitch40Util.toggle();
        }

        if (this.tridentFly != null && this.tridentFly.isActive()) {
            this.tridentFly.stopTravel();
            if (this.ownsTridentFly) {
                this.tridentFly.toggle();
            }
        }

        this.ownsTridentFly = false;

        this.currentBaritoneTarget = null;
        this.activeFlightMode = WaypointFollower.FlightMode.None;
        this.rocketRequested = false;
        this.isPaused = false;
        if ((Boolean)this.showChatMessages.get() && this.waypointsCompletedThisSession > 0) {
            this.info("Session completed: %d waypoints, %.1f blocks traveled", new Object[]{this.waypointsCompletedThisSession, this.totalDistanceTraveled});
        }
    }

    private void stopBaritone() {
        try {
            IBaritone baritoneInstance = BaritoneAPI.getProvider().getPrimaryBaritone();
            baritoneInstance.getPathingBehavior().cancelEverything();
            baritoneInstance.getCustomGoalProcess().setGoal(null);
            baritoneInstance.getInputOverrideHandler().clearAllKeys();
            if (BaritoneHelper.hasElytraProcess()) {
                baritoneInstance.getCommandManager().execute("forcecancel");
                baritoneInstance.getPathingBehavior().forceCancel();
            }
        } catch (Exception var2) {
        }

        this.currentBaritoneTarget = null;
    }

    private void rearmStartupFlight() {
        this.startupRecastTriggered = false;
        this.baritoneActivatedAfterStartup = false;
        this.startupDelayTicks = 0;
        this.glidingTicksAfterStartup = 0;
    }

    public String getWaypointPrefix() {
        return (String)this.waypointPrefix.get();
    }

    public void clearTrackedWaypoints() {
        this.waypointsToFollow.clear();
        this.currentWaypointIndex = 0;
    }

    public int skipCurrentWaypoint() {
        if (this.waypointsToFollow.isEmpty()) {
            return -1;
        } else {
            BlockPos current = this.getNextWaypoint();
            if (current != null) {
                this.removeCurrentWaypoint(current);
                return this.waypointsToFollow.size();
            } else {
                return -1;
            }
        }
    }

    public boolean isPaused() {
        return this.isPaused;
    }

    public void pause() {
        if (!this.isPaused) {
            this.isPaused = true;
            this.stopFlightMode();
            this.stopBaritone();
        }
    }

    public void resume() {
        this.isPaused = false;
    }

    public boolean shouldShowChatMessages() {
        return (Boolean)this.showChatMessages.get();
    }

    public Keybind getAddWaypointKey() {
        return (Keybind)this.addWaypointKey.get();
    }

    public boolean isSteering(Module controller) {
        return this.isActive() && !this.isPaused
            ? controller == this.rocketFly && this.activeFlightMode == WaypointFollower.FlightMode.RocketFly
                || controller == this.pitch40Util && this.activeFlightMode == WaypointFollower.FlightMode.Pitch40
                || controller == this.tridentFly && this.activeFlightMode == WaypointFollower.FlightMode.TridentFly
            : false;
    }

    public int getNextWaypointNumber(MinimapWorld waypointWorld) {
        try {
            if (waypointWorld == null) {
                return 0;
            } else {
                WaypointSet currentSet = waypointWorld.getCurrentWaypointSet();
                if (currentSet == null) {
                    return 0;
                } else {
                    String prefix = (String)this.waypointPrefix.get();
                    int highestNumber = -1;

                    for (Waypoint waypoint : currentSet.getWaypoints()) {
                        if (waypoint.getName().startsWith(prefix)) {
                            try {
                                String suffix = waypoint.getName().substring(prefix.length());
                                int num = Integer.parseInt(suffix);
                                if (num > highestNumber) {
                                    highestNumber = num;
                                }
                            } catch (NumberFormatException var9) {
                            }
                        }
                    }

                    return highestNumber + 1;
                }
            }
        } catch (Exception var10) {
            return this.waypointsToFollow.size();
        }
    }

    public int getTotalHuntWaypointCount() {
        try {
            MinimapWorld waypointWorld = this.getWaypointWorld();
            if (waypointWorld == null) {
                return 0;
            } else {
                WaypointSet currentSet = waypointWorld.getCurrentWaypointSet();
                if (currentSet == null) {
                    return 0;
                } else {
                    String prefix = (String)this.waypointPrefix.get();
                    int count = 0;

                    for (Waypoint waypoint : currentSet.getWaypoints()) {
                        if (waypoint.getName().startsWith(prefix)) {
                            count++;
                        }
                    }

                    return count;
                }
            }
        } catch (Exception var7) {
            return this.waypointsToFollow.size();
        }
    }

    public void addWaypointToTrack(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!this.waypointsToFollow.contains(pos)) {
            this.waypointsToFollow.add(pos);
            if (this.isActive() && (Boolean)this.showChatMessages.get()) {
                this.info("Added waypoint to tracking list", new Object[0]);
            }
        }

        this.lastKnownWaypointCount = this.getTotalHuntWaypointCount();
    }

    private boolean isInNether(Level world) {
        try {
            return world.dimension() == Level.NETHER;
        } catch (Throwable var3) {
            return false;
        }
    }

    private boolean isInEnd(Level world) {
        try {
            return world.dimension() == Level.END;
        } catch (Throwable var3) {
            return false;
        }
    }

    private String getCurrentDimensionKey() {
        if (this.mc.level == null) {
            return "unknown";
        } else {
            try {
                return this.mc.level.dimension().identifier().toString();
            } catch (Exception var2) {
                return "unknown";
            }
        }
    }

    public MinimapWorld getWaypointWorld() {
        try {
            MinimapSession session = (MinimapSession)BuiltInHudModules.MINIMAP.getCurrentSession();
            if (session != null) {
                MinimapWorld current = session.getWorldManager().getCurrentWorld();
                if (current != null) {
                    return current;
                }
            }
        } catch (Exception var3) {
        }

        return SupportMods.xaeroMinimap.getWaypointWorld();
    }

    private String getWaypointWorldKey(MinimapWorld world) {
        if (world == null) {
            return "";
        } else {
            try {
                XaeroPath path = world.getFullPath();
                return (path == null ? "?" : path.toString()) + "|" + world.getCurrentWaypointSetId();
            } catch (Exception var3) {
                return "";
            }
        }
    }

    private String getWaypointWorldKey() {
        return this.getWaypointWorldKey(this.getWaypointWorld());
    }

    public int toPlayerDimensionCoord(int waypointCoord) {
        return (int)Math.floor(waypointCoord * this.getWaypointToPlayerScale());
    }

    public int toWaypointWorldCoord(int playerCoord, MinimapWorld waypointWorld) {
        try {
            MinimapSession session = (MinimapSession)BuiltInHudModules.MINIMAP.getCurrentSession();
            if (session != null && this.mc.level != null && waypointWorld != null) {
                double waypointScale = session.getDimensionHelper().getDimCoordinateScale(waypointWorld);
                double playerScale = this.mc.level.dimensionType().coordinateScale();
                return !(waypointScale <= 0.0) && !(playerScale <= 0.0) ? (int)Math.floor(playerCoord * (playerScale / waypointScale)) : playerCoord;
            } else {
                return playerCoord;
            }
        } catch (Exception var8) {
            return playerCoord;
        }
    }

    public static int getWaypointY(MinimapWorld waypointWorld) {
        try {
            ResourceKey<Level> dim = waypointWorld == null ? null : waypointWorld.getDimId();
            if (dim == Level.NETHER) {
                return 120;
            }

            if (dim == Level.END) {
                return 70;
            }
        } catch (Exception var2) {
        }

        return 320;
    }

    private double getWaypointToPlayerScale() {
        try {
            MinimapSession session = (MinimapSession)BuiltInHudModules.MINIMAP.getCurrentSession();
            if (session != null && this.mc.level != null) {
                MinimapWorld waypointWorld = this.getWaypointWorld();
                if (waypointWorld == null) {
                    return 1.0;
                } else {
                    double storedScale = session.getDimensionHelper().getDimCoordinateScale(waypointWorld);
                    double playerScale = this.mc.level.dimensionType().coordinateScale();
                    return !(storedScale <= 0.0) && !(playerScale <= 0.0) ? storedScale / playerScale : 1.0;
                }
            } else {
                return 1.0;
            }
        } catch (Exception var7) {
            return 1.0;
        }
    }

    private void startAsyncWaypointLoad() {
        if (this.waypointLoadThread != null && this.waypointLoadThread.isAlive()) {
            this.waypointLoadThread.interrupt();
        }

        int generation = ++this.waypointLoadGeneration;
        ClientLevel level = this.mc.level;
        this.waypointLoadThread = new Thread(
            () -> {
                try {
                    try {
                        MinimapSession minimapSession = (MinimapSession)BuiltInHudModules.MINIMAP.getCurrentSession();
                        if (minimapSession != null) {
                            minimapSession.getWaypointSession();
                            minimapSession.getWorldManager();
                        }
                    } catch (Exception var7) {
                    }

                    for (int i = 0; i < 5; i++) {
                        try {
                            SupportMods.xaeroMinimap.requestWaypointsRefresh();
                            Thread.sleep(250L);
                        } catch (InterruptedException var5) {
                            return;
                        } catch (Exception var6) {
                        }
                    }

                    for (int attempt = 0; attempt < 10; attempt++) {
                        try {
                            Thread.sleep(300L);
                            if (generation != this.waypointLoadGeneration || Thread.currentThread().isInterrupted()) {
                                return;
                            }

                            if (this.attemptWaypointLoad(attempt + 1, generation, level)) {
                                return;
                            }
                        } catch (InterruptedException var8) {
                            return;
                        }
                    }

                    if ((Boolean)this.showChatMessages.get()) {
                        this.mc
                            .execute(
                                () -> {
                                    if (this.isActive()
                                        && !this.isDeactivating
                                        && this.mc.player != null
                                        && this.mc.level == level
                                        && generation == this.waypointLoadGeneration) {
                                        this.warning("Waypoints may not have loaded - try opening world map manually", new Object[0]);
                                    }
                                }
                            );
                    }
                } catch (Exception var9) {
                    if ((Boolean)this.showChatMessages.get()) {
                        this.mc
                            .execute(
                                () -> {
                                    if (this.isActive()
                                        && !this.isDeactivating
                                        && this.mc.player != null
                                        && this.mc.level == level
                                        && generation == this.waypointLoadGeneration) {
                                        this.error("Waypoint loading error: %s", new Object[]{var9.getMessage()});
                                    }
                                }
                            );
                    }
                }
            },
            "WaypointFollower-Loader"
        );
        this.waypointLoadThread.setDaemon(true);
        this.waypointLoadThread.start();
    }

    private int extractOrderNumber(String waypointName, String prefix) {
        try {
            String suffix = waypointName.substring(prefix.length());
            return Integer.parseInt(suffix);
        } catch (IndexOutOfBoundsException | NumberFormatException var4) {
            return Integer.MAX_VALUE;
        }
    }

    private boolean attemptWaypointLoad(int retries, int generation, ClientLevel level) {
        try {
            SupportMods.xaeroMinimap.requestWaypointsRefresh();
            MinimapWorld waypointWorld = this.getWaypointWorld();
            boolean fromEnd = this.isInEnd;
            if (waypointWorld == null) {
                if (retries >= 10) {
                    this.mc
                        .execute(
                            () -> {
                                if (this.isActive()
                                    && !this.isDeactivating
                                    && this.mc.player != null
                                    && this.mc.level == level
                                    && generation == this.waypointLoadGeneration) {
                                    if ((Boolean)this.showChatMessages.get()) {
                                        this.error("Waypoint world is null after %s retries", new Object[]{retries});
                                    }

                                    this.waypointsFullyLoaded = true;
                                }
                            }
                        );
                }

                return retries >= 10;
            } else {
                WaypointSet currentSet = waypointWorld.getCurrentWaypointSet();
                if (currentSet == null) {
                    if (retries >= 10) {
                        this.mc
                            .execute(
                                () -> {
                                    if (this.isActive()
                                        && !this.isDeactivating
                                        && this.mc.player != null
                                        && this.mc.level == level
                                        && generation == this.waypointLoadGeneration) {
                                        if ((Boolean)this.showChatMessages.get()) {
                                            this.error("Current waypoint set is null after %s retries", new Object[]{retries});
                                        }

                                        this.waypointsFullyLoaded = true;
                                    }
                                }
                            );
                    }

                    return retries >= 10;
                } else {
                    String prefix = (String)this.waypointPrefix.get();
                    List<Waypoint> huntWaypoints = new ArrayList<>();

                    for (Waypoint wp : currentSet.getWaypoints()) {
                        if (wp.getName().startsWith(prefix) && !wp.isDisabled()) {
                            huntWaypoints.add(wp);
                        }
                    }

                    huntWaypoints.sort((wp1, wp2) -> {
                        int order1 = this.extractOrderNumber(wp1.getName(), prefix);
                        int order2 = this.extractOrderNumber(wp2.getName(), prefix);
                        return Integer.compare(order1, order2);
                    });
                    List<BlockPos> loadedWaypoints = new ArrayList<>();

                    for (Waypoint wpx : huntWaypoints) {
                        loadedWaypoints.add(new BlockPos(wpx.getX(), wpx.getY(), wpx.getZ()));
                    }

                    String worldKey = this.getWaypointWorldKey(waypointWorld);
                    int waypointCount = this.getTotalHuntWaypointCount();
                    this.mc
                        .execute(
                            () -> {
                                if (this.isActive()
                                    && !this.isDeactivating
                                    && this.mc.player != null
                                    && this.mc.level == level
                                    && generation == this.waypointLoadGeneration) {
                                    this.waypointsToFollow.clear();

                                    for (BlockPos pos : loadedWaypoints) {
                                        this.addWaypointToFollow(pos);
                                    }

                                    this.lastWaypointWorldKey = worldKey;
                                    this.lastKnownWaypointCount = waypointCount;
                                    this.waypointsFullyLoaded = true;
                                    if ((Boolean)this.showChatMessages.get()) {
                                        int size = this.waypointsToFollow.size();
                                        if (size > 0) {
                                            String source = fromEnd ? " from end" : "";
                                            this.info("Loaded %s hunt waypoints%s (attempt %s)", new Object[]{size, Lang.tr(source), retries});
                                        } else {
                                            this.info("No waypoints with prefix '%s' found", new Object[]{prefix});
                                        }
                                    }
                                }
                            }
                        );
                    return true;
                }
            }
        } catch (Exception var12) {
            if ((Boolean)this.showChatMessages.get() && retries >= 10) {
                String msg = var12.getMessage();
                this.mc
                    .execute(
                        () -> {
                            if (this.isActive()
                                && !this.isDeactivating
                                && this.mc.player != null
                                && this.mc.level == level
                                && generation == this.waypointLoadGeneration) {
                                this.error("Failed to load waypoints from Xaero: %s", new Object[]{msg});
                            }
                        }
                    );
            }

            return false;
        }
    }

    public void clearAllFollowWaypoints() {
        try {
            MinimapWorld waypointWorld = this.getWaypointWorld();
            if (waypointWorld == null) {
                if ((Boolean)this.showChatMessages.get()) {
                    this.warning("Could not get waypoint world for clearing", new Object[0]);
                }

                return;
            }

            WaypointSet currentSet = waypointWorld.getCurrentWaypointSet();
            if (currentSet == null) {
                if ((Boolean)this.showChatMessages.get()) {
                    this.warning("Could not get waypoint set for clearing", new Object[0]);
                }

                return;
            }

            String prefix = (String)this.waypointPrefix.get();
            List<Waypoint> toRemove = new ArrayList<>();

            for (Waypoint wp : currentSet.getWaypoints()) {
                if (wp.getName().startsWith(prefix)) {
                    toRemove.add(wp);
                }
            }

            for (Waypoint wpx : toRemove) {
                currentSet.remove(wpx);
            }

            try {
                MinimapSession minimapSession = (MinimapSession)BuiltInHudModules.MINIMAP.getCurrentSession();
                if (minimapSession != null) {
                    minimapSession.getWorldManagerIO().saveWorld(waypointWorld);
                    if ((Boolean)this.showChatMessages.get()) {
                        this.info("Cleared %s hunt waypoints (saved to disk)", new Object[]{toRemove.size()});
                    }
                }
            } catch (Exception var7) {
                if ((Boolean)this.showChatMessages.get()) {
                    this.error("Failed to save waypoints to disk: %s", new Object[]{var7.getMessage()});
                }
            }

            SupportMods.xaeroMinimap.requestWaypointsRefresh();
        } catch (Exception var8) {
            if ((Boolean)this.showChatMessages.get()) {
                this.error("Failed to clear waypoints: %s", new Object[]{var8.getMessage()});
            }
        }
    }

    private void removeFollowWaypoint(BlockPos pos) {
        try {
            MinimapWorld waypointWorld = this.getWaypointWorld();
            if (waypointWorld == null) {
                if ((Boolean)this.showChatMessages.get()) {
                    this.warning("Could not get waypoint world for removal", new Object[0]);
                }

                return;
            }

            WaypointSet currentSet = waypointWorld.getCurrentWaypointSet();
            if (currentSet == null) {
                if ((Boolean)this.showChatMessages.get()) {
                    this.warning("Could not get waypoint set for removal", new Object[0]);
                }

                return;
            }

            String prefix = (String)this.waypointPrefix.get();
            List<Waypoint> toRemove = new ArrayList<>();

            for (Waypoint wp : currentSet.getWaypoints()) {
                if (wp.getName().startsWith(prefix) && new BlockPos(wp.getX(), wp.getY(), wp.getZ()).equals(pos)) {
                    toRemove.add(wp);
                }
            }

            if (!toRemove.isEmpty()) {
                for (Waypoint wpx : toRemove) {
                    currentSet.remove(wpx);
                }

                try {
                    MinimapSession minimapSession = (MinimapSession)BuiltInHudModules.MINIMAP.getCurrentSession();
                    if (minimapSession != null) {
                        minimapSession.getWorldManagerIO().saveWorld(waypointWorld);
                    }
                } catch (Exception var8) {
                    if ((Boolean)this.showChatMessages.get()) {
                        this.error("Failed to save waypoints to disk: %s", new Object[]{var8.getMessage()});
                    }
                }

                SupportMods.xaeroMinimap.requestWaypointsRefresh();
            }
        } catch (Exception var9) {
            if ((Boolean)this.showChatMessages.get()) {
                this.error("Failed to remove waypoint: %s", new Object[]{var9.getMessage()});
            }
        }
    }

    private void addWaypointToFollow(BlockPos pos) {
        if (!this.waypointsToFollow.contains(pos)) {
            this.waypointsToFollow.add(pos);
        }
    }

    private BlockPos getNextWaypoint() {
        if (this.waypointsToFollow.isEmpty()) {
            return null;
        } else if (this.followMode.get() == WaypointFollower.FollowMode.Closest) {
            return this.getClosestWaypoint();
        } else {
            if (this.currentWaypointIndex >= this.waypointsToFollow.size()) {
                this.currentWaypointIndex = 0;
            }

            return this.waypointsToFollow.get(this.currentWaypointIndex);
        }
    }

    private BlockPos getClosestWaypoint() {
        if (!this.waypointsToFollow.isEmpty() && this.mc.player != null) {
            Vec3 playerPos = this.mc.player.position();
            BlockPos closest = null;
            double closestDistance = Double.MAX_VALUE;

            for (BlockPos waypoint : this.waypointsToFollow) {
                double distance = this.getHorizontalDistance(playerPos, this.getAdjustedWaypointPos(waypoint));
                if (distance < closestDistance) {
                    closestDistance = distance;
                    closest = waypoint;
                }
            }

            return closest;
        } else {
            return null;
        }
    }

    private void removeCurrentWaypoint(BlockPos waypoint) {
        this.waypointsToFollow.remove(waypoint);
        this.removeFollowWaypoint(waypoint);
        this.lastKnownWaypointCount = this.getTotalHuntWaypointCount();
        this.waypointsCompletedThisSession++;
        if (this.followMode.get() == WaypointFollower.FollowMode.Numerical && this.currentWaypointIndex >= this.waypointsToFollow.size()) {
            this.currentWaypointIndex = 0;
        }
    }

    private void checkAndReloadWaypoints() {
        if (this.waypointsFullyLoaded) {
            this.reloadCheckTimer++;
            if (this.reloadCheckTimer >= 40) {
                this.reloadCheckTimer = 0;

                try {
                    SupportMods.xaeroMinimap.requestWaypointsRefresh();
                } catch (Exception var4) {
                }

                int currentCount = this.getTotalHuntWaypointCount();
                if (currentCount != this.lastKnownWaypointCount) {
                    int before = this.waypointsToFollow.size();
                    if (!this.attemptWaypointLoad(1, this.waypointLoadGeneration, this.mc.level)) {
                        return;
                    }

                    int diff = this.waypointsToFollow.size() - before;
                    if (diff != 0 && (Boolean)this.showChatMessages.get()) {
                        if (diff > 0) {
                            this.info("Auto-reloaded: %s new waypoints added", new Object[]{diff});
                        } else {
                            this.info("Auto-reloaded: %s waypoints removed", new Object[]{Math.abs(diff)});
                        }
                    }
                }
            }
        }
    }

    private boolean startFlightMode(WaypointFollower.FlightMode mode) {
        if (mode != this.activeFlightMode
            || mode != WaypointFollower.FlightMode.None
                && (mode != WaypointFollower.FlightMode.RocketFly || this.rocketFly == null || !this.rocketFly.isActive())
                && (mode != WaypointFollower.FlightMode.Pitch40 || this.pitch40Util == null || !this.pitch40Util.isActive())
                && (mode != WaypointFollower.FlightMode.TridentFly || this.tridentFly == null || !this.tridentFly.isActive())) {
            this.stopFlightMode();
            switch (mode) {
                case RocketFly:
                    if (this.rocketFly != null && !this.rocketFly.isActive()) {
                        this.rocketFly.toggle();
                        this.activeFlightMode = WaypointFollower.FlightMode.RocketFly;
                        return this.rocketFly.isActive();
                    }
                    break;
                case Pitch40:
                    if (this.pitch40Util != null && !this.pitch40Util.isActive()) {
                        this.pitch40Util.toggle();
                        this.activeFlightMode = WaypointFollower.FlightMode.Pitch40;
                        return this.pitch40Util.isActive();
                    }
                    break;
                case TridentFly:
                    if (this.tridentFly != null) {
                        if (!this.tridentFly.isActive()) {
                            this.tridentFly.toggle();
                        }

                        this.tridentFly.startTravel();
                        this.ownsTridentFly = true;
                        this.activeFlightMode = WaypointFollower.FlightMode.TridentFly;
                        return this.tridentFly.isActive();
                    }
                    break;
                case None:
                    this.activeFlightMode = WaypointFollower.FlightMode.None;
            }

            return false;
        } else {
            return false;
        }
    }

    private void stopFlightMode() {
        this.rocketRequested = false;
        if (this.activeFlightMode == WaypointFollower.FlightMode.RocketFly && this.rocketFly != null && this.rocketFly.isActive()) {
            this.rocketFly.toggle();
        } else if (this.activeFlightMode == WaypointFollower.FlightMode.Pitch40 && this.pitch40Util != null && this.pitch40Util.isActive()) {
            this.pitch40Util.toggle();
        } else if (this.activeFlightMode == WaypointFollower.FlightMode.TridentFly && this.tridentFly != null && this.tridentFly.isActive()) {
            this.tridentFly.stopTravel();
            if (this.ownsTridentFly) {
                this.tridentFly.toggle();
            }
        }

        this.ownsTridentFly = false;

        if (this.pitch40RocketsModified) {
            if (this.pitch40Util != null && this.pitch40Util.rockets.get() == Pitch40.Rockets.Keep) {
                this.pitch40Util.rockets.set(Pitch40.Rockets.Off);
            }

            this.pitch40RocketsModified = false;
        }

        this.activeFlightMode = WaypointFollower.FlightMode.None;
    }

    private void rotateYawTowards(Vec3 targetPos, float rotationSpeedMultiplier) {
        if (this.mc.player != null) {
            Vec3 playerPos = this.mc.player.position();
            double deltaX = targetPos.x - playerPos.x;
            double deltaZ = targetPos.z - playerPos.z;
            float targetYaw = (float)(Math.atan2(deltaZ, deltaX) * 180.0 / Math.PI) - 90.0F;
            float currentYaw = this.mc.player.getYRot();
            float yawDiff = targetYaw - currentYaw;

            while (yawDiff > 180.0F) {
                yawDiff -= 360.0F;
            }

            while (yawDiff < -180.0F) {
                yawDiff += 360.0F;
            }

            if (Math.abs(yawDiff) > (float)((Double)this.yawDeadzone.get()).doubleValue()) {
                if ((Boolean)this.snapRotation.get()) {
                    this.mc.player.setYRot(targetYaw);
                } else {
                    this.mc.player.setYRot(currentYaw + yawDiff * rotationSpeedMultiplier);
                }
            }
        }
    }

    private double getHorizontalDistance(Vec3 from, Vec3 to) {
        double deltaX = to.x - from.x;
        double deltaZ = to.z - from.z;
        return Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
    }

    private Vec3 getAdjustedWaypointPos(BlockPos waypoint) {
        int adjustedX = this.toPlayerDimensionCoord(waypoint.getX());
        int adjustedZ = this.toPlayerDimensionCoord(waypoint.getZ());
        return new Vec3(adjustedX + 0.5, waypoint.getY() + 0.5, adjustedZ + 0.5);
    }

    boolean consumeRocketRequest(Pitch40 controller) {
        if (controller == this.pitch40Util && this.isActive() && !this.isPaused && this.rocketRequested) {
            this.rocketRequested = false;
            return true;
        } else {
            return false;
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null) {
            this.rocketRequested = false;
            if (!this.isDeactivating) {
                String currentDim = this.getCurrentDimensionKey();
                if (!currentDim.equals(this.lastDimensionKey)) {
                    this.lastDimensionKey = currentDim;
                    this.isInNether = this.isInNether(this.mc.level);
                    this.isInEnd = this.isInEnd(this.mc.level);
                    if ((Boolean)this.showChatMessages.get()) {
                        this.info("Dimension changed, reloading waypoints...", new Object[0]);
                    }

                    this.stopBaritone();
                    this.waypointsToFollow.clear();
                    this.currentWaypointIndex = 0;
                    this.waypointsFullyLoaded = false;
                    this.lastPlayerPos = this.mc.player.position();
                    this.startAsyncWaypointLoad();
                }

                WaypointFollower.FlightMode desiredFlightMode = this.isInNether(this.mc.level)
                    ? WaypointFollower.FlightMode.None
                    : (
                        this.isInEnd(this.mc.level)
                            ? (WaypointFollower.FlightMode)this.endFlightMode.get()
                            : (WaypointFollower.FlightMode)this.overworldFlightMode.get()
                    );
                if (this.activeFlightMode != WaypointFollower.FlightMode.None && this.activeFlightMode != desiredFlightMode
                    || this.pitch40RocketsModified && desiredFlightMode != WaypointFollower.FlightMode.Pitch40) {
                    this.stopFlightMode();
                }

                if (this.isInNether(this.mc.level)
                    && this.netherFlightMode.get() != WaypointFollower.NetherFlightMode.Baritone
                    && this.currentBaritoneTarget != null) {
                    this.stopBaritone();
                }

                boolean inSurvival = this.mc.gameMode == null || this.mc.gameMode.getPlayerMode() == GameType.SURVIVAL;
                if (!inSurvival) {
                    if (this.wasInSurvival) {
                        this.stopFlightMode();
                        this.stopBaritone();
                        this.rearmStartupFlight();
                        if ((Boolean)this.showChatMessages.get()) {
                            this.info("Left survival (queue/spectator) - paused until rejoin", new Object[0]);
                        }
                    }

                    this.wasInSurvival = false;
                } else {
                    if (!this.wasInSurvival) {
                        this.rearmStartupFlight();
                        this.lastPlayerPos = this.mc.player.position();
                        if ((Boolean)this.showChatMessages.get()) {
                            this.info("Survival detected - resuming waypoint following", new Object[0]);
                        }
                    }

                    this.wasInSurvival = true;
                    if (this.waypointsFullyLoaded) {
                        String currentWaypointWorldKey = this.getWaypointWorldKey();
                        if (!currentWaypointWorldKey.isEmpty() && !currentWaypointWorldKey.equals(this.lastWaypointWorldKey)) {
                            this.lastWaypointWorldKey = currentWaypointWorldKey;
                            if ((Boolean)this.showChatMessages.get()) {
                                this.info("Waypoint set changed, reloading waypoints...", new Object[0]);
                            }

                            this.stopBaritone();
                            this.waypointsToFollow.clear();
                            this.currentWaypointIndex = 0;
                            this.waypointsFullyLoaded = false;
                            this.startAsyncWaypointLoad();
                        } else {
                            if (this.lastPlayerPos != null) {
                                double distance = this.mc.player.position().distanceTo(this.lastPlayerPos);
                                if (distance < 100.0) {
                                    this.totalDistanceTraveled += distance;
                                }
                            }

                            this.lastPlayerPos = this.mc.player.position();
                            this.checkAndReloadWaypoints();
                            if (this.waypointsToFollow.isEmpty()) {
                                this.stopFlightMode();
                                if (this.currentBaritoneTarget != null) {
                                    this.stopBaritone();
                                }
                            } else if (!this.isPaused) {
                                this.isInNether = this.isInNether(this.mc.level);
                                this.isInEnd = this.isInEnd(this.mc.level);
                                if ((Boolean)this.autoStartFlight.get() && !this.startupRecastTriggered) {
                                    if (!this.mc.player.isFallFlying()) {
                                        this.startupDelayTicks++;
                                        if (this.startupDelayTicks >= (Integer)this.startupDelay.get()) {
                                            if (this.hasElytraEquipped()) {
                                                this.triggerStartupRecast();
                                            } else if ((Boolean)this.showChatMessages.get()) {
                                                this.error("No elytra equipped, cannot auto-start flight.", new Object[0]);
                                            }

                                            this.startupRecastTriggered = true;
                                        }

                                        return;
                                    }

                                    this.startupRecastTriggered = true;
                                    this.baritoneActivatedAfterStartup = true;
                                    if ((Boolean)this.showChatMessages.get()) {
                                        this.info("Already flying, starting navigation immediately", new Object[0]);
                                    }
                                }

                                if (this.startupRecastTriggered && !this.baritoneActivatedAfterStartup) {
                                    if (this.mc.player.isFallFlying()) {
                                        this.glidingTicksAfterStartup++;
                                        if (this.glidingTicksAfterStartup >= 2) {
                                            this.baritoneActivatedAfterStartup = true;
                                            if ((Boolean)this.showChatMessages.get()) {
                                                this.info("Flight stabilized, starting navigation", new Object[0]);
                                            }
                                        }
                                    }

                                    if (!this.baritoneActivatedAfterStartup) {
                                        return;
                                    }
                                }

                                if (this.isInNether) {
                                    this.handleNetherPathfinding();
                                } else if (this.isInEnd) {
                                    this.handleEndPathfinding();
                                } else {
                                    this.handleOverworldPathfinding();
                                }

                                if ((Boolean)this.showStatistics.get() && !this.waypointsToFollow.isEmpty()) {
                                    StringBuilder stats = new StringBuilder();
                                    stats.append(Lang.f("%s waypoints", this.waypointsToFollow.size()));
                                    if (this.waypointsCompletedThisSession > 0) {
                                        stats.append(Lang.f(" | %d done", this.waypointsCompletedThisSession));
                                    }

                                    stats.append(Lang.f(" | %.0f blocks traveled", this.totalDistanceTraveled));
                                    this.mc.player.sendOverlayMessage(Component.literal(stats.toString()));
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private boolean hasElytraEquipped() {
        return this.mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem() == Items.ELYTRA;
    }

    private boolean isTextFieldFocusedInXaeroMap() {
        if (this.mc.gui.screen() == null) {
            return false;
        } else if (!this.mc.gui.screen().getClass().getName().equals("xaero.map.gui.GuiMap")) {
            return false;
        } else {
            GuiEventListener focused = this.mc.gui.screen().getFocused();
            return focused instanceof EditBox ? true : focused != null && focused.getClass().getName().contains("TextField");
        }
    }

    private boolean isTypingInTextField() {
        if (this.mc.gui.screen() == null) {
            return false;
        } else if (this.mc.gui.screen() instanceof ChatScreen) {
            return true;
        } else {
            GuiEventListener focused = this.mc.gui.screen().getFocused();
            return focused instanceof EditBox ? true : focused != null && focused.getClass().getName().contains("TextField");
        }
    }

    private void triggerStartupRecast() {
        if (this.elytraRecast == null) {
            if ((Boolean)this.showChatMessages.get()) {
                this.error("ElytraRecast module not found for startup.", new Object[0]);
            }
        } else if (!this.elytraRecast.isActive()) {
            if ((Boolean)this.showChatMessages.get()) {
                this.info("Starting flight via ElytraRecast...", new Object[0]);
            }

            this.elytraRecast.toggle();
        }
    }

    private void handleNetherPathfinding() {
        WaypointFollower.NetherFlightMode mode = (WaypointFollower.NetherFlightMode)this.netherFlightMode.get();
        if (mode == WaypointFollower.NetherFlightMode.Baritone) {
            this.handleNetherBaritonePathfinding();
        } else {
            this.handleNetherManualPathfinding();
        }
    }

    private void handleNetherBaritonePathfinding() {
        if (!this.waypointsToFollow.isEmpty()) {
            if (!BaritoneHelper.hasElytraProcess()) {
                if ((Boolean)this.showChatMessages.get()) {
                    this.error("Baritone with elytra support required for nether elytra pathfinding", new Object[0]);
                }
            } else {
                BlockPos nextWaypoint = this.getNextWaypoint();
                if (nextWaypoint != null) {
                    try {
                        IBaritone baritoneInstance = BaritoneAPI.getProvider().getPrimaryBaritone();
                        BaritoneAPI.getSettings().elytraTermsAccepted.value = true;
                        if (!baritoneInstance.getElytraProcess().isLoaded()) {
                            if ((Boolean)this.showChatMessages.get()) {
                                this.error("Baritone elytra process not loaded - native library missing?", new Object[0]);
                            }

                            return;
                        }

                        int goalX = this.toPlayerDimensionCoord(nextWaypoint.getX());
                        int goalZ = this.toPlayerDimensionCoord(nextWaypoint.getZ());
                        Object currentDest = baritoneInstance.getElytraProcess().currentDestination();
                        boolean needsNewGoal = this.currentBaritoneTarget == null || !this.currentBaritoneTarget.equals(nextWaypoint) || currentDest == null;
                        if (needsNewGoal) {
                            this.currentBaritoneTarget = nextWaypoint;
                            GoalXZ goal = new GoalXZ(goalX, goalZ);
                            baritoneInstance.getElytraProcess().pathTo(goal);
                            if ((Boolean)this.showChatMessages.get()) {
                                this.info("Set Baritone elytra goal to: %s, %s", new Object[]{goalX, goalZ});
                            }
                        }
                    } catch (Exception var20) {
                        if ((Boolean)this.showChatMessages.get()) {
                            this.error("Baritone not available for nether pathfinding: %s", new Object[]{var20.getMessage()});
                        }

                        return;
                    }

                    Vec3 playerPos = this.mc.player.position();
                    int checkX = this.toPlayerDimensionCoord(nextWaypoint.getX());
                    int checkZ = this.toPlayerDimensionCoord(nextWaypoint.getZ());
                    double deltaX = checkX - playerPos.x;
                    double deltaZ = checkZ - playerPos.z;
                    double horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
                    double effectiveReachDistance = (Double)this.reachDistance.get() * (Double)this.netherReachMultiplier.get();
                    if (horizontalDistance <= effectiveReachDistance) {
                        this.removeCurrentWaypoint(nextWaypoint);
                        this.currentBaritoneTarget = null;
                        if (!this.waypointsToFollow.isEmpty()) {
                            BlockPos newTarget = this.getNextWaypoint();
                            if (newTarget != null) {
                                this.currentBaritoneTarget = newTarget;

                                try {
                                    int newGoalX = this.toPlayerDimensionCoord(newTarget.getX());
                                    int newGoalZ = this.toPlayerDimensionCoord(newTarget.getZ());
                                    IBaritone baritoneInstancex = BaritoneAPI.getProvider().getPrimaryBaritone();
                                    GoalXZ goal = new GoalXZ(newGoalX, newGoalZ);
                                    baritoneInstancex.getElytraProcess().pathTo(goal);
                                    if ((Boolean)this.showChatMessages.get()) {
                                        this.info("Set next Baritone elytra goal to: %s, %s", new Object[]{newGoalX, newGoalZ});
                                    }
                                } catch (Exception var19) {
                                    if ((Boolean)this.showChatMessages.get()) {
                                        this.error("Failed to set next Baritone goal: %s", new Object[]{var19.getMessage()});
                                    }

                                    this.currentBaritoneTarget = null;
                                }
                            }
                        } else {
                            try {
                                IBaritone baritoneInstancex = BaritoneAPI.getProvider().getPrimaryBaritone();
                                boolean canceled = baritoneInstancex.getPathingBehavior().cancelEverything();
                                if (!canceled && baritoneInstancex.getElytraProcess().isActive()) {
                                    baritoneInstancex.getPathingBehavior().forceCancel();
                                }

                                baritoneInstancex.getInputOverrideHandler().clearAllKeys();
                                if ((Boolean)this.showChatMessages.get()) {
                                    this.info("All waypoints reached, stopping Baritone", new Object[0]);
                                }

                                this.playCompletionSound();
                            } catch (Exception var18) {
                                if ((Boolean)this.showChatMessages.get()) {
                                    this.error("Failed to stop Baritone: %s", new Object[]{var18.getMessage()});
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private void handleNetherManualPathfinding() {
        if (!this.waypointsToFollow.isEmpty()) {
            BlockPos nextWaypoint = this.getNextWaypoint();
            if (nextWaypoint != null) {
                Vec3 playerPos = this.mc.player.position();
                int targetX = this.toPlayerDimensionCoord(nextWaypoint.getX());
                int targetZ = this.toPlayerDimensionCoord(nextWaypoint.getZ());
                Vec3 scaledTarget = new Vec3(targetX, nextWaypoint.getY(), targetZ);
                this.rotateYawTowards(scaledTarget, ((Double)this.rotationSpeed.get()).floatValue());
                double deltaX = targetX - playerPos.x;
                double deltaZ = targetZ - playerPos.z;
                double horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
                double effectiveReachDistance = (Double)this.reachDistance.get() * (Double)this.netherReachMultiplier.get();
                if (horizontalDistance < effectiveReachDistance) {
                    this.removeCurrentWaypoint(nextWaypoint);
                    if (this.waypointsToFollow.isEmpty()) {
                        if ((Boolean)this.showChatMessages.get()) {
                            this.info("All waypoints reached", new Object[0]);
                        }

                        this.playCompletionSound();
                    }
                }
            }
        }
    }

    private void handleOverworldPathfinding() {
        WaypointFollower.FlightMode mode = (WaypointFollower.FlightMode)this.overworldFlightMode.get();
        this.handleDimensionPathfinding(mode);
    }

    private void handleEndPathfinding() {
        WaypointFollower.FlightMode mode = (WaypointFollower.FlightMode)this.endFlightMode.get();
        this.handleDimensionPathfinding(mode);
    }

    private void handleDimensionPathfinding(WaypointFollower.FlightMode mode) {
        if (!this.waypointsToFollow.isEmpty()) {
            BlockPos nextWaypoint = this.getNextWaypoint();
            if (nextWaypoint != null) {
                switch (mode) {
                    case RocketFly:
                        this.handleRocketFlyPathfinding(nextWaypoint);
                        break;
                    case Pitch40:
                        this.handlePitch40Pathfinding(nextWaypoint);
                        break;
                    case TridentFly:
                        this.handleTridentFlyPathfinding(nextWaypoint);
                        break;
                    case None:
                        this.handleManualPathfinding(nextWaypoint);
                }
            }
        }
    }

    private void handleRocketFlyPathfinding(BlockPos nextWaypoint) {
        if (this.rocketFly == null) {
            if ((Boolean)this.showChatMessages.get()) {
                this.error("RocketFly module not found.", new Object[0]);
            }
        } else {
            if (!this.rocketFly.isActive()) {
                if (!this.hasElytraEquipped()) {
                    return;
                }

                if (this.startFlightMode(WaypointFollower.FlightMode.RocketFly) && (Boolean)this.showChatMessages.get()) {
                    this.info("Started RocketFly for pathfinding", new Object[0]);
                }
            }

            Vec3 targetPos = this.getAdjustedWaypointPos(nextWaypoint);
            this.rotateYawTowards(targetPos, ((Double)this.rotationSpeed.get()).floatValue());
            double horizontalDistance = this.getHorizontalDistance(this.mc.player.position(), targetPos);
            if (horizontalDistance < (Double)this.reachDistance.get()) {
                this.removeCurrentWaypoint(nextWaypoint);
                if (this.waypointsToFollow.isEmpty()) {
                    this.stopFlightMode();
                    if ((Boolean)this.showChatMessages.get()) {
                        this.info("All waypoints reached", new Object[0]);
                    }

                    this.playCompletionSound();
                }
            }
        }
    }

    private void handleTridentFlyPathfinding(BlockPos nextWaypoint) {
        if (this.tridentFly == null) {
            if ((Boolean)this.showChatMessages.get()) {
                this.error("TridentFly module not found.", new Object[0]);
            }
        } else {
            if (!this.tridentFly.isActive()) {
                if (!this.hasElytraEquipped()) {
                    return;
                }

                if (this.startFlightMode(WaypointFollower.FlightMode.TridentFly) && (Boolean)this.showChatMessages.get()) {
                    this.info("Started TridentFly for pathfinding", new Object[0]);
                }
            } else if (this.activeFlightMode != WaypointFollower.FlightMode.TridentFly) {
                // Already on, started by hand: adopt it and hand it the travel overrides too, but leave
                // turning it off to the player.
                this.tridentFly.startTravel();
                this.ownsTridentFly = false;
                this.activeFlightMode = WaypointFollower.FlightMode.TridentFly;
            }

            Vec3 targetPos = this.getAdjustedWaypointPos(nextWaypoint);
            this.rotateYawTowards(targetPos, ((Double)this.rotationSpeed.get()).floatValue());
            double horizontalDistance = this.getHorizontalDistance(this.mc.player.position(), targetPos);
            if (horizontalDistance < (Double)this.reachDistance.get()) {
                this.removeCurrentWaypoint(nextWaypoint);
                if (this.waypointsToFollow.isEmpty()) {
                    this.stopFlightMode();
                    if ((Boolean)this.showChatMessages.get()) {
                        this.info("All waypoints reached", new Object[0]);
                    }

                    this.playCompletionSound();
                }
            }
        }
    }

    private void handlePitch40Pathfinding(BlockPos nextWaypoint) {
        if (this.pitch40Util == null) {
            if ((Boolean)this.showChatMessages.get()) {
                this.error("Pitch40 module not found.", new Object[0]);
            }
        } else {
            if (!this.pitch40Util.isActive()) {
                if (!this.hasElytraEquipped()) {
                    return;
                }

                if (this.startFlightMode(WaypointFollower.FlightMode.Pitch40) && (Boolean)this.showChatMessages.get()) {
                    this.info("Started Pitch40 for pathfinding", new Object[0]);
                }
            }

            if (this.pitch40Util.rockets.get() == Pitch40.Rockets.Off) {
                this.pitch40Util.rockets.set(Pitch40.Rockets.Keep);
                this.pitch40RocketsModified = true;
            }

            Vec3 targetPos = this.getAdjustedWaypointPos(nextWaypoint);
            this.rotateYawTowards(targetPos, ((Double)this.rotationSpeed.get()).floatValue());
            if (this.mc.player.getXRot() < -35.0F && this.mc.player.getDeltaMovement().y < -0.05) {
                this.rocketRequested = true;
            }

            double horizontalDistance = this.getHorizontalDistance(this.mc.player.position(), targetPos);
            if (horizontalDistance < (Double)this.reachDistance.get()) {
                this.removeCurrentWaypoint(nextWaypoint);
                if (this.waypointsToFollow.isEmpty()) {
                    this.stopFlightMode();
                    if ((Boolean)this.showChatMessages.get()) {
                        this.info("All waypoints reached", new Object[0]);
                    }

                    this.playCompletionSound();
                }
            }
        }
    }

    private void handleManualPathfinding(BlockPos nextWaypoint) {
        Vec3 targetPos = this.getAdjustedWaypointPos(nextWaypoint);
        this.rotateYawTowards(targetPos, ((Double)this.rotationSpeed.get()).floatValue());
        double horizontalDistance = this.getHorizontalDistance(this.mc.player.position(), targetPos);
        if (horizontalDistance < (Double)this.reachDistance.get()) {
            this.removeCurrentWaypoint(nextWaypoint);
            if (this.waypointsToFollow.isEmpty()) {
                if ((Boolean)this.showChatMessages.get()) {
                    this.info("All waypoints reached", new Object[0]);
                }

                this.playCompletionSound();
            }
        }
    }

    private void playCompletionSound() {
        if ((Boolean)this.completionSound.get() && this.mc.player != null) {
            this.mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 1.0F, 1.0F);
        }

        this.handleCompletionAction();
    }

    private void handleCompletionAction() {
        WaypointFollower.CompletionAction action = (WaypointFollower.CompletionAction)this.completionAction.get();
        if (action != WaypointFollower.CompletionAction.None) {
            if (this.isActive()) {
                this.toggle();
            }

            switch (action) {
                case AutoLog:
                    if ((Boolean)this.showChatMessages.get()) {
                        this.info("Out of waypoints, auto-logging.", new Object[0]);
                    }

                    LogUtil.warn("Out of waypoints, logging out.", "WaypointFollower");
                    Utils.illegalDisconnect(true, (Utils.IllegalDisconnectMethod)BepConfig.illegalDisconnectMethodSetting.get());
                    break;
                case AreaLoader:
                    this.enableModule(Modules.get().get(AreaLoader.class), "AreaLoader");
                    break;
                case TrailFollower:
                    this.enableModule(Modules.get().get(TrailFollower.class), "TrailFollower");
            }
        }
    }

    private void enableModule(Module target, String label) {
        if (target == null) {
            if ((Boolean)this.showChatMessages.get()) {
                this.error("Out of waypoints, but %s was not found.", new Object[]{label});
            }
        } else {
            if (!target.isActive()) {
                target.toggle();
            }

            if ((Boolean)this.showChatMessages.get()) {
                this.info("Out of waypoints, enabled %s.", new Object[]{label});
            }
        }
    }

    public String getInfoString() {
        if (this.waypointsToFollow.isEmpty()) {
            return Lang.tr("No waypoints");
        } else {
            StringBuilder info = new StringBuilder();
            if (this.isPaused) {
                info.append(Lang.tr("[PAUSED] "));
            }

            info.append(Lang.f("%s waypoints", this.waypointsToFollow.size()));
            String modeInfo = "";
            if (this.isInNether) {
                modeInfo = " [" + Lang.value(this.netherFlightMode.get()) + "]";
            } else if (this.isInEnd) {
                modeInfo = " [" + Lang.value(this.endFlightMode.get()) + "]";
            } else {
                modeInfo = " [" + Lang.value(this.overworldFlightMode.get()) + "]";
            }

            info.append(modeInfo);
            BlockPos next = this.getNextWaypoint();
            if (next != null && this.mc.player != null) {
                double dist = this.getHorizontalDistance(this.mc.player.position(), this.getAdjustedWaypointPos(next));
                info.append(Lang.f(" - %.0fm", dist));
            }

            if ((Boolean)this.showStatistics.get() && this.waypointsCompletedThisSession > 0) {
                info.append(Lang.f(" | %d completed", this.waypointsCompletedThisSession));
            }

            return info.toString();
        }
    }

    public static enum CompletionAction {
        None("None"),
        AutoLog("Auto Log"),
        AreaLoader("AreaLoader"),
        TrailFollower("TrailFollower");

        private final String name;

        private CompletionAction(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return this.name;
        }
    }

    public static enum FlightMode {
        RocketFly("RocketFly"),
        Pitch40("Pitch40"),
        TridentFly("TridentFly"),
        None("None");

        private final String name;

        private FlightMode(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return this.name;
        }
    }

    public static enum FollowMode {
        Closest("Closest"),
        Numerical("Numerical");

        private final String name;

        private FollowMode(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return this.name;
        }
    }

    public static enum NetherFlightMode {
        Baritone("Baritone"),
        None("None");

        private final String name;

        private NetherFlightMode(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return this.name;
        }
    }
}
