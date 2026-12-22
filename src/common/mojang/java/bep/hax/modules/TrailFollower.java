package bep.hax.modules;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.pathing.goals.GoalXZ;
import bep.hax.Bep;
import bep.hax.config.BepConfig;
import bep.hax.config.BepSettings;
import bep.hax.util.BaritoneHelper;
import bep.hax.util.LogUtil;
import bep.hax.util.Utils;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Arrays;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import xaeroplus.XaeroPlus;
import xaeroplus.event.ChunkDataEvent;
import xaeroplus.module.ModuleManager;
import xaeroplus.module.impl.OldChunks;
import xaeroplus.module.impl.PaletteNewChunks;

public class TrailFollower extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    public final Setting<Integer> chunksBeforeStarting = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("chunks-before-starting"))
                        .description("Useful for afking looking for a trail. The amount of chunks before it gets detected as a trail."))
                    .defaultValue(10))
                .sliderRange(1, 50)
                .build()
        );
    public final Setting<Integer> chunkConsiderationWindow = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("chunk-timeframe"))
                        .description("The amount of time in seconds that the chunks must be found in before starting."))
                    .defaultValue(5))
                .sliderRange(1, 20)
                .build()
        );
    public final Setting<TrailFollower.TrailEndBehavior> trailEndBehavior = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("trail-end-behavior"))
                        .description("What to do when the trail ends."))
                    .defaultValue(TrailFollower.TrailEndBehavior.DISABLE))
                .build()
        );
    public final Setting<Double> trailEndYaw = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("trail-end-yaw"))
                        .description("The direction to go after the trail is abandoned."))
                    .defaultValue(0.0)
                    .sliderRange(0.0, 359.9)
                    .visible(() -> this.trailEndBehavior.get() == TrailFollower.TrailEndBehavior.FLY_TOWARDS_YAW))
                .build()
        );
    public final Setting<TrailFollower.OverworldFlightMode> overworldFlightMode = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("overworld-flight-mode"))
                        .description("How TrailFollower flies in the Overworld. TRIDENT uses TridentFly. OTHER enables nothing and only turns your yaw towards the trail."))
                    .defaultValue(TrailFollower.OverworldFlightMode.PITCH40))
                .build()
        );
    public final Setting<TrailFollower.NetherPathMode> netherPathMode = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("nether-path-mode"))
                        .description(
                            "How TrailFollower paths with Baritone in the Nether. AVERAGE paths far along the route heading, OTHER paths to the end of the planned route."
                        ))
                    .defaultValue(TrailFollower.NetherPathMode.AVERAGE))
                .build()
        );
    public final Setting<Boolean> pitch40Firework = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("auto-firework"))
                            .description(
                                "Raise Pitch40's Rockets mode from Off to Keep while the trail is followed, so a rocket holds the corridor through turns, and put it back afterwards."
                            ))
                        .defaultValue(true))
                    .visible(() -> this.overworldFlightMode.get() == TrailFollower.OverworldFlightMode.PITCH40))
                .build()
        );
    public final Setting<Double> rotateScaling = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("rotate-scaling"))
                    .description("Scaling of how fast the yaw changes. 1 = instant, 0 = doesn't change"))
                .defaultValue(0.15)
                .sliderRange(0.0, 1.0)
                .build()
        );
    public final Setting<Boolean> oppositeDimension = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("opposite-dimension"))
                        .description("Follow trails from the opposite dimension. Requires that dimension already loaded in XaeroPlus."))
                    .defaultValue(false))
                .build()
        );
    public final Setting<Boolean> autoElytra = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("auto-start-baritone-elytra"))
                        .description("Starts baritone elytra for you."))
                    .defaultValue(true))
                .build()
        );
    private final SettingGroup sgAdvanced = this.settings.createGroup("Advanced", false);
    public final Setting<Double> pathDistance = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("path-distance"))
                    .description("Distance ahead in your facing direction to add trail positions. Ignored when following the Overworld from the Nether."))
                .defaultValue(500.0)
                .sliderRange(100.0, 2000.0)
                .build()
        );
    public final Setting<TrailFollower.FollowMode> flightMethod = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("flight-method"))
                        .description("How the goals are used. Leave on AUTO unless you want yaw lock in the Nether, for example."))
                    .defaultValue(TrailFollower.FollowMode.AUTO))
                .build()
        );
    public final Setting<Double> forwardConeAngle = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("forward-cone-angle"))
                    .description(
                        "During initial detection, only count trail chunks within this angle of where you faced when enabling. 90 = ahead only, 180 = all around."
                    ))
                .defaultValue(120.0)
                .min(45.0)
                .sliderMax(180.0)
                .build()
        );
    public final Setting<Integer> lookahead = this.sgAdvanced
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("lookahead"))
                        .description("How many chunks ahead along the route to aim at. Lower follows tight bends closer but weaves more, higher cuts corners."))
                    .defaultValue(4))
                .min(2)
                .sliderRange(2, 12)
                .build()
        );
    public final Setting<Integer> maxGap = this.sgAdvanced
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("max-gap"))
                        .description(
                            "How many never-loaded chunks the route may cross in a row to reach trail chunks beyond them. 0 only ever flies over trail chunks."
                        ))
                    .defaultValue(3))
                .min(0)
                .sliderRange(0, 8)
                .build()
        );
    public final Setting<Double> lateralPenalty = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("lateral-penalty"))
                    .description(
                        "How much a sideways route target counts against it per chunk of offset. Lower turns into side branches more readily, higher holds the heading."
                    ))
                .defaultValue(0.5)
                .min(0.0)
                .sliderRange(0.0, 2.0)
                .build()
        );
    public final Setting<TrailFollower.DirectionWeighting> directionWeighting = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("direction-weighting"))
                        .description(
                            "Which branch to prefer at a trail split. LEFT favours targets left of your heading, RIGHT to the right, NONE takes the straightest."
                        ))
                    .defaultValue(TrailFollower.DirectionWeighting.NONE))
                .build()
        );
    public final Setting<Integer> directionWeightingMultiplier = this.sgAdvanced
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("direction-weighting-multiplier"))
                            .description("How strongly the preferred side is favoured. 2 cancels the lateral penalty on that side, higher pulls toward it."))
                        .defaultValue(2))
                    .min(2)
                    .sliderMax(10)
                    .visible(() -> this.directionWeighting.get() != TrailFollower.DirectionWeighting.NONE))
                .build()
        );
    public final Setting<Boolean> only112 = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("follow-only-1.12"))
                        .description("Will only follow 1.12 chunks and will ignore other ones."))
                    .defaultValue(false))
                .build()
        );
    public final Setting<Double> chunkFoundTimeout = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("chunk-found-timeout"))
                    .description("Milliseconds without a route ahead before weaving side to side to let the world load. Raise on laggy servers."))
                .defaultValue(8000.0)
                .min(1000.0)
                .sliderMax(20000.0)
                .build()
        );
    public final Setting<TrailFollower.SearchBehavior> searchBehavior = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("search-behavior"))
                        .description(
                            "When no route ahead is known: SWEEP weaves around the heading, CIRCLE spins in place, STRAIGHT holds the heading. Baritone mode treats CIRCLE as STRAIGHT."
                        ))
                    .defaultValue(TrailFollower.SearchBehavior.SWEEP))
                .build()
        );
    public final Setting<Double> sweepAngle = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("sweep-angle"))
                        .description("Starting sweep amplitude off the heading. Widens up to 90 degrees the longer no route appears."))
                    .defaultValue(35.0)
                    .min(10.0)
                    .sliderMax(90.0)
                    .visible(() -> this.searchBehavior.get() == TrailFollower.SearchBehavior.SWEEP))
                .build()
        );
    public final Setting<Double> circlingDegPerTick = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("Circling-degrees-per-tick"))
                    .description("The amount of degrees to change per tick while searching (circle spin rate / sweep speed)."))
                .defaultValue(2.0)
                .min(1.0)
                .sliderMax(20.0)
                .build()
        );
    public final Setting<Double> trailTimeout = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("trail-timeout"))
                    .description("The amount of MS without a chunk found to stop following the trail."))
                .defaultValue(30000.0)
                .min(10000.0)
                .sliderMax(180000.0)
                .build()
        );
    public final Setting<Double> maxTrailDeviation = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("max-trail-deviation"))
                    .description("Route targets more than this many degrees off your actual travel direction are ignored, so a dead end cannot turn you back."))
                .defaultValue(110.0)
                .min(1.0)
                .sliderMax(180.0)
                .build()
        );
    public final Setting<Double> maxTurnRate = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("max-turn-rate"))
                    .description("Maximum degrees per second the committed heading can change, so a burst of sideways chunks cannot whip it around."))
                .defaultValue(45.0)
                .min(5.0)
                .sliderMax(180.0)
                .build()
        );
    public final Setting<Boolean> discordWebhook = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("discord-webhook"))
                        .description("Post progress updates to the webhook configured in the BepHax tab."))
                    .defaultValue(false))
                .build()
        );
    public final Setting<Integer> baritoneUpdateTicks = this.sgAdvanced
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("baritone-path-update-ticks"))
                        .description("The amount of ticks between updates to the baritone goal. Low values may cause high instability."))
                    .defaultValue(100))
                .sliderRange(20, 600)
                .build()
        );
    private static final byte UNKNOWN = 0;
    private static final byte TRAIL = 1;
    private static final byte WALL = 2;
    private static final int MAX_HORIZON = 40;
    private static final int MAX_WIDTH = 81;
    private static final int SEED_RADIUS = 48;
    private static final int PRUNE_RADIUS = 160;
    private static final int PRUNE_SIZE = 60000;
    private static final int PLAN_INTERVAL = 2;
    private static final double WALL_COST = 8.0;
    private static final double DETOUR_PENALTY = 0.35;
    private static final double GOAL_HYSTERESIS = 1.0;
    private static final double BEHIND_LIMIT = -2.0;
    private static final int TRACK_SIZE = 64;
    private static final double AXIS_SPAN = 20.0;
    private static final double SQRT2 = Math.sqrt(2.0);
    private static final int[] DX = new int[]{1, -1, 0, 0, 1, 1, -1, -1};
    private static final int[] DZ = new int[]{0, 0, 1, -1, 1, -1, 1, -1};
    private Pitch40.Rockets oldRockets;
    private boolean toggledPitch40;
    private boolean toggledRocketFly;
    private boolean toggledTridentFly;
    private boolean travelingTridentFly;
    private boolean changedRockets;
    private boolean chunkListenerRegistered;
    private boolean warnedElytraUnavailable;
    private ResourceKey<Level> lastDimension;
    private TrailFollower.FollowMode followMode;
    private boolean followingTrail = false;
    private final ArrayDeque<Long> possibleTrail = new ArrayDeque<>();
    private long lastFoundTrailTime;
    private long lastGoalTime;
    private boolean started = false;
    private double initialYaw = 0.0;
    private PaletteNewChunks paletteModule;
    private OldChunks oldChunksModule;
    private int viewSeenCurrent;
    private int viewSeenPrevious;
    private int viewSeenLast;
    private int viewBucketTicks;
    private final Long2ByteOpenHashMap grid = new Long2ByteOpenHashMap();
    private final byte[] winType = new byte[6561];
    private final byte[] winWallDist = new byte[6561];
    private final byte[] winRun = new byte[6561];
    private final boolean[] winDone = new boolean[6561];
    private final double[] winCost = new double[6561];
    private final int[] winPrev = new int[6561];
    private final int[] queue = new int[13122];
    private final int[] routeIdx = new int[6561];
    private final double[] routeX = new double[6561];
    private final double[] routeZ = new double[6561];
    private int routeLen;
    private final double[] trackX = new double[64];
    private final double[] trackZ = new double[64];
    private int trackLen;
    private int trackHead;
    private double[] heapKey = new double[1024];
    private int[] heapVal = new int[1024];
    private int heapSize;
    private boolean hasRoute;
    private long goalKey;
    private double goalX;
    private double goalZ;
    private double aimX;
    private double aimZ;
    private int planTicks;
    private double targetYaw;
    private double desiredYaw;
    private double committedYaw;
    private double searchPhase;
    private boolean wasSearching;
    private int baritoneSetGoalTicks = 0;

    public TrailFollower() {
        super(Bep.HUNT_CATEGORY, "TrailFollower", "Automatically follows trails in all dimensions.");
    }

    void resetTrail() {
        this.baritoneSetGoalTicks = 0;
        this.followingTrail = false;
        this.possibleTrail.clear();
        this.wasSearching = false;
        this.searchPhase = 0.0;
        this.hasRoute = false;
        this.routeLen = 0;
        this.planTicks = 0;
    }

    private void forgetEverything() {
        this.resetTrail();
        this.grid.clear();
        this.trackLen = 0;
        this.trackHead = 0;
        this.viewSeenCurrent = 0;
        this.viewSeenPrevious = 0;
        this.viewSeenLast = 0;
        this.viewBucketTicks = 0;
        this.committedYaw = 0.0;
        this.desiredYaw = 0.0;
        this.targetYaw = 0.0;
        this.goalKey = 0L;
    }

    public void onActivate() {
        this.forgetEverything();
        if (!this.chunkListenerRegistered) {
            this.chunkListenerRegistered = true;
            XaeroPlus.EVENT_BUS.register(this);
        }

        if (this.started) {
            if (this.mc.player != null && this.mc.level != null) {
                ResourceKey<Level> currentDimension = this.mc.level.dimension();
                if ((Boolean)this.oppositeDimension.get()) {
                    if (currentDimension.equals(Level.END)) {
                        this.info("There is no opposite dimension to the end. Disabling TrailFollower", new Object[0]);
                        this.toggle();
                        return;
                    }

                    if (currentDimension.equals(Level.NETHER)) {
                        this.info("Following overworld trails from the nether is not supported yet, sorry. Disabling TrailFollower", new Object[0]);
                        this.toggle();
                        return;
                    }
                }

                if (this.flightMethod.get() != TrailFollower.FollowMode.AUTO) {
                    this.followMode = (TrailFollower.FollowMode)this.flightMethod.get();
                } else if (!currentDimension.equals(Level.NETHER)) {
                    this.followMode = TrailFollower.FollowMode.YAWLOCK;
                    this.info("You are in the overworld or end, basic yaw mode will be used.", new Object[0]);
                } else {
                    try {
                        Class.forName("baritone.api.BaritoneAPI");
                        this.followMode = TrailFollower.FollowMode.BARITONE;
                        this.info("You are in the nether, baritone mode will be used.", new Object[0]);
                    } catch (ClassNotFoundException var3) {
                        this.info("Baritone is required to trail follow in the nether. Disabling TrailFollower", new Object[0]);
                        this.toggle();
                        return;
                    }
                }

                this.lastDimension = currentDimension;
                this.warnedElytraUnavailable = false;
                this.ensureXaeroModulesEnabled();
                if (this.followMode == TrailFollower.FollowMode.YAWLOCK && !currentDimension.equals(Level.NETHER)) {
                    if (this.overworldFlightMode.get() == TrailFollower.OverworldFlightMode.PITCH40) {
                        Pitch40 pitch40 = (Pitch40)Modules.get().get(Pitch40.class);
                        if ((Boolean)this.pitch40Firework.get() && pitch40.rockets.get() == Pitch40.Rockets.Off) {
                            this.info(
                                "Pitch40 rockets set to Keep - a rocket on the next climb whenever a top comes up short holds the corridor through the trail's turns; see height-tolerance under Pitch40.",
                                new Object[0]
                            );
                            this.oldRockets = (Pitch40.Rockets)pitch40.rockets.get();
                            pitch40.rockets.set(Pitch40.Rockets.Keep);
                            this.changedRockets = true;
                        }

                        if (!pitch40.isActive()) {
                            pitch40.toggle();
                            this.toggledPitch40 = true;
                        }
                    } else if (this.overworldFlightMode.get() == TrailFollower.OverworldFlightMode.ROCKETS) {
                        RocketFly rocketFly = (RocketFly)Modules.get().get(RocketFly.class);
                        if (!rocketFly.isActive()) {
                            rocketFly.toggle();
                            this.toggledRocketFly = true;
                        }
                    } else if (this.overworldFlightMode.get() == TrailFollower.OverworldFlightMode.TRIDENT) {
                        TridentFly tridentFly = (TridentFly)Modules.get().get(TridentFly.class);
                        if (tridentFly != null) {
                            if (!tridentFly.isActive()) {
                                tridentFly.toggle();
                                this.toggledTridentFly = true;
                            }

                            tridentFly.startTravel();
                            this.travelingTridentFly = true;
                        }
                    }
                }

                this.initialYaw = this.getActualYaw(this.mc.player.getYRot());
                this.targetYaw = this.initialYaw;
                this.desiredYaw = this.initialYaw;
                this.committedYaw = this.initialYaw;
                this.seedGrid();
                if (this.countTrailAhead() > (Integer)this.chunksBeforeStarting.get()) {
                    this.startFollowing(System.currentTimeMillis());
                }
            } else {
                this.toggle();
            }
        }
    }

    public void onDeactivate() {
        this.started = false;
        if (this.chunkListenerRegistered) {
            this.chunkListenerRegistered = false;
            XaeroPlus.EVENT_BUS.unregister(this);
        }

        if (this.followMode == TrailFollower.FollowMode.BARITONE) {
            this.stopBaritone();
        }

        this.restoreFlightModules();
        this.followMode = null;
        this.lastDimension = null;
        this.forgetEverything();
    }

    private void ensureXaeroModulesEnabled() {
        this.paletteModule = (PaletteNewChunks)ModuleManager.getModule(PaletteNewChunks.class);
        this.oldChunksModule = (OldChunks)ModuleManager.getModule(OldChunks.class);
        if (this.paletteModule != null && !this.paletteModule.isEnabled()) {
            this.paletteModule.setEnabled(true);
            this.info("Enabled XaeroPlus NewChunks, trail detection needs its chunk highlights.", new Object[0]);
        }

        if ((Boolean)this.only112.get() && this.oldChunksModule != null && !this.oldChunksModule.isEnabled()) {
            this.oldChunksModule.setEnabled(true);
            this.info("Enabled XaeroPlus OldChunks, follow-only-1.12 needs its chunk highlights.", new Object[0]);
        }
    }

    private void restoreFlightModules() {
        if (this.travelingTridentFly) {
            this.travelingTridentFly = false;
            TridentFly tridentFly = (TridentFly)Modules.get().get(TridentFly.class);
            if (tridentFly != null) {
                tridentFly.stopTravel();
            }
        }

        if (this.toggledTridentFly) {
            this.toggledTridentFly = false;
            TridentFly tridentFly = (TridentFly)Modules.get().get(TridentFly.class);
            if (tridentFly != null && tridentFly.isActive()) {
                tridentFly.toggle();
            }
        }

        if (this.toggledRocketFly) {
            this.toggledRocketFly = false;
            RocketFly rocketFly = (RocketFly)Modules.get().get(RocketFly.class);
            if (rocketFly != null) {
                rocketFly.resetYLock();
                if (rocketFly.isActive()) {
                    rocketFly.toggle();
                }
            }
        }

        Pitch40 pitch40 = (Pitch40)Modules.get().get(Pitch40.class);
        if (pitch40 != null) {
            if (this.toggledPitch40) {
                this.toggledPitch40 = false;
                if (pitch40.isActive()) {
                    pitch40.toggle();
                }
            }

            if (this.changedRockets) {
                this.changedRockets = false;
                pitch40.rockets.set(this.oldRockets);
            }
        }
    }

    private void stopBaritone() {
        try {
            IBaritone baritoneInstance = BaritoneAPI.getProvider().getPrimaryBaritone();
            baritoneInstance.getPathingBehavior().cancelEverything();
            if (BaritoneHelper.hasElytraProcess() && baritoneInstance.getElytraProcess().isActive()) {
                baritoneInstance.getPathingBehavior().forceCancel();
            }
        } catch (Exception var2) {
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.forgetEverything();
        this.followMode = null;
        this.lastDimension = null;
        this.started = false;
    }

    private void searchForTrail() {
        if (!this.wasSearching) {
            this.wasSearching = true;
            this.searchPhase = 0.0;
            this.targetYaw = this.committedYaw;
        }

        TrailFollower.SearchBehavior behavior = (TrailFollower.SearchBehavior)this.searchBehavior.get();
        if (this.followMode == TrailFollower.FollowMode.BARITONE && behavior == TrailFollower.SearchBehavior.CIRCLE) {
            behavior = TrailFollower.SearchBehavior.STRAIGHT;
        }

        switch (behavior) {
            case SWEEP:
                this.searchPhase = this.searchPhase + (Double)this.circlingDegPerTick.get();
                double starvedMs = Math.max(0.0, System.currentTimeMillis() - this.lastGoalTime - (Double)this.chunkFoundTimeout.get());
                double growWindowMs = Math.max(1000.0, (Double)this.trailTimeout.get() - (Double)this.chunkFoundTimeout.get());
                double amplitude = (Double)this.sweepAngle.get() + (90.0 - (Double)this.sweepAngle.get()) * Math.min(1.0, starvedMs / growWindowMs);
                this.targetYaw = this.wrapYaw(this.committedYaw + amplitude * Math.sin(Math.toRadians(this.searchPhase)));
                break;
            case CIRCLE:
                this.targetYaw = this.wrapYaw(this.targetYaw + (Double)this.circlingDegPerTick.get());
                break;
            case STRAIGHT:
                this.targetYaw = this.committedYaw;
        }

        if (this.mc.player.tickCount % 100 == 0) {
            this.log(
                "Searching for trail chunks, abandoning trail in %s seconds.",
                ((Double)this.trailTimeout.get() - (System.currentTimeMillis() - this.lastFoundTrailTime)) / 1000.0
            );
        }
    }

    @EventHandler
    private void onTick(Post event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (!this.started) {
                this.started = true;
                this.onActivate();
                if (!this.isActive()) {
                    return;
                }
            }

            if (this.lastDimension != null && !this.mc.level.dimension().equals(this.lastDimension)) {
                this.log("Dimension changed, restarting trail detection.");
                if (this.followMode == TrailFollower.FollowMode.BARITONE) {
                    this.stopBaritone();
                }

                this.restoreFlightModules();
                this.forgetEverything();
                this.followMode = null;
                this.lastDimension = null;
                this.started = false;
            } else {
                long now = System.currentTimeMillis();
                if (this.followingTrail && now - this.lastFoundTrailTime > (Double)this.trailTimeout.get()) {
                    this.resetTrail();
                    this.log("Trail timed out, stopping.");
                    switch ((TrailFollower.TrailEndBehavior)this.trailEndBehavior.get()) {
                        case DISABLE:
                            this.toggle();
                            break;
                        case FLY_TOWARDS_YAW:
                            this.targetYaw = (Double)this.trailEndYaw.get();
                            this.initialYaw = (Double)this.trailEndYaw.get();
                            this.committedYaw = this.initialYaw;
                            this.desiredYaw = this.initialYaw;
                            break;
                        case DISCONNECT:
                            LogUtil.warn("Trail finished, logging out.", "TrailFollower");
                            Utils.illegalDisconnect(true, (Utils.IllegalDisconnectMethod)BepConfig.illegalDisconnectMethodSetting.get());
                    }

                    if (!this.isActive()) {
                        return;
                    }
                }

                if (this.mc.player.tickCount % 200 == 0) {
                    this.pruneGrid();
                }

                if (++this.viewBucketTicks >= 200) {
                    this.viewBucketTicks = 0;
                    if (this.viewSeenCurrent > 0) {
                        this.viewSeenLast = this.viewSeenCurrent;
                    }

                    this.viewSeenPrevious = this.viewSeenCurrent;
                    this.viewSeenCurrent = 0;
                }

                if (this.followingTrail) {
                    this.recordTrack();
                    if (++this.planTicks >= 2) {
                        this.planTicks = 0;
                        this.plan();
                    }

                    if (now - this.lastGoalTime > (Double)this.chunkFoundTimeout.get()) {
                        this.searchForTrail();
                    } else {
                        this.wasSearching = false;
                        this.committedYaw = this.approachYaw(this.committedYaw, this.desiredYaw, (Double)this.maxTurnRate.get() / 20.0);
                        this.targetYaw = this.committedYaw;
                    }
                }

                if (this.followMode != null) {
                    switch (this.followMode) {
                        case BARITONE:
                            if (this.baritoneSetGoalTicks > 0) {
                                this.baritoneSetGoalTicks--;
                            } else if (this.baritoneSetGoalTicks == 0) {
                                this.baritoneSetGoalTicks = (Integer)this.baritoneUpdateTicks.get();
                                if (this.mc.level.dimension().equals(Level.NETHER)) {
                                    Vec3 baritoneTarget;
                                    if (this.netherPathMode.get() == TrailFollower.NetherPathMode.OTHER && this.hasRoute) {
                                        baritoneTarget = new Vec3(this.goalX, this.mc.player.getY(), this.goalZ);
                                    } else {
                                        baritoneTarget = Utils.positionInDirection(
                                            this.mc.player.position(), this.targetYaw, (Double)this.pathDistance.get()
                                        );
                                    }

                                    this.setNetherGoal((int)baritoneTarget.x, (int)baritoneTarget.z);
                                } else {
                                    Vec3 targetPos = Utils.positionInDirection(
                                        this.mc.player.position(), this.targetYaw, (Double)this.pathDistance.get()
                                    );
                                    BaritoneAPI.getProvider()
                                        .getPrimaryBaritone()
                                        .getCustomGoalProcess()
                                        .setGoalAndPath(new GoalXZ((int)targetPos.x, (int)targetPos.z));
                                }
                            }
                            break;
                        case YAWLOCK:
                            this.mc
                                .player
                                .setYRot(
                                    Utils.smoothRotation(this.getActualYaw(this.mc.player.getYRot()), this.targetYaw, (Double)this.rotateScaling.get())
                                );
                    }
                }
            }
        }
    }

    private void setNetherGoal(int x, int z) {
        try {
            IBaritone baritoneInstance = BaritoneAPI.getProvider().getPrimaryBaritone();
            if ((Boolean)this.autoElytra.get() && BaritoneHelper.hasElytraProcess() && baritoneInstance.getElytraProcess().isLoaded()) {
                BaritoneAPI.getSettings().elytraTermsAccepted.value = true;
                BlockPos destination = baritoneInstance.getElytraProcess().currentDestination();
                if (destination == null || Math.hypot(destination.getX() - x, destination.getZ() - z) > 128.0) {
                    baritoneInstance.getElytraProcess().pathTo(new GoalXZ(x, z));
                }
            } else {
                if ((Boolean)this.autoElytra.get() && !this.warnedElytraUnavailable) {
                    this.warnedElytraUnavailable = true;
                    this.info("Baritone elytra process unavailable, using ground pathing.", new Object[0]);
                }

                baritoneInstance.getCustomGoalProcess().setGoalAndPath(new GoalXZ(x, z));
            }
        } catch (Exception var5) {
            if (BepSettings.debug()) {
                this.info("Failed to set baritone goal: " + var5.getMessage(), new Object[0]);
            }
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (BepSettings.debug() && this.mc.player != null) {
            Vec3 playerPos = this.mc.player.getPosition(event.tickDelta);
            Vec3 targetPos = Utils.positionInDirection(playerPos, this.targetYaw, 10.0);
            event.renderer
                .line(
                    playerPos.x,
                    playerPos.y,
                    playerPos.z,
                    targetPos.x,
                    targetPos.y,
                    targetPos.z,
                    new Color(255, 0, 0)
                );
            if (this.hasRoute) {
                for (int i = 1; i < this.routeLen; i++) {
                    event.renderer
                        .line(
                            this.routeX[i - 1],
                            playerPos.y,
                            this.routeZ[i - 1],
                            this.routeX[i],
                            playerPos.y,
                            this.routeZ[i],
                            new Color(0, 255, 0)
                        );
                }

                event.renderer
                    .line(playerPos.x, playerPos.y, playerPos.z, this.aimX, playerPos.y, this.aimZ, new Color(0, 0, 255));
            }
        }
    }

    @net.lenni0451.lambdaevents.EventHandler(
        priority = -1
    )
    public void onChunkData(ChunkDataEvent event) {
        if (this.mc.player != null && this.mc.level != null) {
            LevelChunk chunk = event.chunk();
            ChunkPos chunkPos = chunk.getPos();
            ChunkPos playerChunk = this.mc.player.chunkPosition();
            int reach = Math.max(Math.abs(chunkPos.x() - playerChunk.x()), Math.abs(chunkPos.z() - playerChunk.z()));
            if (reach > this.viewSeenCurrent) {
                this.viewSeenCurrent = reach;
            }

            byte type = this.classify(chunkPos.x(), chunkPos.z(), this.mc.level.dimension(), chunk);
            if (type != 0) {
                byte previous = this.grid.put(chunkPos.pack(), type);
                if (type == 1) {
                    long now = System.currentTimeMillis();
                    this.lastFoundTrailTime = now;
                    if (!this.followingTrail && previous != 1) {
                        Vec3 pos = net.minecraft.world.phys.Vec3.atCenterOf(chunkPos.getMiddleBlockPosition(0));
                        if (!(
                            Math.abs(Utils.angleDifference(this.bearingTo(pos.x, pos.z), this.initialYaw))
                                > (Double)this.forwardConeAngle.get()
                        )) {
                            long windowMs = ((Integer)this.chunkConsiderationWindow.get()).intValue() * 1000L;

                            while (!this.possibleTrail.isEmpty() && now - this.possibleTrail.peekFirst() > windowMs) {
                                this.possibleTrail.pollFirst();
                            }

                            this.possibleTrail.add(now);
                            if (this.possibleTrail.size() > (Integer)this.chunksBeforeStarting.get()) {
                                this.startFollowing(now);
                            }
                        }
                    }
                }
            }
        }
    }

    private void startFollowing(long now) {
        this.followingTrail = true;
        this.lastFoundTrailTime = now;
        this.lastGoalTime = now;
        this.committedYaw = this.wrapYaw(this.initialYaw);
        this.desiredYaw = this.committedYaw;
        this.targetYaw = this.committedYaw;
        this.possibleTrail.clear();
        this.wasSearching = false;
        this.searchPhase = 0.0;
        this.hasRoute = false;
        this.planTicks = 0;
        this.trackLen = 0;
        this.plan();
        if (this.hasRoute) {
            this.log("Trail found, following route toward yaw %s.", Math.round(this.desiredYaw));
        } else {
            this.log("Trail found, holding yaw %s until a route through it shows up.", Math.round(this.committedYaw));
        }
    }

    private byte classify(int chunkX, int chunkZ, ResourceKey<Level> dimension, LevelChunk loaded) {
        if (this.paletteModule == null) {
            return 0;
        } else {
            int queryX = chunkX;
            int queryZ = chunkZ;
            ResourceKey<Level> queryDimension = dimension;
            boolean canScan = true;
            if ((Boolean)this.oppositeDimension.get()) {
                canScan = false;
                if (dimension.equals(Level.OVERWORLD)) {
                    queryX = Math.floorDiv(chunkX, 8);
                    queryZ = Math.floorDiv(chunkZ, 8);
                    queryDimension = Level.NETHER;
                } else if (dimension.equals(Level.NETHER)) {
                    queryX = chunkX * 8 + 4;
                    queryZ = chunkZ * 8 + 4;
                    queryDimension = Level.OVERWORLD;
                }
            }

            boolean isNew = this.paletteModule.isNewChunk(queryX, queryZ, queryDimension);
            boolean isInverse = !isNew && this.paletteModule.isInverseNewChunk(queryX, queryZ, queryDimension);
            if (!isNew && !isInverse) {
                Method scan = TrailFollower.PaletteScan.METHOD;
                if (!canScan || loaded == null || scan == null) {
                    return 0;
                }

                try {
                    synchronized (this.paletteModule) {
                        isNew = (Boolean)scan.invoke(this.paletteModule, dimension, loaded);
                    }
                } catch (Exception var15) {
                    return 0;
                }
            }

            boolean isOld112 = this.oldChunksModule != null && this.oldChunksModule.isOldChunk(queryX, queryZ, queryDimension);
            boolean trail = !isNew && !(Boolean)this.only112.get() || isOld112;
            return (byte)(trail ? 1 : 2);
        }
    }

    private void seedGrid() {
        ResourceKey<Level> dimension = this.mc.level.dimension();
        ChunkPos playerChunk = this.mc.player.chunkPosition();
        int view = this.renderRadius();
        ClientChunkCache chunkSource = this.mc.level.getChunkSource();

        for (int dz = -48; dz <= 48; dz++) {
            for (int dx = -48; dx <= 48; dx++) {
                int chunkX = playerChunk.x() + dx;
                int chunkZ = playerChunk.z() + dz;
                LevelChunk loaded = Math.abs(dx) <= view && Math.abs(dz) <= view ? chunkSource.getChunkNow(chunkX, chunkZ) : null;
                byte type = this.classify(chunkX, chunkZ, dimension, loaded);
                if (type != 0) {
                    this.grid.put(ChunkPos.pack(chunkX, chunkZ), type);
                }
            }
        }
    }

    private int countTrailAhead() {
        ChunkPos playerChunk = this.mc.player.chunkPosition();
        int view = this.viewRadius();
        double px = this.mc.player.getX() / 16.0;
        double pz = this.mc.player.getZ() / 16.0;
        int count = 0;

        for (int dz = -view; dz <= view; dz++) {
            for (int dx = -view; dx <= view; dx++) {
                int chunkX = playerChunk.x() + dx;
                int chunkZ = playerChunk.z() + dz;
                if (this.grid.get(ChunkPos.pack(chunkX, chunkZ)) == 1) {
                    double bearing = this.yawOf(chunkX + 0.5 - px, chunkZ + 0.5 - pz);
                    if (Math.abs(Utils.angleDifference(bearing, this.initialYaw)) <= (Double)this.forwardConeAngle.get()) {
                        count++;
                    }
                }
            }
        }

        return count;
    }

    private void pruneGrid() {
        if (this.grid.size() > 60000) {
            ChunkPos playerChunk = this.mc.player.chunkPosition();
            this.grid
                .long2ByteEntrySet()
                .removeIf(
                    entry -> Math.max(
                            Math.abs(ChunkPos.getX(entry.getLongKey()) - playerChunk.x()),
                            Math.abs(ChunkPos.getZ(entry.getLongKey()) - playerChunk.z())
                        )
                        > 160
                );
        }
    }

    private int renderRadius() {
        return (this.mc.options != null ? (Integer)this.mc.options.renderDistance().get() : 12) + 1;
    }

    private int viewRadius() {
        int seen = Math.max(this.viewSeenCurrent, this.viewSeenPrevious);
        if (seen <= 0) {
            seen = this.viewSeenLast;
        }

        return seen > 0 ? Mth.clamp(seen + 1, 4, this.renderRadius()) : this.renderRadius();
    }

    private int horizon() {
        return Mth.clamp(this.viewRadius() + 5, 14, 40);
    }

    private void plan() {
        boolean hadRoute = this.hasRoute;
        long previousGoal = this.goalKey;
        this.hasRoute = false;
        this.routeLen = 0;
        if (this.mc.player != null && this.mc.level != null) {
            int h = this.horizon();
            int w = 2 * h + 1;
            int n = w * w;
            ChunkPos playerChunk = this.mc.player.chunkPosition();
            int originX = playerChunk.x() - h;
            int originZ = playerChunk.z() - h;

            for (int i = 0; i < n; i++) {
                this.winType[i] = this.grid.get(ChunkPos.pack(originX + i % w, originZ + i / w));
            }

            this.computeWallDistance(w, n);
            Arrays.fill(this.winDone, 0, n, false);
            Arrays.fill(this.winCost, 0, n, Double.POSITIVE_INFINITY);
            Arrays.fill(this.winPrev, 0, n, -1);
            Arrays.fill(this.winRun, 0, n, (byte)0);
            int start = h * w + h;
            this.winCost[start] = 0.0;
            this.heapSize = 0;
            this.heapPush(0.0, start);
            int gap = (Integer)this.maxGap.get();

            while (this.heapSize > 0) {
                int i = this.heapPop();
                if (!this.winDone[i]) {
                    this.winDone[i] = true;
                    int ix = i % w;
                    int iz = i / w;

                    for (int d = 0; d < 8; d++) {
                        int jx = ix + DX[d];
                        int jz = iz + DZ[d];
                        if (jx >= 0 && jz >= 0 && jx < w && jz < w) {
                            int j = jz * w + jx;
                            byte type = this.winType[j];
                            if (type != 0 && !this.winDone[j]) {
                                boolean diagonal = d >= 4;
                                if (!diagonal || this.winType[iz * w + jx] != 0 || this.winType[jz * w + ix] != 0) {
                                    int run;
                                    double step;
                                    if (type == 2) {
                                        run = this.winRun[i] + 1;
                                        if (run > gap) {
                                            continue;
                                        }

                                        step = 8.0;
                                    } else {
                                        run = 0;
                                        step = 1.0 + centeringPenalty(this.winWallDist[j]);
                                    }

                                    if (diagonal) {
                                        step *= SQRT2;
                                    }

                                    double cost = this.winCost[i] + step;
                                    if (cost < this.winCost[j]) {
                                        this.winCost[j] = cost;
                                        this.winPrev[j] = i;
                                        this.winRun[j] = (byte)run;
                                        this.heapPush(cost, j);
                                    }
                                }
                            }
                        }
                    }
                }
            }

            double px = this.mc.player.getX() / 16.0;
            double pz = this.mc.player.getZ() / 16.0;
            double headingX = -Math.sin(Math.toRadians(this.committedYaw));
            double headingZ = Math.cos(Math.toRadians(this.committedYaw));
            double axisYaw = this.travelAxis();
            double cone = (Double)this.maxTrailDeviation.get();
            double mu = (Double)this.lateralPenalty.get();
            TrailFollower.DirectionWeighting side = (TrailFollower.DirectionWeighting)this.directionWeighting.get();
            double sideBonus = Math.max(2, (Integer)this.directionWeightingMultiplier.get()) * mu;
            int best = -1;
            double bestValue = 0.0;
            int previousIdx = -1;
            double previousValue = 0.0;

            for (int j = 0; j < n; j++) {
                if (this.winDone[j] && this.winType[j] == 1 && j != start && this.isFrontier(j, w, originX, originZ)) {
                    int chunkX = originX + j % w;
                    int chunkZ = originZ + j / w;
                    double dx = chunkX + 0.5 - px;
                    double dz = chunkZ + 0.5 - pz;
                    if (!(Math.abs(Utils.angleDifference(this.yawOf(dx, dz), axisYaw)) > cone) && !this.besideOwnTrack(chunkX + 0.5, chunkZ + 0.5)) {
                        double along = dx * headingX + dz * headingZ;
                        if (!(along < -2.0)) {
                            double lateral = dz * headingX - dx * headingZ;
                            double distance = Math.sqrt(dx * dx + dz * dz);
                            double detour = Math.max(0.0, this.winCost[j] - distance);
                            double value = along - mu * Math.abs(lateral) - 0.35 * detour;
                            if (side == TrailFollower.DirectionWeighting.LEFT && lateral < 0.0
                                || side == TrailFollower.DirectionWeighting.RIGHT && lateral > 0.0) {
                                value += sideBonus * Math.abs(lateral);
                            }

                            if (hadRoute && ChunkPos.pack(chunkX, chunkZ) == previousGoal) {
                                previousIdx = j;
                                previousValue = value;
                            }

                            if (best < 0 || value > bestValue) {
                                best = j;
                                bestValue = value;
                            }
                        }
                    }
                }
            }

            if (best >= 0) {
                if (previousIdx >= 0 && previousValue >= bestValue - 1.0) {
                    best = previousIdx;
                }

                for (int i = best; i >= 0; i = this.winPrev[i]) {
                    this.routeIdx[this.routeLen++] = i;
                }

                int a = 0;

                for (int b = this.routeLen - 1; a < b; b--) {
                    int tmp = this.routeIdx[a];
                    this.routeIdx[a] = this.routeIdx[b];
                    this.routeIdx[b] = tmp;
                    a++;
                }

                for (int r = 0; r < this.routeLen; r++) {
                    this.routeX[r] = (originX + this.routeIdx[r] % w) * 16.0 + 8.0;
                    this.routeZ[r] = (originZ + this.routeIdx[r] / w) * 16.0 + 8.0;
                }

                double lookaheadBlocks = ((Integer)this.lookahead.get()).intValue() * 16.0;
                int aimIdx = this.routeLen - 1;

                for (int r = 0; r < this.routeLen; r++) {
                    if (Math.hypot(this.routeX[r] - this.mc.player.getX(), this.routeZ[r] - this.mc.player.getZ()) >= lookaheadBlocks) {
                        aimIdx = r;
                        break;
                    }
                }

                this.aimX = this.routeX[aimIdx];
                this.aimZ = this.routeZ[aimIdx];
                this.goalX = this.routeX[this.routeLen - 1];
                this.goalZ = this.routeZ[this.routeLen - 1];
                this.goalKey = ChunkPos.pack(originX + best % w, originZ + best / w);
                double aimDx = this.aimX - this.mc.player.getX();
                double aimDz = this.aimZ - this.mc.player.getZ();
                if (aimDx * aimDx + aimDz * aimDz >= 16.0) {
                    this.desiredYaw = this.wrapYaw(this.yawOf(aimDx, aimDz));
                }

                this.hasRoute = true;
                this.lastGoalTime = System.currentTimeMillis();
            }
        }
    }

    private void computeWallDistance(int w, int n) {
        Arrays.fill(this.winWallDist, 0, n, (byte)3);
        int head = 0;
        int tail = 0;

        for (int i = 0; i < n; i++) {
            if (this.winType[i] == 2) {
                this.winWallDist[i] = 0;
                this.queue[tail++] = i;
            }
        }

        while (head < tail) {
            int ix = this.queue[head++];
            int d = this.winWallDist[ix];
            if (d < 2) {
                int ixx = ix % w;
                int iz = ix / w;

                for (int k = 0; k < 8; k++) {
                    int jx = ixx + DX[k];
                    int jz = iz + DZ[k];
                    if (jx >= 0 && jz >= 0 && jx < w && jz < w) {
                        int j = jz * w + jx;
                        if (this.winWallDist[j] > d + 1) {
                            this.winWallDist[j] = (byte)(d + 1);
                            this.queue[tail++] = j;
                        }
                    }
                }
            }
        }
    }

    private static double centeringPenalty(int wallDistance) {
        if (wallDistance == 1) {
            return 1.5;
        } else {
            return wallDistance == 2 ? 0.5 : 0.0;
        }
    }

    private boolean isFrontier(int j, int w, int originX, int originZ) {
        int jx = j % w;
        int jz = j / w;

        for (int k = 0; k < 8; k++) {
            int nx = jx + DX[k];
            int nz = jz + DZ[k];
            byte type = nx >= 0 && nz >= 0 && nx < w && nz < w ? this.winType[nz * w + nx] : this.grid.get(ChunkPos.pack(originX + nx, originZ + nz));
            if (type == 0) {
                return true;
            }
        }

        return false;
    }

    private void recordTrack() {
        double x = this.mc.player.getX() / 16.0;
        double z = this.mc.player.getZ() / 16.0;
        if (this.trackLen > 0) {
            int last = (this.trackHead + this.trackLen - 1) % 64;
            if (Math.hypot(x - this.trackX[last], z - this.trackZ[last]) < 1.0) {
                return;
            }
        }

        if (this.trackLen == 64) {
            this.trackHead = (this.trackHead + 1) % 64;
            this.trackLen--;
        }

        int i = (this.trackHead + this.trackLen) % 64;
        this.trackX[i] = x;
        this.trackZ[i] = z;
        this.trackLen++;
    }

    private double travelAxis() {
        double px = this.mc.player.getX() / 16.0;
        double pz = this.mc.player.getZ() / 16.0;
        double length = 0.0;
        double lastX = px;
        double lastZ = pz;

        for (int k = this.trackLen - 1; k >= 0; k--) {
            int i = (this.trackHead + k) % 64;
            length += Math.hypot(lastX - this.trackX[i], lastZ - this.trackZ[i]);
            lastX = this.trackX[i];
            lastZ = this.trackZ[i];
            if (length >= 20.0) {
                break;
            }
        }

        return length < 6.0 ? this.committedYaw : this.wrapYaw(this.yawOf(px - lastX, pz - lastZ));
    }

    private boolean besideOwnTrack(double chunkX, double chunkZ) {
        double sweep = this.viewRadius() + 1;
        double oldAfter = 2.0 * this.viewRadius();
        double length = 0.0;
        double lastX = this.mc.player.getX() / 16.0;
        double lastZ = this.mc.player.getZ() / 16.0;

        for (int k = this.trackLen - 1; k >= 0; k--) {
            int i = (this.trackHead + k) % 64;
            length += Math.hypot(lastX - this.trackX[i], lastZ - this.trackZ[i]);
            lastX = this.trackX[i];
            lastZ = this.trackZ[i];
            if (!(length < oldAfter) && Math.hypot(chunkX - this.trackX[i], chunkZ - this.trackZ[i]) <= sweep) {
                return true;
            }
        }

        return false;
    }

    private void heapPush(double key, int value) {
        if (this.heapSize == this.heapKey.length) {
            this.heapKey = Arrays.copyOf(this.heapKey, this.heapSize * 2);
            this.heapVal = Arrays.copyOf(this.heapVal, this.heapSize * 2);
        }

        int i = this.heapSize++;

        while (i > 0) {
            int parent = i - 1 >> 1;
            if (this.heapKey[parent] <= key) {
                break;
            }

            this.heapKey[i] = this.heapKey[parent];
            this.heapVal[i] = this.heapVal[parent];
            i = parent;
        }

        this.heapKey[i] = key;
        this.heapVal[i] = value;
    }

    private int heapPop() {
        int top = this.heapVal[0];
        this.heapSize--;
        if (this.heapSize > 0) {
            double key = this.heapKey[this.heapSize];
            int value = this.heapVal[this.heapSize];
            int i = 0;

            while (true) {
                int left = 2 * i + 1;
                if (left >= this.heapSize) {
                    break;
                }

                int right = left + 1;
                int child = right < this.heapSize && this.heapKey[right] < this.heapKey[left] ? right : left;
                if (this.heapKey[child] >= key) {
                    break;
                }

                this.heapKey[i] = this.heapKey[child];
                this.heapVal[i] = this.heapVal[child];
                i = child;
            }

            this.heapKey[i] = key;
            this.heapVal[i] = value;
        }

        return top;
    }

    private double yawOf(double dirX, double dirZ) {
        return Math.toDegrees(Math.atan2(-dirX, dirZ));
    }

    private double bearingTo(double x, double z) {
        return this.yawOf(x - this.mc.player.getX(), z - this.mc.player.getZ());
    }

    private float getActualYaw(float yaw) {
        return (yaw % 360.0F + 360.0F) % 360.0F;
    }

    private double wrapYaw(double yaw) {
        return (yaw % 360.0 + 360.0) % 360.0;
    }

    private double approachYaw(double current, double target, double maxStep) {
        double diff = Utils.angleDifference(target, current);
        return Math.abs(diff) <= maxStep ? this.wrapYaw(target) : this.wrapYaw(current + Math.copySign(maxStep, diff));
    }

    private void log(String template, Object... args) {
        this.info(template, args);
        String message = String.format(template, args);
        String url = BepSettings.discordWebhookUrl();
        if ((Boolean)this.discordWebhook.get() && !url.isEmpty()) {
            String playerName = this.mc.player != null ? this.mc.player.getGameProfile().name() : "unknown";
            MeteorExecutor.execute(() -> Utils.sendWebhook(url, "TrailFollower", message, null, playerName));
        }
    }

    public static enum DirectionWeighting {
        LEFT,
        NONE,
        RIGHT;

        private DirectionWeighting() {
        }
    }

    public static enum FollowMode {
        AUTO,
        BARITONE,
        YAWLOCK;

        private FollowMode() {
        }
    }

    public static enum NetherPathMode {
        AVERAGE,
        OTHER;

        private NetherPathMode() {
        }
    }

    public static enum OverworldFlightMode {
        ROCKETS,
        PITCH40,
        TRIDENT,
        OTHER;

        private OverworldFlightMode() {
        }
    }

    private static final class PaletteScan {
        static final Method METHOD = resolve();

        private PaletteScan() {
        }

        private static Method resolve() {
            try {
                Method method = PaletteNewChunks.class.getDeclaredMethod("isNewChunk", ResourceKey.class, LevelChunk.class);
                method.setAccessible(true);
                return method;
            } catch (Throwable var1) {
                return null;
            }
        }
    }

    public static enum SearchBehavior {
        SWEEP,
        CIRCLE,
        STRAIGHT;

        private SearchBehavior() {
        }
    }

    public static enum TrailEndBehavior {
        DISABLE,
        FLY_TOWARDS_YAW,
        DISCONNECT;

        private TrailEndBehavior() {
        }
    }
}
