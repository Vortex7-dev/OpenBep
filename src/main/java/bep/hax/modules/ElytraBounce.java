package bep.hax.modules;

import baritone.api.BaritoneAPI;
import baritone.api.pathing.goals.GoalBlock;
import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.EntitySyncedDataAccessor;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.BaritoneHelper;
import bep.hax.util.BounceEnvironment;
import bep.hax.util.BounceGeometry;
import bep.hax.util.BouncePlanCache;
import bep.hax.util.BounceSolver;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.ChestSwapReconciler;
import bep.hax.util.GhostFloor;
import bep.hax.util.GhostLanding;
import bep.hax.util.InventoryManager;
import bep.hax.util.Lang;
import bep.hax.util.RotationUtils;
import bep.hax.util.TickPacer;
import bep.hax.util.Utils;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Map.Entry;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.events.world.CollisionShapeEvent;
import meteordevelopment.meteorclient.events.world.PlaySoundEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura;
import meteordevelopment.meteorclient.systems.modules.player.ChestSwap;
import meteordevelopment.meteorclient.systems.modules.player.ChestSwap.Chestplate;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.screen.sync.ItemStackHash;
import net.minecraft.util.Hand;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.block.BlockState;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.network.packet.s2c.play.EntityTrackerUpdateS2CPacket;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.network.packet.s2c.common.CommonPingS2CPacket;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.data.DataTracker.SerializedEntry;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;

public class ElytraBounce extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> groundTimer = this.sgGeneral
        .add(
            new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("ground-timer")
                .description("9b9t bypass: x4 timer while on the ground, 1.0 in the air.")
                .defaultValue(true)
                .onChanged(value -> bep.hax.util.GroundTimer.set(this, (Boolean)value && this.isActive()))
                .build()
        );
    private final SettingGroup sgObstaclePasser = this.settings.createGroup("Obstacle Passer");
    private final SettingGroup sgGhostFloor = this.settings.createGroup("Ghost Floor");
    private final Setting<Boolean> bounce = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("bounce")).description("Automatically does bounce efly.")).defaultValue(true)).build());
    private final Setting<Boolean> lockPitch = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("lock-pitch")).description("Whether to lock your pitch when bounce is enabled."))
                        .defaultValue(true))
                    .visible(this.bounce::get))
                .build()
        );
    private final Setting<Boolean> autoPitch = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("auto-pitch"))
                            .description(
                                "Estimate the pitch from your current physics and the local ceiling instead of the manual pitch. Flies the manual pitch until the first solve."
                            ))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.lockPitch.get()))
                .build()
        );
    private final Setting<Boolean> pitchSchedule = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("pitch-schedule"))
                            .description(
                                "Let auto-pitch vary the pitch within each hop (steep going up, shallower late in the fall) instead of holding one angle."
                            ))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.lockPitch.get() && (Boolean)this.autoPitch.get()))
                .build()
        );
    private final Setting<Double> pitch = this.sgGeneral
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                            .name("pitch"))
                        .description("Manual pitch. With auto-pitch on, only flown until its first solve after enabling, joining or changing dimension."))
                    .defaultValue(90.0)
                    .sliderRange(-90.0, 90.0)
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.lockPitch.get()))
                .build()
        );
    private final Setting<Integer> setbackPause = this.sgGeneral
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                                .name("setback-pause"))
                            .description(
                                "Ticks to stop bouncing for after the server teleports you back, so the module doesn't fight a setback loop. 0 disables."
                            ))
                        .defaultValue(5))
                    .min(0)
                    .sliderMax(40)
                    .visible(this.bounce::get))
                .build()
        );
    private final Setting<Boolean> walkAfterSetback = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("walk-after-setback"))
                        .description(
                            "After a setback, walk to the first clear spot ahead before bouncing again. Off: the setback pause is the only fallback."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> autoWalk = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("auto-walk"))
                            .description(
                                "Hold forward for you while bouncing, so you fly along a highway without pressing W. Stuck notice uses this too."
                            ))
                        .defaultValue(false))
                    .visible(this.bounce::get))
                .build()
        );
    private final Setting<Boolean> stuckNotify = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("stuck-notify"))
                            .description("Tell you in chat when auto-walk has not moved you horizontally for 20 ticks."))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.autoWalk.get()))
                .build()
        );
    private final Setting<Boolean> stuckSound = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("stuck-sound"))
                            .description("Also play a ping when the stuck notice fires."))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.autoWalk.get() && (Boolean)this.stuckNotify.get()))
                .build()
        );
    private final Setting<Boolean> lockYaw = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("lock-yaw")).description("Whether to lock your yaw when bounce is enabled."))
                        .defaultValue(false))
                    .visible(this.bounce::get))
                .build()
        );
    private final Setting<Boolean> recentre = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("recentre"))
                        .description(
                            "With lock-yaw, steer back to the highway line when the bounce drifts off it. Uses the line through your start position along the locked yaw."
                        ))
                    .defaultValue(false)
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.lockYaw.get()))
                .build()
        );
    private final Setting<Double> recentreTolerance = this.sgGeneral
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                            .name("recentre-tolerance"))
                        .description("Blocks of drift allowed before the yaw is corrected."))
                    .defaultValue(32.0)
                    .min(4.0)
                    .sliderRange(4.0, 128.0)
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.lockYaw.get() && (Boolean)this.recentre.get()))
                .build()
        );
    private final Setting<Boolean> freePitch = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("free-pitch"))
                            .description("Move your camera pitch freely without affecting the bounce; the server pitch stays locked while you look around."))
                        .defaultValue(true))
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.lockPitch.get()))
                .build()
        );
    private final Setting<Boolean> useCustomYaw = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("use-custom-yaw"))
                            .description(
                                "Use a yaw that is not a multiple of 45. Also affects the Baritone obstacle-passer goal; use Rotations if you only want a different yaw lock."
                            ))
                        .defaultValue(false))
                    .visible(this.bounce::get))
                .build()
        );
    private final Setting<ElytraBounce.YawMode> yawMode = this.sgGeneral
        .add(
            ((EnumSetting.Builder)((EnumSetting.Builder)((EnumSetting.Builder)((EnumSetting.Builder)new EnumSetting.Builder()
                                    .name("yaw-mode"))
                                .description(
                                    "Highway snaps your yaw to the closest 45-degree direction when the module starts, turns you to it, and keeps steering along it while bouncing."
                                ))
                            .defaultValue(ElytraBounce.YawMode.Default))
                        .visible(this.bounce::get))
                .build()
        );
    private final Setting<Double> yaw = this.sgGeneral
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                            .name("yaw"))
                        .description(
                            "Yaw to hold while bouncing. Auto-set to the closest 45-degree angle unless use-custom-yaw is on. Also affects the Baritone obstacle-passer goal."
                        ))
                    .defaultValue(0.0)
                    .sliderRange(0.0, 359.0)
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.useCustomYaw.get()))
                .build()
        );
    private final Setting<Boolean> highwayObstaclePasser = this.sgObstaclePasser
        .add(
            ((Builder)((Builder)((Builder)((Builder)((Builder)new Builder().name("highway-obstacle-passer")).description("Uses baritone to pass obstacles."))
                            .defaultValue(true))
                        .visible(this.bounce::get))
                    .onChanged(on -> {
                        if (on) {
                            this.highwayCaptured = false;
                        }
                    }))
                .build()
        );
    private final Setting<ElytraBounce.ObstacleMode> obstacleMode = this.sgObstaclePasser
        .add(
            ((EnumSetting.Builder)((EnumSetting.Builder)((EnumSetting.Builder)((EnumSetting.Builder)new EnumSetting.Builder()
                                .name("obstacle-mode"))
                            .description(
                                "WALK hands the obstacle to Baritone, which walks around it back onto the highway line. MINE breaks the blocks on the line ahead of you and bounces straight on; a hole, a portal trap or unloaded chunks still go to Baritone."
                            ))
                        .defaultValue(ElytraBounce.ObstacleMode.WALK))
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.highwayObstaclePasser.get()))
                .build()
        );
    private final Setting<Integer> tunnelHeight = this.sgObstaclePasser
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                                .name("tunnel-height"))
                            .description("Rows cleared from the highway floor up in MINE mode: 2 is feet and head, 3 leaves the hop its room."))
                        .defaultValue(3))
                    .min(2)
                    .max(4)
                    .sliderRange(2, 4)
                    .visible(
                        () -> (Boolean)this.bounce.get()
                            && (Boolean)this.highwayObstaclePasser.get()
                            && this.obstacleMode.get() == ElytraBounce.ObstacleMode.MINE
                    ))
                .build()
        );
    private final Setting<Double> distance = this.sgObstaclePasser
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                            .name("distance"))
                        .description("The distance to set the baritone goal for path realignment."))
                    .defaultValue(10.0)
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.highwayObstaclePasser.get()))
                .build()
        );
    private final Setting<Boolean> lookAhead = this.sgObstaclePasser
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("look-ahead"))
                            .description(
                                "On landing, probe the highway line ahead and hand a wall or a hole to the obstacle passer before you hit it. Nothing happens when the line is clear."
                            ))
                        .defaultValue(false))
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.highwayObstaclePasser.get()))
                .build()
        );
    private final Setting<Integer> lookAheadDistance = this.sgObstaclePasser
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                                .name("look-ahead-distance"))
                            .description("Blocks probed ahead of you on landing."))
                        .defaultValue(12))
                    .min(2)
                    .sliderRange(2, 30)
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.highwayObstaclePasser.get() && (Boolean)this.lookAhead.get()))
                .build()
        );
    private final Setting<Integer> hopClearance = this.sgObstaclePasser
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                                .name("hop-clearance"))
                            .description("Clear rows needed above the highway floor. A block in one of them counts as a wall."))
                        .defaultValue(3))
                    .min(1)
                    .max(6)
                    .sliderRange(1, 6)
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.highwayObstaclePasser.get() && (Boolean)this.lookAhead.get()))
                .build()
        );
    private final Setting<Boolean> avoidPortalTraps = this.sgObstaclePasser
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("avoid-portal-traps"))
                            .description("Will attempt to detect portal traps on chunk load and avoid them."))
                        .defaultValue(false))
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.highwayObstaclePasser.get()))
                .build()
        );
    private final Setting<Double> portalAvoidDistance = this.sgObstaclePasser
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                            .name("portal-avoid-distance"))
                        .description("The distance to a portal trap where the obstacle passer will takeover and go around it."))
                    .defaultValue(20.0)
                    .min(0.0)
                    .sliderMax(50.0)
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.highwayObstaclePasser.get() && (Boolean)this.avoidPortalTraps.get()))
                .build()
        );
    private final Setting<Integer> portalScanWidth = this.sgObstaclePasser
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                                .name("portal-scan-width"))
                            .description("The width on the axis of the highway that will be scanned for portal traps."))
                        .defaultValue(5))
                    .min(3)
                    .sliderMax(10)
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.highwayObstaclePasser.get() && (Boolean)this.avoidPortalTraps.get()))
                .build()
        );
    private final Setting<Boolean> killAuraWhileWalking = this.sgObstaclePasser
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("killaura-while-walking"))
                            .description(
                                "Enable KillAura only while the bounce is stopped and Baritone walks past an obstacle, then disable it again. Stays off while MINE mode digs: a dig needs ticks without an attack. Previous state restored on deactivate."
                            ))
                        .defaultValue(false))
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.highwayObstaclePasser.get()))
                .build()
        );
    private final Setting<Boolean> fakeFly = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("chestplate-fakefly"))
                        .description(
                            "Bounce wearing a chestplate with the elytra in a hand: each re-deploy swaps it in and back within one tick, so no durability is spent. Not for rockets."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> tridentBoost = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("trident-boost"))
                            .description(
                                "Boost with a Riptide trident push on each bounce when your speed is under TridentFly's cruise-speed and your height is within TridentFly's cruise-height window. Needs the same trident kit as TridentFly."
                            ))
                        .defaultValue(false))
                    .visible(this.bounce::get))
                .build()
        );
    private final Setting<Boolean> toggleElytra = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("toggle-elytra"))
                            .description("Equips an elytra on activate, and a chestplate on deactivate."))
                        .defaultValue(true))
                    .visible(() -> !(Boolean)this.fakeFly.get()))
                .build()
        );
    private final Setting<Boolean> ghostFloor = this.sgGhostFloor
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("ghost-floor"))
                            .description(
                                "Ghost e-bounce: bounce across open air/void with NO visible block on your client or the real server. The bounce surface is a client-side COLLISION ONLY (you physically land on it and bounce with real elytra physics, but nothing is rendered or placed), matched by a block dropped into Grim's prediction at the same cell (desync/1 duplicate-sequence orphan). You bounce exactly as over real terrain; Grim agrees because it has the block, and the real server never gets it. Needs full blocks in the hotbar. Experimental - fly with ghost-debug on and send the log."
                            ))
                        .defaultValue(false))
                    .visible(this.bounce::get))
                .build()
        );
    private final Setting<Integer> ghostFloorGap = this.sgGhostFloor
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                                .name("floor-gap"))
                            .description(
                                "Only e-bounce when no real solid block sits within this many blocks below your feet, so it leaves normal terrain alone and only crosses gaps and the void."
                            ))
                        .defaultValue(2))
                    .min(1)
                    .sliderRange(1, 10)
                    .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.ghostFloor.get()))
                .build()
        );
    private final Setting<GhostFloor.Recipe> ghostRecipe = this.sgGhostFloor
        .add(
            new EnumSetting.Builder<GhostFloor.Recipe>()
                .name("ghost-recipe")
                .description(
                    "How each ghost cell is dropped into Grim's prediction. ORPHAN: same sequence for the cell and the throwaway; the cell stays in Grim's copy. FRESH: a new sequence per packet; the server ack reverts the cell. Diagnostic only."
                )
                .defaultValue(GhostFloor.Recipe.ORPHAN)
                .visible(() -> (Boolean)this.bounce.get() && (Boolean)this.ghostFloor.get())
                .build()
        );
    private static final double GHOST_FLOOR_REACH = 4.5;
    private int ghostFloorY = -1;
    private final LinkedHashSet<Long> grimCells = new LinkedHashSet<>();
    private Object ghostLevel;
    private boolean ghostHoldsLook;
    private int ghostHops;
    private static final int GHOST_CELL_CAP = 1024;
    private static final double GHOST_MAX_CATCH_VY = -0.65;
    private static final double GHOST_MAX_FALL = 3.0;
    private static final double GHOST_RESEED_DEPTH = 3.0;
    private String ghostIdle;
    private double ghostFall;
    private double ghostLastY = Double.NaN;
    private boolean ghostFallNoted;
    private int ghostRefused;
    private final int[] ghostPktRing = new int[20];
    private static final int PERSIST_SAMPLES = 12;
    private static ElytraBounce instance;
    private boolean startSprinting;
    private boolean jumpKeyDown;
    private boolean deployEdge;
    private BlockPos portalTrap = null;
    private boolean paused = false;
    private boolean walkPending;
    private BlockPos walkTarget;
    private boolean elytraToggled = false;
    private int toggleAttempts = 0;
    private Vec3d lastUnstuckPos;
    private int stuckTimer = 0;
    private int targetY = 120;
    private BlockPos startPos = new BlockPos(0, 0, 0);
    private boolean highwayCaptured = false;
    private Vec3d lastStillPos;
    private int stillTicks;
    private boolean stuckWarned;
    public float cameraPitch;
    private KillAura killAura;
    private Boolean killAuraUserState = null;
    private int setbackTicks = 0;
    private volatile int preTick;
    private static final double TRIDENT_BOOST_HEIGHT_WINDOW = 16.0;
    private int lastTridentBoostTick = -100;
    private boolean wasOnGround;
    private boolean wasFallFlying;
    private int airTicks;
    private int ticksSinceJump;
    private int pendingLandingTick = -1;
    private int pendingSwapTick = -1;
    private final int[] persistRing = new int[12];
    private int persistCount;
    private final BouncePlanCache<ElytraBounce.AutoPitchKey, BounceSolver.Plan> pitchPlans = new BouncePlanCache<>();
    private static final int SOLVED_PLANS = 32;
    private final Map<ElytraBounce.AutoPitchKey, BounceSolver.Plan> solvedPlans = new LinkedHashMap<ElytraBounce.AutoPitchKey, BounceSolver.Plan>(32, 0.75F) {
        @Override
        protected boolean removeEldestEntry(Entry<ElytraBounce.AutoPitchKey, BounceSolver.Plan> eldest) {
            return this.size() > 32;
        }
    };
    private ElytraBounce.AutoPitchKey pitchKey;
    private BounceEnvironment.Surface pitchSurface;
    private Object pitchPlayer;
    private Object pitchWorld;
    private int solveCooldown;
    private String pitchStatus = "land to calibrate";
    private volatile BounceSolver.Plan flyingPlan;
    private static final int RESYNC_COOLDOWN = 100;
    private static final int RESYNC_TIMEOUT = 60;
    private boolean chestMode;
    private boolean holding;
    private String holdReason;
    private int deployDefer;
    private int glideStartTick = -1;
    private long glideStartNanos;
    private int lastOutTick = -2;
    private boolean atomicOutPending;
    private static final int MAX_HOLD_TICKS = 12;
    private static final int NO_PING = Integer.MIN_VALUE;
    private static final int STATS_INTERVAL = 400;
    private volatile boolean holdsClears;
    private volatile boolean holdActive;
    private volatile int lastPingId = Integer.MIN_VALUE;
    private volatile int holdPingId = Integer.MIN_VALUE;
    private volatile int clearArrivalTick = -1;
    private boolean clearHeld;
    private boolean exposed;
    private int holdTicks;
    private int lastGroundTick = -1;
    private int deploys;
    private int clearsPlaced;
    private int clearsLetGo;
    private int exposures;
    private int maxHold;
    private int swapsRefused;
    private int teleports;
    private int grimSetbacks;
    private int lastClickSwapTick = -40;
    private static final int CLICK_SWAP_COOLDOWN = 40;
    private int pairSlot = -1;
    private int lastRepointTick = -20;
    private static final int REPOINT_COOLDOWN = 20;
    private boolean outAtSendPending;
    private int lastResyncTick = -100;
    private volatile int resyncTick = -1;
    private static final int MINE_RANGE = 5;
    private static final int MINE_NO_PROGRESS_TICKS = 200;
    private boolean mining;
    private BlockPos mineTarget;
    private int mineTicks;
    private boolean minedAny;
    private float preMinePitch;
    private final double maxDistance = 80.0;
    private BlockPos tempPath = null;
    private boolean waitingForChunksToLoad;

    public ElytraBounce() {
        super(Bep.HUNT_CATEGORY, "ElytraBounce", "Elytra fly with some more features.");
        instance = this;
    }

    public void onActivate() {
        bep.hax.util.GroundTimer.set(this, (Boolean)this.groundTimer.get());
        this.resetAutoPitch("land to calibrate");
        if (this.mc.player != null) {
            this.startSprinting = this.mc.player.isSprinting();
            this.jumpKeyDown = false;
            this.deployEdge = false;
            this.tempPath = null;
            this.portalTrap = null;
            this.paused = false;
            this.walkPending = false;
            this.walkTarget = null;
            this.waitingForChunksToLoad = false;
            this.mining = false;
            this.mineTarget = null;
            this.mineTicks = 0;
            MiningInput.getInstance();
            this.elytraToggled = false;
            this.toggleAttempts = 0;
            this.lastUnstuckPos = this.mc.player.getEntityPos();
            this.stuckTimer = 0;
            this.cameraPitch = this.mc.player.getPitch();
            this.setbackTicks = 0;
            this.preTick = 0;
            this.wasOnGround = this.mc.player.isOnGround();
            this.wasFallFlying = this.mc.player.isGliding();
            this.airTicks = 0;
            this.ticksSinceJump = 0;
            this.pendingLandingTick = -1;
            this.pendingSwapTick = -1;
            this.chestMode = (Boolean)this.fakeFly.get();
            this.holding = false;
            this.holdReason = null;
            this.deployDefer = 0;
            this.glideStartTick = -1;
            this.glideStartNanos = 0L;
            this.lastOutTick = -2;
            this.atomicOutPending = false;
            this.clearHeld = false;
            this.exposed = false;
            this.holdTicks = 0;
            this.holdActive = false;
            ChestSwapGlide.releaseClearHold(this);
            this.clearArrivalTick = -1;
            this.lastGroundTick = -1;
            this.lastTridentBoostTick = -100;
            this.ghostFloorY = this.ghostFloor.get() ? this.mc.player.getBlockY() : -1;
            this.ghostHoldsLook = false;
            GhostFloor.getInstance().release();
            this.ghostIdle = null;
            this.ghostFall = 0.0;
            this.ghostLastY = Double.NaN;
            this.ghostFallNoted = false;
            this.ghostRefused = 0;
            this.lastStillPos = null;
            this.stillTicks = 0;
            this.stuckWarned = false;
            Arrays.fill(this.ghostPktRing, 0);
            this.deploys = this.clearsPlaced = this.clearsLetGo = this.exposures = this.maxHold = this.swapsRefused = this.teleports = this.grimSetbacks = 0;
            this.lastClickSwapTick = -40;
            this.pairSlot = -1;
            this.lastRepointTick = -20;
            this.outAtSendPending = false;
            this.lastResyncTick = -100;
            this.resyncTick = -1;
            if ((Boolean)this.bounce.get() && this.yawMode.get() == ElytraBounce.YawMode.Highway) {
                double snapped = Utils.angleOnAxis(this.mc.player.getYaw());
                this.yaw.set(snapped);
                this.mc.player.setYaw((float)snapped);
            }

            if (!this.mc.player.getAbilities().allowFlying) {
                if ((Boolean)this.bounce.get()
                    && this.mc.player.age > 0
                    && this.mc.player.getEntityPos().multiply(1.0, 0.0, 1.0).length() >= 100.0) {
                    if (BaritoneHelper.goalProcess() != null
                        && (!BaritoneHelper.hasElytraProcess() || BaritoneAPI.getProvider().getPrimaryBaritone().getElytraProcess().currentDestination() == null)) {
                        BaritoneHelper.goalProcess().setGoal(null);
                    }

                    if ((Boolean)this.highwayObstaclePasser.get()) {
                        this.startPos = this.mc.player.getBlockPos();
                        this.targetY = this.mc.player.getBlockY();
                        this.highwayCaptured = true;
                    } else {
                        this.startPos = new BlockPos(0, 0, 0);
                        this.highwayCaptured = false;
                    }

                    if (!(Boolean)this.useCustomYaw.get()) {
                        double playerAngleNormalized = Utils.angleOnAxis(this.mc.player.getYaw());
                        this.yaw.set(playerAngleNormalized);
                    }
                }
            }
        }
    }

    public void onDeactivate() {
        bep.hax.util.GroundTimer.release(this);
        this.restoreKillAura();
        this.stopMining(false);
        this.resetAutoPitch("inactive");
        this.dropGlideHold();
        this.ghostHoldsLook = false;
        GhostFloor.getInstance().release();
        if (this.mc.player != null) {
            if ((Boolean)this.freePitch.get() && (Boolean)this.lockPitch.get() && (Boolean)this.bounce.get()) {
                this.mc.player.setPitch(this.cameraPitch);
            }

            if ((Boolean)this.bounce.get()
                && BaritoneHelper.goalProcess() != null
                && (!BaritoneHelper.hasElytraProcess() || BaritoneAPI.getProvider().getPrimaryBaritone().getElytraProcess().currentDestination() == null)) {
                BaritoneHelper.goalProcess().setGoal(null);
            }

            this.mc.player.setSprinting(this.startSprinting);
            if (this.chestMode) {
                new ElytraBounce.Deferred(1, false, this::equipChestAfterStop);
            } else if ((Boolean)this.toggleElytra.get()
                && !(Boolean)this.fakeFly.get()
                && !isChestArmor(this.mc.player.getEquippedStack(EquipmentSlot.CHEST))) {
                new ElytraBounce.Deferred(2, true, () -> {
                    if (!this.isActive() && !isChestArmor(this.mc.player.getEquippedStack(EquipmentSlot.CHEST))) {
                        this.swapChestSafely();
                    }
                });
            }

            this.chestMode = false;
            this.holding = false;
            this.resyncTick = -1;
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null && !this.mc.player.getAbilities().allowFlying) {
            this.updateBounceState();
            this.updateChestHold();
            if (this.enabled() && (Boolean)this.bounce.get()) {
                TickPacer.arm();
                if (BepSettings.debug() && this.preTick % 400 == 0) {
                    this.info(this.stats(), new Object[0]);
                }
            }

            if (!this.isFreePitchEnabled()) {
                this.cameraPitch = this.mc.player.getPitch();
            }

            if (this.setbackTicks > 0) {
                this.setbackTicks--;
            }

            if (ElytraBounce.Deferred.quiet) {
                this.pauseAutoPitch("swap window");
                this.deployEdge = false;
            } else {
                this.updateKillAura();
                this.updateJumpKey();
                this.updateElytraToggle();
                this.tickTridentBoost();
                if (this.enabled()
                    && this.mc.player.getHungerManager().canSprint()
                    && (this.mc.player.isSprinting() || !this.mc.player.hasStatusEffect(StatusEffects.BLINDNESS))) {
                    this.mc.player.setSprinting(true);
                }

                this.updateAutoPitch();
                this.serviceGhostFloor();
                if (this.mining && !(Boolean)this.bounce.get()) {
                    this.stopMining(false);
                }

                if ((Boolean)this.bounce.get()) {
                    if (this.tempPath != null && this.mc.player.getBlockPos().getSquaredDistance(this.tempPath) < 500.0) {
                        this.tempPath = null;
                        if (BaritoneHelper.goalProcess() != null) BaritoneHelper.goalProcess().setGoal(null);
                    } else if (this.tempPath != null) {
                        if (BaritoneHelper.goalProcess() == null) return;
                        BaritoneHelper.goalProcess().setGoalAndPath(new GoalBlock(this.tempPath));
                        return;
                    }

                    if (this.walkPending && this.mc.player.isOnGround()) {
                        this.walkPending = false;
                        this.walkTarget = this.clearPointAhead();
                    }

                    if (this.walkTarget != null) {
                        if (this.mc.player.getBlockPos().getSquaredDistance(this.walkTarget) <= 4.0) {
                            this.walkTarget = null;
                            this.paused = false;
                            if (BaritoneHelper.goalProcess() != null) BaritoneHelper.goalProcess().setGoal(null);
                        } else if (this.mc.player.isOnGround() && !this.mc.player.isGliding()) {
                            this.enterPause();
                            if (BaritoneHelper.goalProcess() == null) return;
                            BaritoneHelper.goalProcess().setGoalAndPath(new GoalBlock(this.walkTarget));
                            return;
                        }
                    }

                    if ((Boolean)this.highwayObstaclePasser.get() && BaritoneHelper.goalProcess() != null && BaritoneHelper.goalProcess().getGoal() != null) {
                        this.enterPause();
                        return;
                    }

                    if (this.chestMode && this.holding) {
                        this.stuckTimer = 0;
                        this.lastUnstuckPos = this.mc.player.getEntityPos();
                    } else if (this.mc.player.squaredDistanceTo(this.lastUnstuckPos) < 25.0) {
                        this.stuckTimer++;
                    } else {
                        this.stuckTimer = 0;
                        this.lastUnstuckPos = this.mc.player.getEntityPos();
                    }

                    if ((Boolean)this.highwayObstaclePasser.get()
                        && !this.highwayCaptured
                        && this.mc.player.age > 0
                        && this.mc.player.isOnGround()
                        && this.mc.player.getEntityPos().multiply(1.0, 0.0, 1.0).length() >= 100.0) {
                        this.startPos = this.mc.player.getBlockPos();
                        this.targetY = this.mc.player.getBlockY();
                        this.highwayCaptured = true;
                    }

                    boolean hole = this.mc.player.getY() < this.targetY;
                    boolean blocked = this.mc.player.getY() > this.targetY + 2
                        || this.mc.player.horizontalCollision && !this.mc.player.collidedSoftly
                        || this.stuckTimer > 50;
                    boolean portalNear = this.portalTrap != null
                        && this.portalTrap.getSquaredDistance(this.mc.player.getBlockPos())
                            < (Double)this.portalAvoidDistance.get() * (Double)this.portalAvoidDistance.get();
                    boolean obstacle = (Boolean)this.highwayObstaclePasser.get()
                        && this.highwayCaptured
                        && this.mc.player.getEntityPos().multiply(1.0, 0.0, 1.0).length() > 100.0
                        && (hole || blocked || portalNear || this.waitingForChunksToLoad || this.lookAheadBlocked());
                    if (this.mining && (this.obstacleMode.get() != ElytraBounce.ObstacleMode.MINE || !(Boolean)this.highwayObstaclePasser.get())) {
                        this.stopMining(false);
                    }

                    if (this.mining
                        || obstacle
                            && this.obstacleMode.get() == ElytraBounce.ObstacleMode.MINE
                            && blocked
                            && !hole
                            && !portalNear
                            && !this.waitingForChunksToLoad) {
                        this.enterPause();
                        switch (this.tickMining()) {
                            case WORKING:
                                return;
                            case CLEARED:
                                this.stopMining(true);
                                return;
                            case FAILED:
                                this.stopMining(false);
                                obstacle = true;
                        }
                    }

                    if (obstacle) {
                        this.waitingForChunksToLoad = false;
                        this.enterPause();
                        BlockPos goal = this.mc.player.getBlockPos();
                        double currDistance = (Double)this.distance.get();
                        if (this.portalTrap != null) {
                            currDistance += this.mc.player.getEntityPos().distanceTo(this.portalTrap.toCenterPos());
                            this.portalTrap = null;
                            this.info("Pathing around portal.", new Object[0]);
                        }

                        do {
                            if (currDistance > 80.0) {
                                this.tempPath = goal;
                                if (BaritoneHelper.goalProcess() == null) return;
                                BaritoneHelper.goalProcess().setGoalAndPath(new GoalBlock(goal));
                                return;
                            }

                            Vec3d unitYawVec = Utils.yawToDirection((Double)this.yaw.get());
                            Vec3d travelVec = this.mc.player.getEntityPos().subtract(this.startPos.toCenterPos());
                            double parallelCurrPosDot = travelVec.multiply(new Vec3d(1.0, 0.0, 1.0)).dotProduct(unitYawVec);
                            Vec3d parallelCurrPosComponent = unitYawVec.multiply(parallelCurrPosDot);
                            Vec3d pos = this.startPos.toCenterPos().add(parallelCurrPosComponent);
                            pos = Utils.positionInDirection(pos, (Double)this.yaw.get(), currDistance);
                            goal = new BlockPos((int)Math.floor(pos.x), this.targetY, (int)Math.floor(pos.z));
                            currDistance++;
                            if (this.mc.world.getBlockState(goal).getBlock() == Blocks.VOID_AIR) {
                                this.waitingForChunksToLoad = true;
                                return;
                            }
                        } while (
                            !this.mc.world.getBlockState(goal.down()).isSolidBlock(this.mc.world, goal.down())
                                || this.mc.world.getBlockState(goal).getBlock() == Blocks.NETHER_PORTAL
                                || !this.mc.world.getBlockState(goal).isAir()
                        );

                        if (BaritoneHelper.goalProcess() == null) return;
                        BaritoneHelper.goalProcess().setGoalAndPath(new GoalBlock(goal));
                    } else {
                        this.paused = false;
                        this.trackStuck();
                        if (!this.enabled()) {
                            return;
                        }

                        if (((Boolean)this.lockYaw.get() || this.yawMode.get() == ElytraBounce.YawMode.Highway) && !this.ghostHoldsLook) {
                            this.mc.player.setYaw(this.steeredYaw());
                        }

                        if ((Boolean)this.lockPitch.get() && !this.ghostHoldsLook) {
                            this.mc.player.setPitch(this.effectivePitch());
                        }
                    }
                }
            }
        } else {
            this.resetAutoPitch("movement state");
            this.dropGlideHold();
        }
    }

    private boolean lookAheadBlocked() {
        if (!(Boolean)this.lookAhead.get()
            || !this.highwayCaptured
            || !this.mc.player.isOnGround()
            || this.walkTarget != null
            || BaritoneHelper.goalProcess() != null && BaritoneHelper.goalProcess().getGoal() != null) {
            return false;
        }

        Vec3d dir = Utils.yawToDirection((Double)this.yaw.get());
        int base = this.mc.player.getBlockY();
        int distance = (Integer)this.lookAheadDistance.get();
        int clearance = (Integer)this.hopClearance.get();
        BlockPos.Mutable pos = new BlockPos.Mutable();

        for (int d = 2; d <= distance; d++) {
            int x = MathHelper.floor(this.mc.player.getX() + dir.x * d);
            int z = MathHelper.floor(this.mc.player.getZ() + dir.z * d);

            for (int dy = 1; dy <= clearance; dy++) {
                if (!this.mc.world.getBlockState(pos.set(x, base + dy, z)).isAir()) {
                    return true;
                }
            }

            pos.set(x, base - 1, z);
            BlockState floor = this.mc.world.getBlockState(pos);
            if (floor.getBlock() == Blocks.VOID_AIR) {
                return false;
            }

            if (!floor.isSolidBlock(this.mc.world, pos)) {
                return true;
            }
        }

        return false;
    }

    private BlockPos clearPointAhead() {
        Vec3d dir = Utils.yawToDirection((Double)this.yaw.get());
        int base = this.mc.player.getBlockY();
        BlockPos.Mutable pos = new BlockPos.Mutable();

        for (int d = 1; d <= 12; d++) {
            int x = MathHelper.floor(this.mc.player.getX() + dir.x * d);
            int z = MathHelper.floor(this.mc.player.getZ() + dir.z * d);
            pos.set(x, base - 1, z);
            BlockState floor = this.mc.world.getBlockState(pos);
            if (floor.getBlock() == Blocks.VOID_AIR) {
                return null;
            }

            if (floor.isSolidBlock(this.mc.world, pos)
                && this.mc.world.getBlockState(pos.set(x, base, z)).isAir()
                && this.mc.world.getBlockState(pos.set(x, base + 1, z)).isAir()) {
                return new BlockPos(x, base, z);
            }
        }

        return null;
    }

    private float steeredYaw() {
        float locked = ((Double)this.yaw.get()).floatValue();
        if (!(Boolean)this.recentre.get() || !this.highwayCaptured || this.startPos.equals(BlockPos.ORIGIN)) {
            return locked;
        }

        Vec3d unit = Utils.yawToDirection((Double)this.yaw.get());
        Vec3d origin = new Vec3d(this.startPos.getX() + 0.5, 0.0, this.startPos.getZ() + 0.5);
        Vec3d here = new Vec3d(this.mc.player.getX(), 0.0, this.mc.player.getZ());
        double along = here.subtract(origin).dotProduct(unit);
        Vec3d nearest = origin.add(unit.multiply(along));
        if (here.distanceTo(nearest) <= (Double)this.recentreTolerance.get()) {
            return locked;
        }

        Vec3d ahead = nearest.add(unit.multiply(8.0));
        double dx = ahead.x - here.x;
        double dz = ahead.z - here.z;
        if (Math.abs(dx) < 1.0E-4 && Math.abs(dz) < 1.0E-4) {
            return locked;
        }

        return (float)Math.toDegrees(Math.atan2(-dx, dz));
    }

    private void enterPause() {
        if (!this.paused) {
            this.pairSlot = this.chestMode && this.pairHand(this.mc.player.getEquippedStack(EquipmentSlot.CHEST)) == Hand.MAIN_HAND
                ? ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot()
                : -1;
        }

        this.paused = true;
        this.lastStillPos = this.mc.player.getEntityPos();
        this.stillTicks = 0;
        this.stuckWarned = false;
    }

    public static PlayerInput applyAutoWalkInput(PlayerInput original) {
        ElytraBounce bounce = instance;
        if (bounce == null || !bounce.autoWalkActive()) {
            return original;
        } else {
            return new PlayerInput(true, original.backward(), original.left(), original.right(), original.jump(), original.sneak(), original.sprint());
        }
    }

    private boolean autoWalkActive() {
        return this.isActive()
            && (Boolean)this.bounce.get()
            && (Boolean)this.autoWalk.get()
            && !this.paused
            && this.mc.player != null
            && this.mc.currentScreen == null
            && !this.mc.player.getAbilities().allowFlying;
    }

    private void trackStuck() {
        Vec3d pos = this.mc.player.getEntityPos();
        if (!(Boolean)this.autoWalk.get() || this.paused) {
            this.lastStillPos = pos;
            this.stillTicks = 0;
            this.stuckWarned = false;
        } else {
            if (this.lastStillPos != null) {
                double dx = pos.x - this.lastStillPos.x;
                double dz = pos.z - this.lastStillPos.z;
                if (dx * dx + dz * dz > 1.0E-4) {
                    this.stillTicks = 0;
                    this.stuckWarned = false;
                } else if (++this.stillTicks >= 20 && !this.stuckWarned) {
                    this.stuckWarned = true;
                    if ((Boolean)this.stuckNotify.get()) {
                        this.warning("Bounce is not moving; you may be stuck.");
                        if ((Boolean)this.stuckSound.get()) {
                            this.mc.player.playSound((SoundEvent)SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1.0F, 1.0F);
                        }
                    }
                }
            }

            this.lastStillPos = pos;
        }
    }

    @EventHandler(
        priority = -100
    )
    private void onTickLate(Pre event) {
        if (this.mc.player != null && !this.mc.player.getAbilities().allowFlying) {
            this.holdsClears = this.enabled() && (Boolean)this.bounce.get();
            if (!ElytraBounce.Deferred.quiet) {
                this.updateChestMode();
            }
        }
    }

    private ElytraBounce.MineStep tickMining() {
        if (!this.mining) {
            this.mining = true;
            this.mineTarget = null;
            this.mineTicks = 0;
            this.minedAny = false;
            this.preMinePitch = this.cameraPitch;
            if (BepSettings.debug()) {
                this.info("Mine mode: digging the highway line.", new Object[0]);
            }
        }

        if (MiningInput.baritoneActive()) {
            if (BaritoneHelper.isAvailable()) BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
        }

        if (this.mineTarget != null && !this.obstructs(this.mineTarget)) {
            BepMine finished = (BepMine)Modules.get().get(BepMine.class);
            if (finished != null) {
                finished.cancelMining(this);
            }

            this.minedAny = true;
            this.mineTarget = null;
            this.mineTicks = 0;
            this.stuckTimer = 0;
            this.lastUnstuckPos = this.mc.player.getEntityPos();
        }

        BlockPos target = this.nextMineTarget();
        if (target == null) {
            return this.minedAny ? ElytraBounce.MineStep.CLEARED : ElytraBounce.MineStep.FAILED;
        } else {
            if (!target.equals(this.mineTarget)) {
                this.mineTarget = target;
                this.mineTicks = 0;
            }

            if (++this.mineTicks > 200) {
                this.warning(
                    "Mine mode: the block at %s did not break in %d ticks - handing the obstacle to Baritone.", new Object[]{target.toShortString(), 200}
                );
                return ElytraBounce.MineStep.FAILED;
            } else {
                MiningInput input = MiningInput.getInstance();
                input.mine(this, target, this.bestToolSlot(this.mc.world.getBlockState(target)));
                if (BepSettings.debug() && this.mineTicks % 20 == 0) {
                    BepMine mine = (BepMine)Modules.get().get(BepMine.class);
                    this.info(
                        "Mine mode: %s still stands after %d ticks - input: %s; BepMine: %s.",
                        new Object[]{target.toShortString(), this.mineTicks, input.lastVerdict(this), mine == null ? "absent" : mine.describeJob(target)}
                    );
                }

                return ElytraBounce.MineStep.WORKING;
            }
        }
    }

    private BlockPos nextMineTarget() {
        int top = this.targetY + (Integer)this.tunnelHeight.get() - 1;

        for (BlockPos column : corridorColumns(this.mc.player.getEntityPos(), (Double)this.yaw.get(), 5.0)) {
            for (int y = top; y >= this.targetY; y--) {
                BlockPos pos = new BlockPos(column.getX(), y, column.getZ());
                if (this.obstructs(pos) && BepMine.isBreakableState(this.mc.world.getBlockState(pos)) && MiningInput.visibleHit(pos) != null) {
                    return pos;
                }
            }
        }

        return null;
    }

    private boolean obstructs(BlockPos pos) {
        BlockState state = this.mc.world.getBlockState(pos);
        return !state.isAir() && !state.isReplaceable() && !state.getCollisionShape(this.mc.world, pos).isEmpty();
    }

    static List<BlockPos> corridorColumns(Vec3d origin, double yaw, double range) {
        double radians = Math.toRadians(yaw);
        Vec3d direction = new Vec3d(-Math.sin(radians), 0.0, Math.cos(radians));
        Vec3d edge = new Vec3d(-direction.z, 0.0, direction.x).multiply(0.3);
        LinkedHashSet<BlockPos> columns = new LinkedHashSet<>();

        for (int step = 0; step <= range * 4.0; step++) {
            Vec3d point = origin.add(direction.multiply(step * 0.25));
            columns.add(new BlockPos(MathHelper.floor(point.x), 0, MathHelper.floor(point.z)));
            Vec3d left = point.add(edge);
            columns.add(new BlockPos(MathHelper.floor(left.x), 0, MathHelper.floor(left.z)));
            Vec3d right = point.subtract(edge);
            columns.add(new BlockPos(MathHelper.floor(right.x), 0, MathHelper.floor(right.z)));
        }

        return List.copyOf(columns);
    }

    private int bestToolSlot(BlockState state) {
        int slot = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
        double best = BlockUtils.getBreakDelta(slot, state);

        for (int i = 0; i < PlayerInventory.getHotbarSize(); i++) {
            double delta = BlockUtils.getBreakDelta(i, state);
            if (delta > best) {
                best = delta;
                slot = i;
            }
        }

        return slot;
    }

    private void stopMining(boolean cleared) {
        if (this.mining) {
            this.mining = false;
            this.mineTarget = null;
            this.mineTicks = 0;
            MiningInput.getInstance().release(this);
            BepMine mine = (BepMine)Modules.get().get(BepMine.class);
            if (mine != null) {
                mine.cancelMining(this);
            }

            if (cleared && this.mc.player != null) {
                this.stuckTimer = 0;
                this.lastUnstuckPos = this.mc.player.getEntityPos();
                this.mc
                    .player
                    .setYaw(
                        this.mc.player.getYaw() + MathHelper.wrapDegrees(((Double)this.yaw.get()).floatValue() - this.mc.player.getYaw())
                    );
                this.mc.player.setPitch(this.preMinePitch);
                if (BepSettings.debug()) {
                    this.info("Mine mode: the highway line is clear, bouncing on.", new Object[0]);
                }
            }
        }
    }

    private void updateKillAura() {
        if (this.killAura == null) {
            this.killAura = (KillAura)Modules.get().get(KillAura.class);
        }

        if (this.killAura != null) {
            if (this.isActive() && (Boolean)this.killAuraWhileWalking.get() && (Boolean)this.bounce.get() && (Boolean)this.highwayObstaclePasser.get()) {
                if (this.killAuraUserState == null) {
                    this.killAuraUserState = this.killAura.isActive();
                }

                boolean walking = this.paused && !this.mining;
                if (walking != this.killAura.isActive()) {
                    this.killAura.toggle();
                }
            } else {
                this.restoreKillAura();
            }
        }
    }

    private void updateBounceState() {
        this.preTick++;
        boolean ground = this.mc.player.isOnGround();
        this.airTicks = ground ? 0 : this.airTicks + 1;
        if (ground) {
            this.lastGroundTick = this.preTick;
        }

        if (ground) {
            this.ghostFloorY = this.mc.player.getBlockY();
        }

        this.serviceGlideHold();
        boolean flying = this.mc.player.isGliding();
        if (ground && !this.wasOnGround && flying && this.pendingLandingTick < 0) {
            this.pendingLandingTick = this.preTick - 1;
        }

        if (!flying && this.wasFallFlying) {
            int cause = this.pendingLandingTick < 0 || this.pendingSwapTick >= 0 && this.pendingLandingTick > this.pendingSwapTick
                ? this.pendingSwapTick
                : this.pendingLandingTick;
            int arrived = this.clearArrivalTick >= 0 ? this.clearArrivalTick : this.preTick;
            if (cause >= 0) {
                this.addPersistSample(arrived - cause);
            }

            if (BepSettings.debug() && this.chestMode && this.glideStartTick >= 0) {
                long ms = (System.nanoTime() - this.glideStartNanos) / 1000000L;
                if (ms >= 400L) {
                    this.info(
                        "Chestplate mode: a glide ran %d ticks / %d ms from the deploy (the server damages at ~950 ms of its own ticks), cleared by %s.",
                        new Object[]{
                            this.preTick - this.glideStartTick, ms, cause < 0 ? "nothing pending" : (cause == this.pendingLandingTick ? "a landing" : "a swap")
                        }
                    );
                }
            }

            this.pendingLandingTick = -1;
            this.pendingSwapTick = -1;
            this.clearArrivalTick = -1;
        } else if (flying && !this.wasFallFlying) {
            this.pendingLandingTick = -1;
            if (this.pendingSwapTick != this.preTick - 1) {
                this.pendingSwapTick = -1;
            }
        }

        if (ground) {
            this.ticksSinceJump = 0;
        } else {
            this.ticksSinceJump++;
        }

        this.wasOnGround = ground;
        this.wasFallFlying = flying;
    }

    private void tickTridentBoost() {
        if (!this.isActive() || !(Boolean)this.bounce.get() || !(Boolean)this.tridentBoost.get()) {
            return;
        }

        if (!this.deployEdge || this.paused || this.mc.player == null || this.mc.world == null) {
            return;
        }

        if (this.preTick - this.lastTridentBoostTick < 2) {
            return;
        }

        TridentFly tridentFly = (TridentFly)Modules.get().get(TridentFly.class);
        if (tridentFly == null || !tridentFly.pushKitReady()) {
            return;
        }

        double y = this.mc.player.getY();
        if (Math.abs(y - (double)tridentFly.pushCruiseHeight()) > TRIDENT_BOOST_HEIGHT_WINDOW) {
            return;
        }

        if (this.mc.player.getVelocity().horizontalLength() * 20.0 >= (double)tridentFly.pushCruiseSpeed()) {
            return;
        }

        this.lastTridentBoostTick = this.preTick;
        tridentFly.sendPushOnly(this.steeredYaw(), 0.0F);
    }

    private void serviceGhostFloor() {
        this.ghostHoldsLook = false;
        GhostFloor floor = GhostFloor.getInstance();
        if ((Boolean)this.ghostFloor.get() && (Boolean)this.bounce.get() && this.isActive() && this.mc.world != null) {
            if (this.ghostLevel != this.mc.world) {
                this.ghostLevel = this.mc.world;
                this.grimCells.clear();
            }

            this.trackGhostFall();
            this.noteGhostRefusals();
            String idle = this.ghostFloorY < 0
                ? "no floor level yet"
                : (
                    this.paused
                        ? "obstacle pass"
                        : (
                            this.mining
                                ? "mining the line"
                                : (
                                    this.holding
                                        ? "chest pair hold"
                                        : (
                                            !this.chestMode && !isGlider(this.mc.player.getEquippedStack(EquipmentSlot.CHEST))
                                                ? "no elytra worn"
                                                : (
                                                    !GhostFloor.hasFloorBlock()
                                                        ? "no full block in the hotbar"
                                                        : (!this.overGap(this.mc.player.getBlockPos()) ? "real ground below" : null)
                                                )
                                        )
                                )
                        )
                );
            this.noteGhostIdle(idle);
            if (idle != null) {
                floor.release();
            } else {
                double y = this.mc.player.getY();
                double vy = this.mc.player.getVelocity().y;
                boolean ground = this.mc.player.isOnGround();
                if (!ground && vy < 0.0 && y < this.ghostFloorY - 1.0E-4 && this.ghostFloorY - y <= 3.0) {
                    int lower = MathHelper.floor(y + 2.0 * vy);
                    if (this.ghostCatchSafe(y, vy, lower)) {
                        if (BepSettings.debug()) {
                            this.info("ghost: floor %d lost at y=%.2f vy=%.2f - new floor %d", new Object[]{this.ghostFloorY, y, vy, lower});
                        }

                        this.ghostFloorY = lower;
                    }
                }

                int fy = this.ghostFloorY - 1;
                double h = y - this.ghostFloorY;
                BlockPos cell = new BlockPos(this.mc.player.getBlockX(), fy, this.mc.player.getBlockZ());
                if (BepSettings.debug() && h < -0.6 && vy < 0.0 && this.preTick % 4 == 0) {
                    this.info(
                        "ghost: SINKING y=%.2f floor=%d vy=%.2f fall=%.1f onGround=%b air=%d yaw=%.0f sentPitch=%.0f inGrim=%b",
                        new Object[]{
                            y,
                            this.ghostFloorY,
                            vy,
                            this.ghostFall,
                            ground,
                            this.airTicks,
                            this.mc.player.getYaw(),
                            RotationUtils.getInstance().getSentPitch(),
                            this.grimCells.contains(cell.asLong())
                        }
                    );
                }

                GhostLanding.Phase phase = ground && this.jumpKeyDown ? GhostLanding.Phase.FREE : GhostLanding.phase(h, vy);
                boolean landNow = phase == GhostLanding.Phase.NOW;
                if (phase == GhostLanding.Phase.FREE) {
                    floor.release();
                } else if (!this.ghostCatchSafe(y, vy, this.ghostFloorY)) {
                    if (!this.ghostFallNoted && BepSettings.debug()) {
                        this.ghostFallNoted = true;
                        this.info(
                            "ghost: not catching - vy=%.2f after %.1f blocks of fall, a landing here is fall damage (y=%.2f floor=%d)",
                            new Object[]{vy, this.ghostFall, y, this.ghostFloorY}
                        );
                    }

                    floor.release();
                } else {
                    boolean have = this.grimCells.contains(cell.asLong())
                        || !this.mc.world.getBlockState(cell).getCollisionShape(this.mc.world, cell).isEmpty();
                    if (landNow && !have) {
                        this.ghostHoldsLook = true;
                        GhostFloor.Result result = floor.plant(cell, 4.5, this.grimCells::contains, (GhostFloor.Recipe)this.ghostRecipe.get());
                        if (result == GhostFloor.Result.PLANTED) {
                            this.grimCells.add(cell.asLong());

                            while (this.grimCells.size() > 1024) {
                                this.grimCells.remove(this.grimCells.iterator().next());
                            }

                            this.ghostPktRing[Math.floorMod(this.preTick, this.ghostPktRing.length)] += floor.lastPackets();
                            if (BepSettings.debug()) {
                                this.info(
                                    "ghost: drop #%d %s (total %d, y=%.2f floor=%d vy=%.2f yaw=%.0f, %d pkt/s%s)",
                                    new Object[]{
                                        ++this.ghostHops,
                                        floor.lastBurstInfo(),
                                        this.grimCells.size(),
                                        y,
                                        this.ghostFloorY,
                                        vy,
                                        this.mc.player.getYaw(),
                                        Arrays.stream(this.ghostPktRing).sum(),
                                        this.deployEdge ? ", DEPLOY TICK" : ""
                                    }
                                );
                            }
                        } else if (BepSettings.debug()) {
                            this.info(
                                "ghost: MISS %s - %s, look on the wire pitch %.0f, y=%.2f floor=%d vy=%.2f%s",
                                new Object[]{cell.toShortString(), switch (result) {
                                    case AIM_PENDING -> "the look was not down yet";
                                    case NO_BLOCK -> "no full block in the hotbar";
                                    case NO_BUDGET -> "Grim's copy of the stack is spent (budget " + floor.budget() + ")";
                                    default -> floor.blockedWhy();
                                }, RotationUtils.getInstance().getServerPitch(), y, this.ghostFloorY, vy, this.deployEdge ? ", DEPLOY TICK" : ""}
                            );
                        }
                    } else {
                        if (ground) {
                            floor.release();
                        } else {
                            floor.aimDown();
                            this.ghostHoldsLook = true;
                        }
                    }
                }
            }
        } else {
            this.ghostIdle = null;
            floor.release();
        }
    }

    private void noteGhostIdle(String reason) {
        if (!Objects.equals(reason, this.ghostIdle)) {
            this.ghostIdle = reason;
            if (BepSettings.debug()) {
                if (reason == null) {
                    this.info(
                        "ghost: live (floor %d, y=%.2f, %d cells)", new Object[]{this.ghostFloorY, this.mc.player.getY(), this.grimCells.size()}
                    );
                } else {
                    this.info(
                        "ghost: standing down - %s (floor %d, y=%.2f, %d cells)",
                        new Object[]{reason, this.ghostFloorY, this.mc.player.getY(), this.grimCells.size()}
                    );
                }
            }
        }
    }

    private void trackGhostFall() {
        double y = this.mc.player.getY();
        if (!this.mc.player.isOnGround() && !Double.isNaN(this.ghostLastY)) {
            if (y < this.ghostLastY) {
                this.ghostFall = this.ghostFall + (this.ghostLastY - y);
            }

            if (!this.chestMode && this.mc.player.isGliding() && this.mc.player.getVelocity().y > -0.5) {
                this.ghostFall = Math.min(this.ghostFall, 1.0);
            }
        } else {
            this.ghostFall = 0.0;
            this.ghostFallNoted = false;
        }

        this.ghostLastY = y;
    }

    private boolean ghostCatchSafe(double y, double vy, int floorTop) {
        return vy >= -0.65 && this.ghostFall + Math.max(0.0, y - floorTop) <= 3.0;
    }

    private void noteGhostRefusals() {
        this.ghostPktRing[Math.floorMod(this.preTick, this.ghostPktRing.length)] = 0;

        for (GhostFloor.Refused r : GhostFloor.getInstance().drainRefused()) {
            this.grimCells.remove(r.cell().asLong());
            this.ghostRefused++;
            if (BepSettings.debug()) {
                this.info(
                    "ghost: REFUSED %s seq %d - %s (%d this activation)",
                    new Object[]{
                        r.cell().toShortString(),
                        r.sequence(),
                        this.mc.world.getBlockState(r.cell()).isAir()
                            ? "Grim cancelled the placement"
                            : "the server placed it: a real block is there now",
                        this.ghostRefused
                    }
                );
            }
        }
    }

    @EventHandler
    private void onGhostCollisionShape(CollisionShapeEvent event) {
        if ((Boolean)this.ghostFloor.get() && (Boolean)this.bounce.get() && this.isActive() && this.mc.player != null && this.mc.world != null) {
            if (this.grimCells.contains(event.pos.asLong()) && event.shape != null && event.shape.isEmpty()) {
                event.shape = VoxelShapes.fullCube();
            }
        }
    }

    private boolean overGap(BlockPos feet) {
        for (int d = 1; d <= this.ghostFloorGap.get(); d++) {
            BlockPos p = feet.down(d);
            if (this.mc.world.getBlockState(p).isSolidBlock(this.mc.world, p)) {
                return false;
            }
        }

        return true;
    }

    private void serviceGlideHold() {
        if (this.holdActive) {
            if (!this.ownsHold()) {
                this.holdActive = false;
            } else {
                this.holdTicks++;
                if (this.holdTicks > this.maxHold) {
                    this.maxHold = this.holdTicks;
                }

                boolean free = this.clearHeld && this.redeployLegalNow();
                if (free || this.exposed || !this.enabled() || this.holdTicks > 12) {
                    if (free) {
                        this.clearsPlaced++;
                    } else {
                        this.clearsLetGo++;
                    }

                    if (BepSettings.debug() && this.holdTicks > 1) {
                        this.info(
                            "Held a glide clear %d tick(s)%s (clear delay ~%d ticks).",
                            new Object[]{
                                this.holdTicks - 1,
                                free ? "" : (this.exposed ? " and let it go, Grim already had it" : " and let it go unplaced"),
                                this.persistMedian()
                            }
                        );
                    }

                    this.releaseGlideClear();
                }
            }
        }
    }

    private boolean redeployLegalNow() {
        if (this.mc.player.isOnGround() || this.airTicks < 2 || this.preTick - this.glideStartTick < 2) {
            return false;
        } else {
            return !this.chestMode ? true : this.lastGroundTick > this.glideStartTick && this.swapInGate() == ElytraBounce.SwapGate.READY;
        }
    }

    private void releaseGlideClear() {
        this.holdActive = false;
        this.exposed = false;
        this.holdTicks = 0;
        ChestSwapGlide.releaseClearHold(this);
        if (this.clearHeld) {
            this.clearHeld = false;
            if (this.mc.player != null && this.mc.player.isGliding()) {
                this.mc.player.stopGliding();
            }
        }
    }

    private void dropGlideHold() {
        this.holdsClears = false;
        this.releaseGlideClear();
    }

    public static boolean onPingMainThread(int id) {
        ElytraBounce efly = instance;
        return efly != null && efly.holdPong(id);
    }

    private boolean holdPong(int id) {
        if (!this.isActive() && this.holdActive) {
            this.dropGlideHold();
        }

        return this.holdActive && ChestSwapGlide.keepPong(this, id);
    }

    public static void beforeTeleportApplied(PlayerPositionLookS2CPacket packet) {
        ElytraBounce efly = instance;
        if (efly != null) {
            efly.onTeleportApplied(packet);
        }
    }

    private void onTeleportApplied(PlayerPositionLookS2CPacket packet) {
        ChestSwapGlide.flushHeldPongs();
        this.pauseAutoPitch("teleport");
        if (this.ownsHold() && this.clearHeld && !this.exposed) {
            this.exposed = true;
            this.exposures++;
        }

        if (this.isActive()) {
            if (this.mc.getNetworkHandler() == null || this.mc.getNetworkHandler().isLoaded()) {
                this.teleports++;
                boolean grim = packet.teleportId() < 0;
                if (grim) {
                    this.grimSetbacks++;
                    BlockPos anchor = GhostFloor.getInstance().reset();
                    if (anchor != null) {
                        this.ghostFloorY = anchor.getY() + 1;
                    }
                }

                if (BepSettings.debug()) {
                    this.logTeleport(packet, grim);
                }

                if ((Boolean)this.bounce.get() && (Integer)this.setbackPause.get() > 0) {
                    this.setbackTicks = (Integer)this.setbackPause.get();
                }

                if ((Boolean)this.bounce.get() && (Boolean)this.walkAfterSetback.get()) {
                    this.walkPending = true;
                }
            }
        }
    }

    private void logTeleport(PlayerPositionLookS2CPacket packet, boolean grim) {
        if (this.mc.player != null) {
            Set<PositionFlag> relatives = packet.relatives();
            Vec3d target = packet.change().position();
            double tx = relatives.contains(PositionFlag.X) ? this.mc.player.getX() + target.x : target.x;
            double ty = relatives.contains(PositionFlag.Y) ? this.mc.player.getY() + target.y : target.y;
            double tz = relatives.contains(PositionFlag.Z) ? this.mc.player.getZ() + target.z : target.z;
            Vec3d back = this.mc.player.getEntityPos().subtract(tx, ty, tz);
            Vec3d delta = packet.change().deltaMovement();
            String velocity = !relatives.contains(PositionFlag.DELTA_X)
                    && !relatives.contains(PositionFlag.DELTA_Y)
                    && !relatives.contains(PositionFlag.DELTA_Z)
                ? (delta.lengthSquared() == 0.0 ? "zeroed" : String.format("set to %.2f b/t", delta.length()))
                : "kept";
            String hold = this.holdActive ? (this.clearHeld ? "clear held " + this.holdTicks + " ticks" : "clear arriving") : "no clear held";
            String worn = isGlider(this.mc.player.getEquippedStack(EquipmentSlot.CHEST)) ? "elytra worn" : "chest armour worn";
            this.warning(
                "Server teleport #%d (%s): %.1f blocks behind the client (dx %.1f, dy %.1f, dz %.1f), velocity %s | %d ticks in the air, %d since the deploy, %s, %s, %s.",
                new Object[]{
                    packet.teleportId(),
                    grim ? "Grim setback" : "vanilla: moved too quickly or wrongly",
                    back.length(),
                    back.x,
                    back.y,
                    back.z,
                    velocity,
                    this.airTicks,
                    this.preTick - this.glideStartTick,
                    hold,
                    worn,
                    this.enabled() ? "bouncing" : (this.mining ? "mining the line" : (this.paused ? "obstacle passing" : "not bouncing"))
                }
            );
        }
    }

    private String stats() {
        return String.format(
            "Bounce: %d deploys, %d clears placed, %d let go, %d exposed, hold max %d ticks, %d swaps refused, %d teleports (%d Grim setbacks), clear delay ~%d ticks.",
            this.deploys,
            this.clearsPlaced,
            this.clearsLetGo,
            this.exposures,
            this.maxHold,
            this.swapsRefused,
            this.teleports,
            this.grimSetbacks,
            this.persistMedian()
        );
    }

    public static boolean onGlideClearApplied() {
        ElytraBounce efly = instance;
        if (efly != null && efly.ownsHold()) {
            efly.clearHeld = true;
            if (!efly.exposed && efly.holdPingId != Integer.MIN_VALUE && ChestSwapGlide.wasPongSent(efly.holdPingId)) {
                efly.exposed = true;
                efly.exposures++;
                if (BepSettings.debug()) {
                    efly.info("The server's glide clear arrived behind its own pong - applying it at the tick head.", new Object[0]);
                }
            }

            return true;
        } else {
            return false;
        }
    }

    public static boolean holdsGlideClear() {
        ElytraBounce efly = instance;
        return efly != null && efly.ownsHold();
    }

    private boolean ownsHold() {
        return this.holdActive && ChestSwapGlide.ownsClearHold(this);
    }

    private void addPersistSample(int persist) {
        if (persist >= 2 && persist <= 40) {
            this.persistRing[this.persistCount % 12] = persist;
            this.persistCount++;
        }
    }

    private int persistMedian() {
        int n = Math.min(this.persistCount, 12);
        if (n == 0) {
            return 0;
        } else {
            int[] sorted = Arrays.copyOf(this.persistRing, n);
            Arrays.sort(sorted);
            return sorted[n / 2];
        }
    }

    private void updateAutoPitch() {
        if (this.refreshAutoPitchContext()) {
            if (this.solveCooldown > 0) {
                this.solveCooldown--;
            } else if (this.mc.player.isOnGround()) {
                BouncePlanCache.Request<ElytraBounce.AutoPitchKey> request = this.pitchPlans.request();
                if (request != null) {
                    try {
                        MeteorExecutor.execute(() -> {
                            try {
                                ElytraBounce.AutoPitchKey key = request.key();
                                BounceSolver.Plan solved = BounceSolver.solve(key.headroom(), key.schedule(), key.physics());
                                this.mc.execute(() -> {
                                    try {
                                        boolean current = this.pitchPlans.complete(request, solved);
                                        if (solved != null && this.isActive()) {
                                            this.solvedPlans.put(request.key(), solved);
                                            if (current) {
                                                this.flyingPlan = solved;
                                            } else if (request.key().equals(this.pitchKey) && this.mc.player != null && this.mc.world != null) {
                                                this.pitchPlans.publish(this.mc.player, this.mc.world, this.pitchKey, solved);
                                                this.flyingPlan = solved;
                                            }
                                        }
                                    } catch (RuntimeException var4x) {
                                        this.failAutoPitch(request);
                                    }
                                });
                            } catch (RuntimeException var4) {
                                this.mc.execute(() -> this.failAutoPitch(request));
                            }
                        });
                    } catch (RuntimeException var3) {
                        this.failAutoPitch(request);
                    }
                }
            }
        }
    }

    private boolean refreshAutoPitchContext() {
        if ((Boolean)this.autoPitch.get()
            && (Boolean)this.bounce.get()
            && (Boolean)this.lockPitch.get()
            && this.enabled()
            && this.mc.world != null
            && !this.mc.player.getAbilities().allowFlying) {
            if (this.pitchPlayer != this.mc.player || this.pitchWorld != this.mc.world) {
                this.resetAutoPitch("land to calibrate");
                this.pitchPlayer = this.mc.player;
                this.pitchWorld = this.mc.world;
            }

            if (!this.mc.player.horizontalCollision
                && !this.mc.options.backKey.isPressed()
                && !this.mc.options.leftKey.isPressed()
                && !this.mc.options.rightKey.isPressed()) {
                BounceEnvironment.Snapshot snapshot = BounceEnvironment.capture(this.mc.player, this.mc.world, this.pitchSurface);
                if (!snapshot.supported()) {
                    this.pauseAutoPitch(snapshot.unsupportedReason());
                    return false;
                } else {
                    this.pitchSurface = snapshot.surface();
                    if (this.mc.player.isOnGround()) {
                        double horizon = BounceEnvironment.requiredHeadroomHorizon(snapshot.physics());
                        BounceGeometry.Clearance clearance = BounceGeometry.measure(this.mc.player, this.mc.world, horizon);
                        if (!clearance.supported()) {
                            this.pauseAutoPitch(clearance.unsupportedReason());
                            return false;
                        }

                        double headroom = clearance.reachesHorizon() ? Double.POSITIVE_INFINITY : BounceSolver.bandHeadroom(clearance.rise());
                        if (this.pitchKey == null
                            || !this.pitchKey.physics().equals(snapshot.physics())
                            || this.pitchKey.schedule() != (Boolean)this.pitchSchedule.get()
                            || this.pitchKey.chestMode() != (Boolean)this.fakeFly.get()
                            || !sameHeadroom(this.pitchKey.headroom(), headroom)) {
                            this.pitchKey = new ElytraBounce.AutoPitchKey(
                                snapshot.physics(), headroom, (Boolean)this.pitchSchedule.get(), (Boolean)this.fakeFly.get()
                            );
                        }

                        BounceSolver.Plan known = this.solvedPlans.get(this.pitchKey);
                        if (known != null) {
                            this.pitchPlans.publish(this.mc.player, this.mc.world, this.pitchKey, known);
                            this.flyingPlan = known;
                        } else {
                            this.pitchPlans.update(this.mc.player, this.mc.world, this.pitchKey);
                        }
                    } else if (this.pitchKey == null
                        || !this.pitchKey.physics().equals(snapshot.physics())
                        || this.pitchKey.schedule() != (Boolean)this.pitchSchedule.get()
                        || this.pitchKey.chestMode() != (Boolean)this.fakeFly.get()) {
                        this.pauseAutoPitch("land to recalibrate");
                        return false;
                    }

                    this.pitchStatus = this.solveCooldown > 0 ? "solve retry" : "solving";
                    return true;
                }
            } else {
                this.pauseAutoPitch("turning or obstructed");
                return false;
            }
        } else {
            this.pauseAutoPitch("paused");
            return false;
        }
    }

    private static boolean sameHeadroom(double a, double b) {
        return a == b || Double.isFinite(a) && Double.isFinite(b) && Math.abs(a - b) < 0.05;
    }

    private void pauseAutoPitch(String reason) {
        this.pitchStatus = reason;
    }

    private void resetAutoPitch(String reason) {
        this.pitchPlans.invalidate();
        this.solvedPlans.clear();
        this.pitchKey = null;
        this.pitchSurface = null;
        this.solveCooldown = 0;
        this.pitchPlayer = this.pitchWorld = null;
        this.flyingPlan = null;
        this.pitchStatus = reason;
    }

    private void failAutoPitch(BouncePlanCache.Request<ElytraBounce.AutoPitchKey> request) {
        if (this.pitchPlans.fail(request)) {
            if (this.isActive() && request.key().equals(this.pitchKey)) {
                this.solveCooldown = 20;
                this.pitchStatus = "solve retry";
                if (BepSettings.debug()) {
                    this.warning("Auto-pitch solve failed; retrying after 20 supported ticks.", new Object[0]);
                }
            }
        }
    }

    private BounceSolver.Plan currentPitchPlan() {
        return this.pitchPlans.plan(this.mc.player, this.mc.world, this.pitchKey);
    }

    private float effectivePitch() {
        BounceSolver.Plan plan = this.flyingPlan;
        return this.autoPitch.get() && plan != null ? plan.pitchAt(this.ticksSinceJump) : ((Double)this.pitch.get()).floatValue();
    }

    public String getInfoString() {
        if (this.mining && (Boolean)this.bounce.get()) {
            return Lang.tr("mining");
        } else if (this.chestMode && this.holding && (Boolean)this.bounce.get()) {
            return Lang.tr("holding");
        } else if ((Boolean)this.bounce.get() && (Boolean)this.lockPitch.get() && (Boolean)this.autoPitch.get()) {
            BounceSolver.Plan plan = this.currentPitchPlan();
            boolean held = plan == null;
            if (held) {
                plan = this.flyingPlan;
            }

            if (plan == null) {
                return Lang.f("manual: %s", Lang.tr(this.pitchStatus));
            } else {
                float lo = plan.minPitch();
                float hi = plan.maxPitch();
                String angle = hi - lo < 0.5F ? String.format("%.0f\u00b0", hi) : String.format("%.0f-%.0f\u00b0", lo, hi);
                return Lang.f("%s~%.0f b/s @ %s", held ? Lang.tr("held") + " " : "", plan.speed, angle);
            }
        } else {
            return null;
        }
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        if (event.packet instanceof CommonPingS2CPacket ping) {
            this.lastPingId = ping.getParameter();
        } else if (!(event.packet instanceof EntityTrackerUpdateS2CPacket data)) {
            if (event.packet instanceof InventoryS2CPacket sync && sync.syncId() == 0 && !event.isCancelled()) {
                this.resyncTick = -1;
            }
        } else if (this.holdsClears && this.mc.player != null && data.id() == this.mc.player.getId() && this.mc.player.isGliding()) {
            int flagsId = EntitySyncedDataAccessor.bephax$sharedFlags().id();

            for (SerializedEntry<?> value : data.trackedValues()) {
                if (value.id() == flagsId && value.value() instanceof Byte flags && (flags & 128) == 0) {
                    if (ChestSwapGlide.claimClearHold(this)) {
                        this.clearArrivalTick = this.preTick;
                        this.holdPingId = this.lastPingId;
                        this.holdActive = true;
                    }
                    break;
                }
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.persistCount = 0;
        this.mining = false;
        this.mineTarget = null;
        this.mineTicks = 0;
        this.ghostFloorY = -1;
        this.ghostHoldsLook = false;
        this.ghostLevel = null;
        this.grimCells.clear();
        GhostFloor.getInstance().release();
        this.resetAutoPitch("disconnected");
        this.holdsClears = false;
        this.holdActive = false;
        this.clearHeld = false;
        this.exposed = false;
        this.holdTicks = 0;
        this.clearArrivalTick = -1;
        ChestSwapGlide.releaseClearHold(this);
        this.atomicOutPending = false;
        this.outAtSendPending = false;
        this.resyncTick = -1;
    }

    private void restoreKillAura() {
        if (this.killAuraUserState != null) {
            if (this.killAura != null && this.killAura.isActive() != this.killAuraUserState) {
                this.killAura.toggle();
            }

            this.killAuraUserState = null;
        }
    }

    public boolean enabled() {
        return this.isActive()
            && !this.paused
            && this.setbackTicks == 0
            && !ElytraBounce.Deferred.quiet
            && this.mc.player != null
            && (this.chestMode ? !this.holding : isGlider(this.mc.player.getEquippedStack(EquipmentSlot.CHEST)));
    }

    /** True while the bounce is flying with its chest/elytra pair held in the main hand. */
    public static boolean ownsElytraHand() {
        ElytraBounce bounce = instance;
        return bounce != null
            && bounce.enabled()
            && bounce.chestMode
            && (Boolean)bounce.bounce.get()
            && bounce.mc.player != null
            && bounce.pairHand(bounce.mc.player.getEquippedStack(EquipmentSlot.CHEST)) == Hand.MAIN_HAND;
    }

    public boolean isFreePitchEnabled() {
        return this.enabled() && (Boolean)this.bounce.get() && (Boolean)this.lockPitch.get() && (Boolean)this.freePitch.get();
    }

    public boolean isBounceRenderStabilized() {
        return this.enabled() && (Boolean)this.bounce.get() && (Boolean)this.lockPitch.get();
    }

    public boolean shouldAutoJump() {
        return (Boolean)this.bounce.get();
    }

    public static boolean isQuietInput() {
        return ElytraBounce.Deferred.quiet;
    }

    private void updateJumpKey() {
        boolean prev = this.jumpKeyDown;
        boolean ground = this.mc.player.isOnGround();
        boolean flying = this.mc.player.isGliding();
        if (!this.enabled() || !this.shouldAutoJump()) {
            this.jumpKeyDown = false;
        } else if (ground) {
            this.jumpKeyDown = true;
        } else if (flying) {
            this.jumpKeyDown = false;
        } else {
            boolean edge = !prev;
            if (edge && this.chestMode) {
                ElytraBounce.SwapGate gate = this.swapInGate();
                if (gate == ElytraBounce.SwapGate.CONFLICT && this.deployDefer < 2) {
                    edge = false;
                    this.deployDefer++;
                } else if (gate == ElytraBounce.SwapGate.WAIT) {
                    edge = false;
                } else {
                    this.deployDefer = 0;
                }
            } else if (edge) {
                this.deployDefer = 0;
            }

            this.jumpKeyDown = edge;
        }

        this.deployEdge = this.jumpKeyDown && !prev && !ground && !flying;
        if (this.deployEdge && !this.chestMode) {
            this.glideStartTick = this.preTick;
            this.deploys++;
        }
    }

    public boolean isJumpKeyForcedDown() {
        return this.jumpKeyDown;
    }

    public static boolean ownsJumpKey() {
        ElytraBounce efly = instance;
        return efly != null && efly.enabled() && efly.shouldAutoJump();
    }

    public static boolean vetoesFallFlyingStart() {
        ElytraBounce efly = instance;
        return efly != null
            && efly.chestMode
            && efly.isActive()
            && (Boolean)efly.bounce.get()
            && !efly.deployEdge
            && MeteorClient.mc.player != null
            && !MeteorClient.mc.player.getAbilities().allowFlying
            && !recastRecovering();
    }

    private static boolean recastRecovering() {
        ElytraRecast recast = (ElytraRecast)Modules.get().get(ElytraRecast.class);
        return recast != null && recast.isActive() && recast.isRecovering();
    }

    private void updateChestHold() {
        this.chestMode = (Boolean)this.fakeFly.get();
        if (this.chestMode && (Boolean)this.bounce.get()) {
            ItemStack chest = this.mc.player.getEquippedStack(EquipmentSlot.CHEST);
            ElytraBounce.Problem problem = this.chestModeProblem(chest);
            if (problem != null && !problem.askServer() && !this.paused && this.repointToPair(chest)) {
                problem = this.chestModeProblem(chest);
            }

            if (problem != null) {
                if (problem.askServer()) {
                    if (!this.paused) {
                        this.requestResync(problem.message());
                    }
                } else if (isGlider(chest)
                    && !isChestArmor(this.mc.player.getMainHandStack())
                    && !isChestArmor(this.mc.player.getOffHandStack())
                    && !this.paused
                    && this.preTick - this.lastClickSwapTick >= 40) {
                    this.lastClickSwapTick = this.preTick;
                    new ElytraBounce.Deferred(2, true, () -> {
                        ItemStack worn = this.mc.player.getEquippedStack(EquipmentSlot.CHEST);
                        if (isGlider(worn) && !isChestArmor(this.mc.player.getMainHandStack()) && !isChestArmor(this.mc.player.getOffHandStack())) {
                            this.swapChestSafely();
                        }
                    });
                }

                if (!problem.message().equals(this.holdReason)) {
                    this.warning(problem.message(), new Object[0]);
                }

                this.holding = true;
                this.holdReason = problem.message();
            } else if (this.resyncInFlight() && !isGlider(chest)) {
                this.holding = true;
            } else {
                if (this.holding && this.holdReason != null) {
                    this.info("Chestplate mode resumed.", new Object[0]);
                }

                this.holding = false;
                this.holdReason = null;
            }
        } else {
            this.holding = false;
            this.holdReason = null;
        }
    }

    private ElytraBounce.Problem chestModeProblem(ItemStack chest) {
        Hand hand = this.pairHand(chest);
        if (hand != null) {
            ItemStack glider = isGlider(chest) ? chest : this.mc.player.getStackInHand(hand);
            if (glider.willBreakNextUse()) {
                return new ElytraBounce.Problem("Chestplate mode: the elytra is spent - holding until it is repaired or replaced.", false);
            } else if (ChestSwapReconciler.binding(chest)) {
                return new ElytraBounce.Problem("Chestplate mode: the worn chest piece has Curse of Binding and cannot be swapped - holding.", false);
            } else {
                return ChestSwapReconciler.binding(this.mc.player.getStackInHand(hand))
                    ? new ElytraBounce.Problem("Chestplate mode: the held chest piece has Curse of Binding and would prevent the next swap - holding.", false)
                    : null;
            }
        } else {
            return !isGlider(chest) || !isGlider(this.mc.player.getMainHandStack()) && !isGlider(this.mc.player.getOffHandStack())
                ? new ElytraBounce.Problem(
                    "Chestplate mode: hold the elytra in a hand with a chestplate worn, or the other way round - holding until it is.", false
                )
                : new ElytraBounce.Problem(
                    "Chestplate mode: the client shows an elytra worn and another in hand with no chest piece - asking the server which is right, holding until a chest piece is in a hand.",
                    true
                );
        }
    }

    private Hand pairHand(ItemStack chest) {
        boolean gliderOn = isGlider(chest);
        if (!gliderOn && !isChestArmor(chest)) {
            return null;
        } else {
            for (Hand hand : Hand.values()) {
                if (isCounterpart(gliderOn, this.mc.player.getStackInHand(hand))) {
                    return hand;
                }
            }

            return null;
        }
    }

    private static boolean isCounterpart(boolean gliderOn, ItemStack held) {
        return gliderOn ? isChestArmor(held) : isGlider(held) && isChestEquippable(held);
    }

    private boolean repointToPair(ItemStack chest) {
        boolean gliderOn = isGlider(chest);
        if (!gliderOn && !isChestArmor(chest)) {
            return false;
        } else if (this.preTick - this.lastRepointTick >= 20
            && !ElytraBounce.Deferred.quiet
            && !this.mc.player.isUsingItem()
            && this.mc.getNetworkHandler() != null) {
            SwapManager swaps = SwapManager.getInstance();
            if (!swaps.isForeignSession(this, 0) && !swaps.isActionConflictTick()) {
                PlayerInventory inventory = this.mc.player.getInventory();
                int slot = -1;
                if (PlayerInventory.isValidHotbarIndex(this.pairSlot) && isCounterpart(gliderOn, inventory.getStack(this.pairSlot))) {
                    slot = this.pairSlot;
                }

                for (int i = 0; slot < 0 && i < PlayerInventory.getHotbarSize(); i++) {
                    if (isCounterpart(gliderOn, inventory.getStack(i))) {
                        slot = i;
                    }
                }

                if (slot < 0) {
                    return false;
                } else if (!InventoryManager.getInstance().setSlotForced(slot)) {
                    return false;
                } else {
                    this.lastRepointTick = this.preTick;
                    ((PlayerInventoryAccessor)inventory).setSelectedSlot(slot);
                    if (BepSettings.debug()) {
                        this.info("Chestplate mode: hotbar slot %d re-selected for the %s.", new Object[]{slot + 1, gliderOn ? "chest piece" : "elytra"});
                    }

                    return true;
                }
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    private static boolean handUsable(Hand hand) {
        return ChestSwapReconciler.handUsable(hand);
    }

    private ElytraBounce.SwapGate swapInGate() {
        if (!ChestSwapReconciler.get().ready()) {
            return ElytraBounce.SwapGate.WAIT;
        } else {
            ItemStack chest = this.mc.player.getEquippedStack(EquipmentSlot.CHEST);
            if (isGlider(chest)) {
                return ElytraBounce.SwapGate.READY;
            } else {
                Hand hand = this.pairHand(chest);
                if (hand != null && ChestSwapReconciler.canSwap(hand) && !this.resyncInFlight()) {
                    return SwapManager.getInstance().isActionConflictTick() ? ElytraBounce.SwapGate.CONFLICT : ElytraBounce.SwapGate.READY;
                } else {
                    return ElytraBounce.SwapGate.WAIT;
                }
            }
        }
    }

    private void updateChestMode() {
        this.atomicOutPending = false;
        this.outAtSendPending = false;
        if (this.chestMode && (Boolean)this.bounce.get() && this.isActive() && !this.resyncInFlight()) {
            ItemStack chest = this.mc.player.getEquippedStack(EquipmentSlot.CHEST);
            Hand hand = this.pairHand(chest);
            if (hand != null && handUsable(hand)) {
                boolean gliderOn = isGlider(chest);
                if (this.deployEdge && this.enabled()) {
                    if (gliderOn || this.sendSwap(hand, false)) {
                        this.glideStartTick = this.preTick;
                        this.glideStartNanos = System.nanoTime();
                        this.atomicOutPending = true;
                        this.deploys++;
                    }
                } else if (gliderOn && this.preTick - this.lastOutTick >= 2) {
                    if (this.paused) {
                        this.outAtSendPending = true;
                    } else if (this.sendSwap(hand, true)) {
                        this.pendingSwapTick = this.preTick;
                    }
                }
            }
        }
    }

    public static void beforeSendPosition() {
        if (instance != null) {
            instance.onBeforeSendPosition();
        }
    }

    private void onBeforeSendPosition() {
        boolean atomic = this.atomicOutPending;
        boolean paced = this.outAtSendPending;
        this.atomicOutPending = false;
        this.outAtSendPending = false;
        if (atomic || paced) {
            if (this.mc.player != null && this.chestMode && this.isActive()) {
                if (!atomic || paced || this.mc.player.isGliding()) {
                    ItemStack chest = this.mc.player.getEquippedStack(EquipmentSlot.CHEST);
                    if (isGlider(chest)) {
                        Hand hand = this.pairHand(chest);
                        if (hand != null && handUsable(hand)) {
                            if (this.sendSwap(hand, true)) {
                                this.pendingSwapTick = this.preTick;
                            }
                        }
                    }
                }
            }
        }
    }

    private boolean sendSwap(Hand hand, boolean out) {
        int sequence = ChestSwapReconciler.get().swap(hand, message -> this.warning(message, new Object[0]), () -> this.swapsRefused++);
        if (sequence < 0) {
            return false;
        } else {
            if (out) {
                this.lastOutTick = this.preTick;
            }

            return true;
        }
    }

    private void equipChestAfterStop() {
        if (!this.isActive()) {
            ItemStack chest = this.mc.player.getEquippedStack(EquipmentSlot.CHEST);
            if (isGlider(chest)) {
                Hand hand = this.pairHand(chest);
                if (hand != null && !ChestSwapReconciler.binding(chest) && !ChestSwapReconciler.binding(this.mc.player.getStackInHand(hand))) {
                    if (teardownWaits(
                        ChestSwapReconciler.get().ready(), handUsable(hand), this.mc.player.isUsingItem(), SwapManager.getInstance().isActionConflictTick()
                    )) {
                        new ElytraBounce.Deferred(1, false, this::equipChestAfterStop);
                    } else {
                        if (!this.sendSwap(hand, true)) {
                            this.warning("Chestplate mode: the final equipment swap could not run; leaving the current chest item equipped.", new Object[0]);
                        }
                    }
                } else {
                    this.warning("Chestplate mode: no removable chestplate pair is available for the final swap; leaving the elytra equipped.", new Object[0]);
                }
            }
        }
    }

    static boolean teardownWaits(boolean ready, boolean handUsable, boolean usingItem, boolean actionConflict) {
        return !ready || !handUsable || usingItem || actionConflict;
    }

    private boolean resyncInFlight() {
        int sent = this.resyncTick;
        return sent >= 0 && this.preTick - sent <= 60;
    }

    private void requestResync(String why) {
        if (!this.resyncInFlight() && this.preTick - this.lastResyncTick >= 100) {
            if (this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler
                && this.mc.player.playerScreenHandler.getCursorStack().isEmpty()
                && this.mc.getNetworkHandler() != null) {
                this.lastResyncTick = this.preTick;
                this.resyncTick = this.preTick;
                if (BepSettings.debug()) {
                    this.info("Chestplate mode: " + why + " - asking the server for the inventory.", new Object[0]);
                }

                new ElytraBounce.Deferred(
                    2,
                    true,
                    () -> {
                        if (this.mc.player != null
                            && this.mc.getNetworkHandler() != null
                            && this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler
                            && this.mc.player.playerScreenHandler.getCursorStack().isEmpty()) {
                            this.mc
                                .getNetworkHandler()
                                .sendPacket(
                                    new ClickSlotC2SPacket(
                                        this.mc.player.playerScreenHandler.syncId,
                                        this.mc.player.playerScreenHandler.getRevision() - 1,
                                        (short)-999,
                                        (byte)0,
                                        SlotActionType.PICKUP,
                                        Int2ObjectMaps.emptyMap(),
                                        ItemStackHash.EMPTY
                                    )
                                );
                        } else {
                            this.resyncTick = -1;
                            this.lastResyncTick = this.preTick - 100;
                        }
                    }
                );
            }
        }
    }

    private static boolean isGlider(ItemStack stack) {
        return stack.contains(DataComponentTypes.GLIDER);
    }

    private static boolean isChestEquippable(ItemStack stack) {
        EquippableComponent equippable = (EquippableComponent)stack.get(DataComponentTypes.EQUIPPABLE);
        return equippable != null && equippable.swappable() && equippable.slot() == EquipmentSlot.CHEST;
    }

    private static boolean isChestArmor(ItemStack stack) {
        return isChestEquippable(stack) && !isGlider(stack);
    }

    private void updateElytraToggle() {
        if (!this.chestMode && (Boolean)this.toggleElytra.get() && !(Boolean)this.fakeFly.get() && !this.elytraToggled) {
            if (isGlider(this.mc.player.getEquippedStack(EquipmentSlot.CHEST))) {
                this.elytraToggled = true;
            } else if (this.toggleAttempts < 2) {
                this.toggleAttempts++;
                new ElytraBounce.Deferred(2, true, () -> {
                    if (this.isActive() && !isGlider(this.mc.player.getEquippedStack(EquipmentSlot.CHEST))) {
                        this.swapChestSafely();
                    }
                });
            }
        }
    }

    private void swapChestSafely() {
        ChestSwap swap = (ChestSwap)Modules.get().get(ChestSwap.class);
        ItemStack chest = this.mc.player.getEquippedStack(EquipmentSlot.CHEST);
        if (ChestSwapReconciler.binding(chest)) {
            this.warning("Chestplate mode: the worn chest piece has Curse of Binding and cannot be swapped.", new Object[0]);
        } else {
            Setting<?> setting = swap.settings.get("chestplate");
            if (setting != null && setting.get() instanceof Chestplate preference) {
                List<ItemStack> items = this.mc.player.getInventory().getMainStacks();
                List pieces = items.stream()
                    .map(
                        stack -> new ElytraBounce.SwapPiece(
                            isGlider(stack), stack.isOf(Items.DIAMOND_CHESTPLATE), stack.isOf(Items.NETHERITE_CHESTPLATE)
                        )
                    )
                    .toList();
                EquippableComponent worn = (EquippableComponent)chest.get(DataComponentTypes.EQUIPPABLE);
                int pick = chestSwapPick(
                    isGlider(chest), worn != null && worn.slot().getIndex() == EquipmentSlot.CHEST.getIndex(), preference, pieces
                );
                if (pick >= 0 && ChestSwapReconciler.binding(items.get(pick))) {
                    this.warning("Chestplate mode: ChestSwap would equip a piece with Curse of Binding; leaving the chest slot as it is.", new Object[0]);
                } else {
                    swap.swap();
                }
            } else {
                this.warning("Chestplate mode: cannot determine ChestSwap's selected chestplate; leaving the chest slot as it is.", new Object[0]);
            }
        }
    }

    static int chestSwapPick(boolean wornGlider, boolean wornChestEquipment, Chestplate preference, List<ElytraBounce.SwapPiece> items) {
        if (wornGlider) {
            return chestplatePick(preference, items);
        } else if (wornChestEquipment) {
            return gliderPick(items);
        } else {
            int plate = chestplatePick(preference, items);
            return plate >= 0 ? plate : gliderPick(items);
        }
    }

    private static int chestplatePick(Chestplate preference, List<ElytraBounce.SwapPiece> items) {
        int pick = -1;

        for (int i = 0; i < items.size(); i++) {
            ElytraBounce.SwapPiece piece = items.get(i);

            boolean preferred = switch (preference) {
                case Diamond, PreferDiamond -> piece.diamond();
                case Netherite, PreferNetherite -> piece.netherite();
                default -> throw new MatchException(null, null);
            };
            if (preferred) {
                return i;
            }
            boolean alternate = switch (preference) {
                case PreferDiamond -> piece.netherite();
                case PreferNetherite -> piece.diamond();
                default -> false;
            };
            if (alternate) {
                pick = i;
            }
        }

        return pick;
    }

    private static int gliderPick(List<ElytraBounce.SwapPiece> items) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).glider()) {
                return i;
            }
        }

        return -1;
    }

    @EventHandler
    private void onPlaySound(PlaySoundEvent event) {
        if (this.chestMode) {
            for (Identifier identifier : List.of(
                Identifier.of("minecraft:item.armor.equip_generic"),
                Identifier.of("minecraft:item.armor.equip_netherite"),
                Identifier.of("minecraft:item.armor.equip_elytra"),
                Identifier.of("minecraft:item.armor.equip_diamond"),
                Identifier.of("minecraft:item.armor.equip_gold"),
                Identifier.of("minecraft:item.armor.equip_iron"),
                Identifier.of("minecraft:item.armor.equip_chain"),
                Identifier.of("minecraft:item.armor.equip_leather"),
                Identifier.of("minecraft:item.elytra.flying")
            )) {
                if (identifier.equals(event.sound.getId())) {
                    event.cancel();
                    break;
                }
            }
        }
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if ((Boolean)this.avoidPortalTraps.get() && (Boolean)this.highwayObstaclePasser.get()) {
            int scanY = this.highwayCaptured ? this.targetY : this.mc.player.getBlockY();
            ChunkPos pos = event.chunk().getPos();
            BlockPos centerPos = pos.getCenterAtY(scanY);
            Vec3d moveDir = Utils.yawToDirection((Double)this.yaw.get());
            double distanceToHighway = Utils.distancePointToDirection(Vec3d.of(centerPos), moveDir, this.mc.player.getEntityPos());
            if (!(distanceToHighway > 21.0)) {
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        for (int y = scanY; y < scanY + 3; y++) {
                            BlockPos position = new BlockPos(pos.x * 16 + x, y, pos.z * 16 + z);
                            if (!(
                                    Utils.distancePointToDirection(Vec3d.of(position), moveDir, this.mc.player.getEntityPos())
                                        > ((Integer)this.portalScanWidth.get()).intValue()
                                )
                                && this.mc.world.getBlockState(position).getBlock().equals(Blocks.NETHER_PORTAL)) {
                                BlockPos posBehind = position.add((int)Math.round(moveDir.x), 0, (int)Math.round(moveDir.z));
                                if ((
                                        this.mc.world.getBlockState(posBehind).isSolidBlock(this.mc.world, posBehind)
                                            || this.mc.world.getBlockState(posBehind).getBlock() == Blocks.NETHER_PORTAL
                                    )
                                    && (
                                        this.portalTrap == null
                                            || this.portalTrap.getSquaredDistance(posBehind) > 100.0
                                                && this.mc.player.getBlockPos().getSquaredDistance(posBehind)
                                                    < this.mc.player.getBlockPos().getSquaredDistance(this.portalTrap)
                                    )) {
                                    this.portalTrap = posBehind;
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private record AutoPitchKey(BounceSolver.Physics physics, double headroom, boolean schedule, boolean chestMode) {
    }

    private static final class Deferred {
        static volatile boolean quiet;
        private int ticks;
        private final boolean quietWindow;
        private final Runnable action;
        private final Object player = MeteorClient.mc.player;
        private final Object world = MeteorClient.mc.world;
        private final ConsumerListener<Pre> tickListener = new ConsumerListener<Pre>(Pre.class, this::onTick);
        private final ConsumerListener<GameLeftEvent> leftListener = new ConsumerListener<GameLeftEvent>(GameLeftEvent.class, this::onGameLeft);

        Deferred(int ticks, boolean quietWindow, Runnable action) {
            this.ticks = ticks;
            this.quietWindow = quietWindow;
            this.action = action;
            if (quietWindow) {
                quiet = true;
                if (MeteorClient.mc.player != null) {
                    MeteorClient.mc.player.setSprinting(false);
                }
            }

            MeteorClient.EVENT_BUS.subscribe(this.tickListener);
            MeteorClient.EVENT_BUS.subscribe(this.leftListener);
        }

        private void onTick(Pre event) {
            if (MeteorClient.mc.player != null
                && MeteorClient.mc.getNetworkHandler() != null
                && MeteorClient.mc.player == this.player
                && MeteorClient.mc.world == this.world
                && MeteorClient.mc.player.isAlive()) {
                if (this.quietWindow) {
                    MeteorClient.mc.player.setSprinting(false);
                }

                if (--this.ticks <= 0) {
                    try {
                        this.action.run();
                    } finally {
                        this.finish();
                    }
                }
            } else {
                this.finish();
            }
        }

        private void onGameLeft(GameLeftEvent event) {
            this.finish();
        }

        private void finish() {
            MeteorClient.EVENT_BUS.unsubscribe(this.tickListener);
            MeteorClient.EVENT_BUS.unsubscribe(this.leftListener);
            if (this.quietWindow) {
                quiet = false;
            }
        }
    }

    private static enum MineStep {
        WORKING,
        CLEARED,
        FAILED;

        private MineStep() {
        }
    }

    public static enum ObstacleMode {
        WALK,
        MINE;

        private ObstacleMode() {
        }
    }

    public static enum YawMode {
        Default("Default"),
        Highway("Highway");

        private final String title;

        private YawMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return this.title;
        }
    }

    private record Problem(String message, boolean askServer) {
    }

    private static enum SwapGate {
        READY,
        CONFLICT,
        WAIT;

        private SwapGate() {
        }
    }

    record SwapPiece(boolean glider, boolean diamond, boolean netherite) {
    }
}
