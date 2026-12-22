package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.AttackCooldownTracker;
import bep.hax.util.ChestPieces;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.ChestSwapReconciler;
import bep.hax.util.EnemyManager;
import bep.hax.util.GrimUtils;
import bep.hax.util.HotbarFetch;
import bep.hax.util.InventoryManager;
import bep.hax.util.Lang;
import bep.hax.util.RotationUtils;
import bep.hax.util.TickPacer;
import bep.hax.util.Utils;
import bep.hax.util.combat.DivePlanner;
import bep.hax.util.combat.MaceSmash;
import bep.hax.util.combat.TargetTrack;
import java.util.Set;
import bep.hax.util.InputJumpOverride;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.util.Mth;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.meteor.ActiveModulesChangedEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public class ElytraMace extends Module {
    private static final int CHEST_MENU_SLOT = 6;
    private static final int HOLD_TICKS = 2;
    private static final int MACE_STAGE_TICKS = 40;
    private static final int REARM_TICKS = 20;
    private static final int HORIZON = 40;
    private static final int APPROACH_MAX_TICKS = 200;
    private static final int RETURN_MAX_TICKS = 200;
    private static final int REPEAT_MISSES = 2;
    private static final int UNREACHABLE_TICKS = 6;
    private static final int NO_GO_TICKS = 2;
    private static final int CLICK_SLACK_TICKS = 1;
    private static final int LOW_ABORT_TICKS = 6;
    private static final int DEFAULT_LATENCY_MS = 100;
    private static final int CLEAR_GRACE_TICKS = 10;
    private static final double STRIKE_MARGIN = 0.02;
    private static final double GRIM_LAG_TOLERANCE = 0.1;
    private static final int UNKNOWN_HOLD_TICKS = 20;
    private static final double STRIKE_JITTER_MS = 60.0;
    private static final double SPIKE_HALF_LIFE_MS = 1000.0;
    private static final double SUPPORT_PROBE = 48.0;
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgDive = this.settings.createGroup("Dive");
    private final SettingGroup sgEscape = this.settings.createGroup("Escape");
    private final SettingGroup sgRender = this.settings.createGroup("Render");
    private final Setting<ElytraMace.Trigger> trigger = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("trigger"))
                        .description("Look: dives on the target below that the camera points at. Auto: dives on the nearest target below in range."))
                    .defaultValue(ElytraMace.Trigger.Look))
                .build()
        );
    private final Setting<Set<EntityType<?>>> targets = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder)((meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder)new meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder()
                        .name("targets"))
                    .description("What the dive goes for. Players by default; any mob can be added to test the dive without a second player."))
                .onlyAttackable()
                .defaultValue(new EntityType[]{EntityTypes.PLAYER})
                .build()
        );
    private final Setting<Double> lookCone = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("look-cone"))
                        .description("Degrees off the camera a target may sit and still count as looked at."))
                    .defaultValue(25.0)
                    .min(5.0)
                    .max(90.0)
                    .sliderRange(5.0, 60.0)
                    .visible(() -> this.trigger.get() == ElytraMace.Trigger.Look))
                .build()
        );
    private final Setting<Double> range = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("range"))
                    .description("Blocks from you a target is looked for."))
                .defaultValue(48.0)
                .min(8.0)
                .max(128.0)
                .sliderRange(8.0, 96.0)
                .build()
        );
    private final Setting<Double> minDrop = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("min-drop"))
                    .description("Blocks the target must be below you before a dive starts: the fall the smash is made of."))
                .defaultValue(8.0)
                .min(2.0)
                .max(64.0)
                .sliderRange(2.0, 40.0)
                .build()
        );
    private final Setting<Boolean> ignoreFriends = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("ignore-friends"))
                        .description("Never dives on a Meteor friend."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> enemiesOnly = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("enemies-only"))
                        .description("Only dives on players in the enemy list. Mobs in the target list are unaffected."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> repeat = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("repeat"))
                        .description(
                            "Keeps diving on the same target until it dies: after each hit the escape climbs, turns back onto it and dives again as soon as a pass reaches it. Two dives in a row without a hit end the run; turn the module off to break it off."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> steer = this.sgDive
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("steer"))
                        .description(
                            "Flies the approach onto the target: the look is searched every tick for the pitch whose simulated glide reaches where the target will be. Off: you fly, the module drops, strikes and escapes. Always on under ControlFly, whose steering stands down for the dive."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Double> minFall = this.sgDive
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("min-fall"))
                    .description(
                        "Server fall distance needed before the mace swings. 1.5 is where the smash starts; 4 damage per block to 3, 2 to 8, 1 beyond."
                    ))
                .defaultValue(2.0)
                .min(1.6)
                .max(30.0)
                .sliderRange(1.6, 15.0)
                .build()
        );
    private final Setting<ElytraMace.Escape> escape = this.sgEscape
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("escape"))
                        .description(
                            "Heading climbed out on from the tick after the hit. Away: on past the target, away from it. Keep: the heading flown. Back: turned round towards where the dive started."
                        ))
                    .defaultValue(ElytraMace.Escape.Away))
                .build()
        );
    private final Setting<Double> recoverPitch = this.sgEscape
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("recover-pitch"))
                    .description("Pitch flown after the hit (negative is up)."))
                .defaultValue(-45.0)
                .min(-90.0)
                .max(0.0)
                .sliderRange(-90.0, 0.0)
                .build()
        );
    private final Setting<Integer> rockets = this.sgEscape
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("rockets"))
                        .description(
                            "Rockets lit in the escape, the first as soon as the server has the glide again; with repeat, as many again in the turn back, each once the last has burnt out."
                        ))
                    .defaultValue(1))
                .min(0)
                .max(3)
                .sliderRange(0, 3)
                .build()
        );
    private final Setting<Integer> rocketSpacing = this.sgEscape
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("rocket-spacing"))
                        .description("Ticks between escape rockets."))
                    .defaultValue(20))
                .min(5)
                .max(60)
                .sliderRange(5, 60)
                .build()
        );
    private final Setting<Boolean> rocketBoost = this.sgEscape
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                    .name("rocket-boost"))
                                .description(
                                    "Turns RocketBoost on for the escape and the turn back, so their rockets climb and turn far faster. Any RocketBoost is held off from the approach to the hit: the dive is planned on vanilla glide physics."
                                ))
                            .defaultValue(false))
                        .visible(() -> (Integer)this.rockets.get() > 0))
                    .onChanged(val -> {
                        if (!val) {
                            this.unlinkBoost();
                        }
                    }))
                .build()
        );
    private final Setting<Double> recoverHeight = this.sgEscape
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("recover-height"))
                    .description("Blocks climbed above the strike before the controls are handed back, or with repeat before turning back for the next dive."))
                .defaultValue(12.0)
                .min(0.0)
                .max(64.0)
                .sliderRange(0.0, 40.0)
                .build()
        );
    private final Setting<Integer> recoverTicks = this.sgEscape
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("recover-ticks"))
                        .description("Longest the escape keeps the controls."))
                    .defaultValue(60))
                .min(10)
                .max(200)
                .sliderRange(10, 200)
                .build()
        );
    private final Setting<Sorting> sorting = this.sgGeneral
        .add(new EnumSetting.Builder<Sorting>()
            .name("sorting")
            .description("How a target is picked when several fit: Crosshair = closest to the camera, Distance = nearest, Health = lowest health.")
            .defaultValue(Sorting.CROSSHAIR)
            .build());
    private final Setting<Boolean> ignoreNakeds = this.sgGeneral
        .add(new BoolSetting.Builder()
            .name("ignore-nakeds")
            .description("Skip players wearing no armor.")
            .defaultValue(false)
            .build());
    private final Setting<Boolean> preferEnemies = this.sgGeneral
        .add(new BoolSetting.Builder()
            .name("prefer-enemies")
            .description("Pick enemy-list players before other valid targets.")
            .defaultValue(true)
            .build());
    private final Setting<Boolean> approachPath = this.sgGeneral
        .add(new BoolSetting.Builder()
            .name("approach-path")
            .description("Skip targets whose line of sight from your eyes is blocked by more than one solid block (blocks with open air around them do not count).")
            .defaultValue(true)
            .build());
    private final Setting<Boolean> overheadDive = this.sgGeneral
        .add(new BoolSetting.Builder()
            .name("overhead-dive")
            .description("Also start a dive under a low ceiling (more than 3 solid blocks above the head) even when the target is closer than min-drop below.")
            .defaultValue(true)
            .build());
    private final Setting<Boolean> autoElytra = this.sgGeneral
        .add(new BoolSetting.Builder()
            .name("auto-elytra")
            .description("While airborne without a glider, put a wearable elytra from the inventory on the chest and start gliding; the chestplate comes back on when the module is turned off.")
            .defaultValue(true)
            .build());
    private final Setting<Boolean> rocketSpeedGate = this.sgGeneral
        .add(new BoolSetting.Builder()
            .name("rocket-speed-gate")
            .description("Only plan with your attached rocket in the dive when the target moves at 60 km/h or less, and cap the planned boost at 10 ticks.")
            .defaultValue(true)
            .build());
    private final Setting<Boolean> render = this.sgRender
        .add(new BoolSetting.Builder()
            .name("render")
            .description("Shows an expanding ring at the target when a dive starts.")
            .defaultValue(false)
            .build());
    private final Setting<SettingColor> renderColor = this.sgRender
        .add(new ColorSetting.Builder()
            .name("color")
            .description("Ring color.")
            .defaultValue(new SettingColor(255, 105, 180, 200))
            .build());
    private final List<ElytraMace.TargetMarker> markers = new ArrayList<>();
    private final MaceSmash.FallLedger fall = new MaceSmash.FallLedger();
    private final TargetTrack track = new TargetTrack();
    private volatile boolean teleported;
    private ElytraMace.Phase phase = ElytraMace.Phase.IDLE;
    private LivingEntity target;
    private Vec3 diveStart;
    private Vec3 targetPos;
    private int tick;
    private int phaseTicks;
    private int airborneTicks;
    private int unreachableTicks;
    private int noGoTicks;
    private boolean pongsHeld;
    private int holdStartTick;
    private int lastHoldTicks;
    private int ticksSinceHold;
    private volatile long lastArrivalNanos;
    private volatile double arrivalSpikeMs;
    private int rearmTicks;
    private String lastProblem;
    private String lastWithheld;
    private int pairSlot = -1;
    private final HotbarFetch plateFetch = new HotbarFetch(this, this::plateFetched);
    private final HotbarFetch elytraFetch = new HotbarFetch(this, this::elytraFetched);
    private int elytraSlot = -1;
    private boolean autoEquipped;
    private int deployPhase;
    private int deployCooldown;
    private Boolean deployOwned;
    private boolean dropped;
    private ElytraMace.DeferredGliderRestore gliderRestore;
    private boolean clearSeen;
    private int clickTick;
    private long clickNanos;
    private double measuredClear;
    private double strikeY;
    private int rocketsLit;
    private int lastRocketTick;
    private int startPressTick = -1;
    private boolean redeployed;
    private boolean jumpKeyDown;
    private boolean noRocketsNoted;
    private int chainHits;
    private int chainMisses;
    private boolean boostToggledByUs;

    public ElytraMace() {
        super(
            Bep.HUNT_CATEGORY,
            "elytra-mace",
            "Mace dive from the elytra: the target's course predicted, the glide flown onto it, the server's glide flag dropped for one packet-timed smash, then straight back up and away."
        );
    }

    public boolean isFlying() {
        return this.phase != ElytraMace.Phase.IDLE;
    }

    public void onActivate() {
        AttackCooldownTracker.getInstance();
        this.phase = ElytraMace.Phase.IDLE;
        this.target = null;
        this.rearmTicks = 0;
        this.pongsHeld = true;
        this.holdStartTick = this.tick - 20;
        this.ticksSinceHold = 0;
        this.lastArrivalNanos = 0L;
        this.arrivalSpikeMs = 0.0;
        this.lastProblem = null;
        this.lastWithheld = null;
        this.noRocketsNoted = false;
        if (this.gliderRestore == null) {
            this.pairSlot = -1;
        }

        this.deployPhase = 0;
        this.deployOwned = null;
        this.deployCooldown = 0;
        this.elytraSlot = -1;
        this.autoEquipped = false;
        this.measuredClear = 0.0;
        this.teleported = false;
        this.fall.reset();
        this.track.reset();
    }

    public void onDeactivate() {
        if (this.mc.player != null
            && this.mc.level != null
            && this.mc.player.isAlive()
            && this.dropped
            && (this.phase == ElytraMace.Phase.DROP || this.phase == ElytraMace.Phase.ESCAPE)
            && !ChestSwapGlide.gliderWorn()) {
            if (this.putGliderBack()) {
                this.info("Elytra back on - press jump to glide.", new Object[0]);
            } else if (this.gliderRestore == null) {
                this.gliderRestore = new ElytraMace.DeferredGliderRestore();
            }
        }

        this.restoreChestplateOnDeactivate();
        this.letGo();
        this.phase = ElytraMace.Phase.IDLE;
        this.target = null;
        if (this.gliderRestore == null) {
            this.dropped = false;
        }

        this.fall.reset();
        this.track.reset();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (this.gliderRestore != null) {
            this.gliderRestore.stop();
        }

        this.letGo();
        this.phase = ElytraMace.Phase.IDLE;
        this.target = null;
        this.dropped = false;
        this.pairSlot = -1;
        this.deployPhase = 0;
        this.deployOwned = null;
        this.deployCooldown = 0;
        this.elytraSlot = -1;
        this.autoEquipped = false;
        this.measuredClear = 0.0;
        this.pongsHeld = true;
        this.holdStartTick = this.tick - 20;
        this.ticksSinceHold = 0;
        this.lastArrivalNanos = 0L;
        this.arrivalSpikeMs = 0.0;
        this.teleported = false;
        this.fall.reset();
        this.track.reset();
    }

    @EventHandler
    private void onActiveModulesChanged(ActiveModulesChangedEvent event) {
        RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
        if (this.boostToggledByUs && (boost == null || !boost.isActive())) {
            this.boostToggledByUs = false;
        }
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        if (event.packet instanceof ClientboundPlayerPositionPacket) {
            this.teleported = true;
        }

        long now = System.nanoTime();
        long last = this.lastArrivalNanos;
        if (last != 0L) {
            double gap = (now - last) / 1000000.0;
            this.arrivalSpikeMs = Math.max(gap, this.arrivalSpikeMs * Math.pow(0.5, gap / 1000.0));
        }

        this.lastArrivalNanos = now;
    }

    @EventHandler
    private void onPacketSent(Sent event) {
        if (event.packet instanceof ServerboundMovePlayerPacket packet && packet.hasPosition() && this.mc.player != null) {
            boolean serverGliding = this.mc.player.isFallFlying() && !this.serverFlagDown();
            this.fall
                .move(
                    packet.getY(this.mc.player.getY()), packet.isOnGround(), serverGliding, this.mc.player.getDeltaMovement().y
                );
        }
    }

    @EventHandler(
        priority = -100
    )
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null && this.mc.player.isAlive()) {
            if (this.isActive()) {
                this.tick++;
                if (this.teleported) {
                    this.teleported = false;
                    this.fall.reset();
                }

                boolean held = ChestSwapGlide.pongsHeld();
                if (held) {
                    if (!this.pongsHeld) {
                        this.holdStartTick = this.tick;
                    }

                    this.ticksSinceHold = 0;
                } else {
                    if (this.pongsHeld) {
                        this.lastHoldTicks = this.tick - this.holdStartTick;
                    }

                    this.ticksSinceHold++;
                }

                this.pongsHeld = held;
                if (this.rearmTicks > 0) {
                    this.rearmTicks--;
                }

                if (this.gliderRestore == null) {
                    if (this.fallReset()) {
                        this.fall.reset();
                    }

                    boolean gliding = this.mc.player.isFallFlying()
                        && !this.mc.player.onGround()
                        && !this.mc.player.isPassenger()
                        && !this.mc.player.isInWater()
                        && !this.mc.player.isInLava();
                    if (gliding) {
                        TickPacer.arm();
                    }

                    this.airborneTicks = this.mc.player.onGround() ? 0 : this.airborneTicks + 1;
                    if (this.dropped && !this.clearSeen && !this.mc.player.isFallFlying() && !this.mc.player.onGround()) {
                        this.clearSeen = true;
                        this.measureClear(this.tick - this.clickTick);
                        if (BepSettings.debug()) {
                            this.info("Glide cleared %d ticks after the click.", new Object[]{this.tick - this.clickTick});
                        }
                    }

                    if (this.mc.player.isInWater() || this.mc.player.isInLava()) {
                        if (this.phase != ElytraMace.Phase.IDLE) {
                            this.finish("in water");
                        }

                        return;
                    }

                    this.phaseTicks++;
                    switch (this.phase) {
                        case IDLE:
                            this.tickAutoElytra(gliding);
                            this.idle(gliding);
                            break;
                        case APPROACH:
                            this.approach(gliding);
                            break;
                        case DROP:
                            this.drop();
                            break;
                        case ESCAPE:
                            this.escape(gliding);
                            break;
                        case RETURN:
                            this.returnToTarget(gliding);
                    }

                    this.driveBoost();
                }
            }
        } else {
            if (this.phase != ElytraMace.Phase.IDLE) {
                this.finish("no player");
            }
        }
    }

    private void idle(boolean gliding) {
        if (gliding && this.rearmTicks <= 0 && this.ready()) {
            LivingEntity picked = this.pickTarget();
            if (picked != null) {
                this.track.reset();
                this.chainHits = 0;
                this.chainMisses = 0;
                this.beginDive(picked);
                if (BepSettings.debug()) {
                    this.info(
                        "Diving on %s, %.0f blocks below%s.",
                        new Object[]{
                            picked.getName().getString(),
                            this.mc.player.getY() - picked.getY(),
                            ChestSwapGlide.engaged() != null ? ", the chest swap handing the glide back first" : ""
                        }
                    );
                }
            }
        }
    }

    private void addMarker(LivingEntity picked) {
        if (!(Boolean)this.render.get() || picked == null) {
            return;
        }

        AABB box = picked.getBoundingBox();
        double radius = Math.max(0.6, (box.maxX - box.minX) * 2.0);
        this.markers.add(new ElytraMace.TargetMarker(picked, radius, System.currentTimeMillis() + 1500L));
        if (this.markers.size() > 16) {
            this.markers.remove(0);
        }
    }

    @EventHandler
    private void onRenderTargets(Render3DEvent event) {
        if (this.mc.player == null || this.markers.isEmpty()) {
            return;
        }

        long now = System.currentTimeMillis();
        this.markers.removeIf(marker -> now >= marker.expiresAt());
        if (this.markers.isEmpty()) {
            return;
        }

        SettingColor configured = (SettingColor)this.renderColor.get();
        for (ElytraMace.TargetMarker marker : this.markers) {
            Entity entity = marker.target();
            if (entity == null) {
                continue;
            }

            double remaining = (double)(marker.expiresAt() - now) / 1500.0;
            double progress = 1.0 - Math.max(0.0, Math.min(1.0, remaining));
            double radius = progress * marker.radius();
            Color color = new Color(configured.r, configured.g, configured.b, (int)(configured.a * (1.0 - progress)));
            double centerX = Mth.lerp((double)event.tickDelta, entity.xOld, entity.getX());
            double centerY = Mth.lerp((double)event.tickDelta, entity.yOld, entity.getY()) + 0.05;
            double centerZ = Mth.lerp((double)event.tickDelta, entity.zOld, entity.getZ());
            int segments = 32;
            double prevX = centerX + radius;
            double prevZ = centerZ;
            for (int i = 1; i <= segments; i++) {
                double angle = Math.PI * 2.0 * i / segments;
                double nextX = centerX + Math.cos(angle) * radius;
                double nextZ = centerZ + Math.sin(angle) * radius;
                event.renderer.line(prevX, centerY, prevZ, nextX, centerY, nextZ, color);
                prevX = nextX;
                prevZ = nextZ;
            }
        }
    }

    private record TargetMarker(Entity target, double radius, long expiresAt) {
    }

    private void beginDive(LivingEntity picked) {
        this.target = picked;
        this.diveStart = this.mc.player.position();
        this.targetPos = picked.position();
        this.dropped = false;
        this.clearSeen = false;
        this.unreachableTicks = 0;
        this.noGoTicks = 0;
        this.lastWithheld = null;
        this.addMarker(picked);
        this.enter(ElytraMace.Phase.APPROACH);
    }

    private boolean ready() {
        if (!BepSettings.swapEnabled()) {
            return this.problem("ElytraMace needs the BepHax auto-swap on: the mace goes on the server's hand for the hit while the hand keeps what it shows.");
        } else if (this.hotbarSlot(Items.MACE) < 0 && !this.maceReachable()) {
            return this.problem(
                BepSettings.deepSwap()
                    ? "ElytraMace: no mace in the inventory."
                    : "ElytraMace: put a mace in the hotbar, or set the BepHax auto-swap to silent-alt so it is fetched from the inventory."
            );
        } else if (this.fallReset()) {
            return this.problem("ElytraMace: slow falling or levitation zeroes the server's fall every tick - no smash until it wears off.");
        } else {
            String owner = this.otherFlightOwner();
            if (owner != null) {
                return this.problem("ElytraMace: %s - turn it off to dive. ControlFly and RocketBoost are fine, with or without their chest swap.", owner);
            } else {
                if (ChestSwapGlide.engaged() == null && this.pairSlotNow() < 0) {
                    if (!ChestPieces.isChestArmor(this.mc.player.getMainHandItem()) && this.plateInventorySlot() < 0) {
                        return this.problem("ElytraMace: no chestplate to put on for the drop - carry one.");
                    }

                    if (HotbarFetch.room() < 0) {
                        return this.problem("ElytraMace: no free hotbar slot for the chestplate - free one, or set the inventory swap slot in the BepHax tab.");
                    }
                }

                this.lastProblem = null;
                return true;
            }
        }
    }

    private boolean problem(String message, Object... args) {
        String text = String.format(message, args);
        if (!text.equals(this.lastProblem)) {
            this.lastProblem = text;
            this.warning(message, args);
        }

        return false;
    }

    private String otherFlightOwner() {
        ChestSwapGlide engaged = ChestSwapGlide.engaged();
        if (engaged != null && !(engaged.owner() instanceof ControlFly) && !(engaged.owner() instanceof RocketBoost)) {
            return Lang.f("%s's chest swap is running", engaged.owner().title);
        } else {
            ElytraBounce bounce = (ElytraBounce)Modules.get().get(ElytraBounce.class);
            if (bounce == null || !bounce.isActive() || !bounce.shouldAutoJump() && !bounce.enabled()) {
                Pitch40 pitch40 = (Pitch40)Modules.get().get(Pitch40.class);
                return pitch40 != null && pitch40.holdsCorridor() ? Lang.tr("Pitch40 is holding its corridor") : null;
            } else {
                return Lang.tr("ElytraBounce is on");
            }
        }
    }

    private static boolean controlFlyActive() {
        ControlFly control = (ControlFly)Modules.get().get(ControlFly.class);
        return control != null && control.isActive();
    }

    private LivingEntity pickTarget() {
        if (this.mc.player.isInWater() || this.mc.player.isInLava()) {
            return null;
        }

        Vec3 eye = this.mc.player.getEyePosition();
        Vec3 camera = RotationUtils.getRotationVector(this.mc.player.getXRot(), this.mc.player.getYRot());
        double cosCone = Math.cos(Math.toRadians((Double)this.lookCone.get()));
        double rangeSq = (Double)this.range.get() * (Double)this.range.get();
        LivingEntity best = null;
        double bestMetric = Double.MAX_VALUE;

        boolean overhead = (Boolean)this.overheadDive.get() && this.hasOverheadCollision();

        for (Entity entity : this.mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living)
                || entity == this.mc.player
                || !entity.isAlive()
                || entity.isSpectator()
                || !((Set)this.targets.get()).contains(entity.getType())
                || entity instanceof Player player
                    && (
                        player.isCreative()
                            || (Boolean)this.ignoreFriends.get() && Friends.get().isFriend(player)
                            || (Boolean)this.enemiesOnly.get() && !EnemyManager.get().isEnemy(player)
                            || (Boolean)this.ignoreNakeds.get() && !ElytraMace.hasArmor(player)
                    )
                || !overhead && this.mc.player.getY() - entity.getY() < (Double)this.minDrop.get()) {
                continue;
            }

            double distance = entity.distanceToSqr(this.mc.player);
            if (distance > rangeSq) {
                continue;
            }

            Vec3 to = entity.getBoundingBox().getCenter().subtract(eye);
            if (this.trigger.get() == ElytraMace.Trigger.Look
                && (to.lengthSqr() < 1.0E-6 || to.normalize().dot(camera) < cosCone)) {
                continue;
            }

            if ((Boolean)this.approachPath.get() && !this.hasApproachPath(entity)) {
                continue;
            }

            double metric = this.targetMetric(living, to, camera, distance);
            if ((Boolean)this.preferEnemies.get() && entity instanceof Player player && EnemyManager.get().isEnemy(player)) {
                metric -= 1.0E9;
            }

            if (metric < bestMetric) {
                bestMetric = metric;
                best = living;
            }
        }

        return best;
    }

    private double targetMetric(LivingEntity entity, Vec3 to, Vec3 camera, double distance) {
        switch ((Sorting)this.sorting.get()) {
            case DISTANCE:
                return distance;
            case HEALTH:
                return (double)(entity.getHealth() + entity.getAbsorptionAmount());
            case CROSSHAIR:
            default:
                double length = to.length();
                return length < 1.0E-6 ? 0.0 : -to.scale(1.0 / length).dot(camera);
        }
    }

    private static boolean hasArmor(Player player) {
        return !player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
            || !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
            || !player.getItemBySlot(EquipmentSlot.LEGS).isEmpty()
            || !player.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    }

    private boolean hasApproachPath(Entity candidate) {
        Vec3 eye = this.mc.player.getEyePosition();
        Vec3 delta = new Vec3(candidate.getX(), candidate.getY(), candidate.getZ()).subtract(eye);
        double length = delta.length();
        if (length < 1.0E-4) {
            return true;
        }

        AABB targetBounds = candidate.getBoundingBox().inflate(0.5);
        int x = Mth.floor(eye.x);
        int y = Mth.floor(eye.y);
        int z = Mth.floor(eye.z);
        int endX = Mth.floor(eye.x + delta.x);
        int endY = Mth.floor(eye.y + delta.y);
        int endZ = Mth.floor(eye.z + delta.z);
        int stepX = delta.x > 0.0 ? 1 : (delta.x < 0.0 ? -1 : 0);
        int stepY = delta.y > 0.0 ? 1 : (delta.y < 0.0 ? -1 : 0);
        int stepZ = delta.z > 0.0 ? 1 : (delta.z < 0.0 ? -1 : 0);
        double tDeltaX = stepX == 0 ? Double.MAX_VALUE : Math.abs(1.0 / delta.x);
        double tDeltaY = stepY == 0 ? Double.MAX_VALUE : Math.abs(1.0 / delta.y);
        double tDeltaZ = stepZ == 0 ? Double.MAX_VALUE : Math.abs(1.0 / delta.z);
        double tMaxX = stepX == 0 ? Double.MAX_VALUE : (stepX > 0 ? x + 1 - eye.x : eye.x - x) * tDeltaX;
        double tMaxY = stepY == 0 ? Double.MAX_VALUE : (stepY > 0 ? y + 1 - eye.y : eye.y - y) * tDeltaY;
        double tMaxZ = stepZ == 0 ? Double.MAX_VALUE : (stepZ > 0 ? z + 1 - eye.z : eye.z - z) * tDeltaZ;
        int solid = 0;

        for (int i = 0; i < 1024; i++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (!ElytraMace.intersects(targetBounds, pos)) {
                BlockState state = this.mc.level.getBlockState(pos);
                if (!state.getCollisionShape(this.mc.level, pos).isEmpty()
                    && ++solid > 1
                    && !ElytraMace.hasNearbyAir(this.mc.level, pos)) {
                    return false;
                }
            }

            if (x == endX && y == endY && z == endZ) {
                break;
            }

            if (tMaxX <= tMaxY && tMaxX <= tMaxZ) {
                x += stepX;
                tMaxX += tDeltaX;
            } else if (tMaxY <= tMaxZ) {
                y += stepY;
                tMaxY += tDeltaY;
            } else {
                z += stepZ;
                tMaxZ += tDeltaZ;
            }
        }

        return true;
    }

    private static boolean intersects(AABB box, BlockPos pos) {
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        return x + 1 > box.minX && x < box.maxX && y + 1 > box.minY && y < box.maxY && z + 1 > box.minZ && z < box.maxZ;
    }

    private static boolean hasNearbyAir(Level level, BlockPos pos) {
        int air = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos near = pos.offset(dx, 0, dz);
                if (level.getBlockState(near).getCollisionShape(level, near).isEmpty() && ++air > 2) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean hasOverheadCollision() {
        AABB box = this.mc.player.getBoundingBox();
        int y = Mth.floor(box.maxY);
        int minX = Mth.floor(box.minX - 1.0);
        int maxX = Mth.floor(box.maxX + 1.0 - 1.0E-4);
        int minZ = Mth.floor(box.minZ - 1.0);
        int maxZ = Mth.floor(box.maxZ + 1.0 - 1.0E-4);
        int solid = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                pos.set(x, y, z);
                if (!this.mc.level.getBlockState(pos).getCollisionShape(this.mc.level, pos).isEmpty() && ++solid > 3) {
                    return true;
                }
            }
        }

        return false;
    }

    private int diveRocketTicks() {
        int ticks = this.rocketTicks(this.mc.player);
        if (!(Boolean)this.rocketSpeedGate.get()) {
            return ticks;
        }

        return this.track.speed() * 72.0 <= 60.0 ? Math.min(ticks, 10) : 0;
    }

    private void elytraFetched(int slot) {
        this.elytraSlot = slot;
        if (BepSettings.debug()) {
            this.info("Elytra moved into hotbar slot %d for the auto-equip.", new Object[]{slot + 1});
        }
    }

    private void tickAutoElytra(boolean gliding) {
        if (this.deployCooldown > 0) {
            this.deployCooldown--;
        }

        this.tickDeploySequence(gliding);
        if ((Boolean)this.autoElytra.get()
            && !gliding
            && !this.mc.player.isFallFlying()
            && !this.mc.player.onGround()
            && !this.mc.player.isPassenger()
            && !this.mc.player.isInWater()
            && !this.mc.player.isInLava()) {
            if (ChestSwapGlide.gliderWorn()) {
                this.startDeploySequence();
            } else if (this.elytraSlot >= 0) {
                if (this.tick % 5 == 0) {
                    if (!ChestPieces.isChestGlider(this.mc.player.getInventory().getItem(this.elytraSlot))) {
                        this.elytraSlot = -1;
                    } else if (this.clickChestSwap(this.elytraSlot)) {
                        this.autoEquipped = true;
                        if (ChestPieces.isChestArmor(this.mc.player.getInventory().getItem(this.elytraSlot))) {
                            this.pairSlot = this.elytraSlot;
                        }

                        this.startDeploySequence();
                    }
                }
            } else if (this.tick % 5 == 0 && this.pickTarget() != null) {
                int slot = ChestPieces.bestPiece(true, 0, 36, s -> DeepSwapManager.getInstance().isReservedByOther(this, s));
                if (slot < 9) {
                    if (slot >= 0 && this.clickChestSwap(slot)) {
                        this.elytraSlot = slot;
                        this.autoEquipped = true;
                        if (ChestPieces.isChestArmor(this.mc.player.getInventory().getItem(slot))) {
                            this.pairSlot = slot;
                        }

                        this.startDeploySequence();
                    }
                } else {
                    this.elytraFetch.fetch(slot);
                }
            }
        }
    }

    private void startDeploySequence() {
        if (this.deployPhase != 0 || this.deployCooldown > 0 || this.mc.player == null) {
            return;
        }

        if (!this.mc.player.onGround()
            && !this.mc.player.isFallFlying()
            && !this.mc.player.isPassenger()
            && !this.mc.player.isInWater()
            && !this.mc.player.isInLava()
            && ChestSwapGlide.gliderWorn()
            && !ChestSwapGlide.rawJumpDown()
            && InputJumpOverride.get() == null) {
            this.deployPhase = 1;
            this.setDeployJump(Boolean.FALSE);
        }
    }

    private void tickDeploySequence(boolean gliding) {
        if (this.deployPhase == 0) {
            return;
        }

        if (gliding
            || this.mc.player.onGround()
            || this.mc.player.isInWater()
            || this.mc.player.isInLava()
            || !ChestSwapGlide.gliderWorn()) {
            this.stopDeploySequence();
            return;
        }

        if (!this.ownsJump()) {
            this.deployPhase = 0;
            this.deployCooldown = 20;
            this.deployOwned = null;
            return;
        }

        switch (this.deployPhase) {
            case 1:
                this.deployPhase = 2;
                this.setDeployJump(Boolean.TRUE);
                break;
            case 2:
                this.deployPhase = 3;
                this.setDeployJump(Boolean.FALSE);
                break;
            default:
                this.stopDeploySequence();
        }
    }

    private boolean ownsJump() {
        Boolean current = InputJumpOverride.get();
        return current == null ? this.deployOwned == null : current.equals(this.deployOwned);
    }

    private void setDeployJump(Boolean value) {
        this.deployOwned = value;
        InputJumpOverride.set(value);
    }

    private void stopDeploySequence() {
        if (this.deployPhase != 0 && this.deployOwned != null && this.ownsJump()) {
            InputJumpOverride.clear();
        }

        if (this.deployPhase != 0) {
            this.deployCooldown = 20;
        }

        this.deployPhase = 0;
        this.deployOwned = null;
    }

    private void restoreChestplateOnDeactivate() {
        if (!this.autoEquipped || this.dropped || !ChestSwapGlide.gliderWorn()) {
            return;
        }

        if (this.mc.player != null && this.mc.level != null && this.mc.player.isAlive()) {
            int slot = this.pairSlotNow();
            if (slot >= 0 && this.clickChestSwap(slot)) {
                this.info("Chestplate back on - elytra stowed.", new Object[0]);
                this.autoEquipped = false;
                this.elytraSlot = -1;
            }
        }
    }


    private void approach(boolean gliding) {
        if (!gliding) {
            this.abort("the glide ended");
        } else if (!this.targetValid()) {
            this.abort("the target is gone");
        } else if (this.phaseTicks > 200) {
            this.abort("the approach ran out of time");
        } else {
            this.quietInput();
            SwapManager swaps = SwapManager.getInstance();
            int maceSlot = this.maceSlot(swaps);
            if (maceSlot < 0 && !this.maceReachable()) {
                this.abort("the mace is gone");
            } else {
                this.fence(swaps);
                boolean plateReady = ChestSwapGlide.engaged() == null && this.preparePlate();
                this.observeTarget();
                AABB box = this.target.getBoundingBox();
                this.targetPos = box.getCenter();
                double ground = this.targetGround(box);
                DivePlanner.Box[] course = this.predictTarget(box, ground);
                int gap = this.strikeGapTicks();
                DivePlanner.Plan steering = DivePlanner.plan(this.input(course, ground, Integer.MAX_VALUE, Integer.MAX_VALUE, gap));
                DivePlanner.Plan now = DivePlanner.plan(this.input(course, ground, this.clearTicks(), gap, gap));
                if ((Boolean)this.steer.get() || controlFlyActive()) {
                    this.look(steering.yaw(), steering.pitch());
                }

                if (!steering.reaches() && !now.reaches()) {
                    if (++this.unreachableTicks > 6 && this.pastTarget(box)) {
                        this.abort("the glide cannot reach the target any more");
                        return;
                    }
                } else {
                    this.unreachableTicks = 0;
                }

                if (this.terrainAhead(box)) {
                    this.abort("terrain under the dive before the target");
                } else {
                    boolean due = now.reaches() && now.firstInReach() <= gap + 1;
                    if (!due) {
                        this.noGoTicks = steering.reaches() && steering.firstInReach() <= gap ? this.noGoTicks + 1 : 0;
                    } else {
                        double depth = this.mc.player.entityInteractionRange() - 0.05 - now.closest();
                        double lag = this.grimLag(now.firstInReach());
                        double needed = TargetTrack.deviation(this.track.motion(), this.rocketTicks(this.target) > 0, now.firstInReach()) + lag;
                        if (lag > 0.1) {
                            this.noGoTicks++;
                            this.lastWithheld = Lang.f(
                                "Grim's copy of the target would still be up to %.2f off at the hit, after the chest swap's held pongs", lag
                            );
                        } else if (depth < needed) {
                            this.noGoTicks++;
                            this.lastWithheld = Lang.f("the pass is %.2f inside the reach, %.2f needed for what the target can still do", depth, needed);
                        } else {
                            if ((Boolean)this.steer.get() || controlFlyActive()) {
                                this.look(now.yaw(), now.pitch());
                            }

                            if (this.release(plateReady)) {
                                if (BepSettings.debug()) {
                                    this.info(
                                        "Chestplate on: hit planned in %d ticks, %.2f inside the reach, %d-tick window.",
                                        new Object[]{now.firstInReach(), depth, now.window()}
                                    );
                                }

                                return;
                            }

                            if (this.phase != ElytraMace.Phase.APPROACH) {
                                return;
                            }

                            this.noGoTicks++;
                            this.lastWithheld = ChestSwapGlide.engaged() != null
                                ? "the chest swap had not handed the glide back yet"
                                : "the chestplate click could not go out";
                        }
                    }

                    if (this.noGoTicks > 2) {
                        this.abort("the pass could not be committed to cleanly - given up on the elytra");
                    }
                }
            }
        }
    }

    private DivePlanner.PlayerInput input(DivePlanner.Box[] course, double ground, int glideTicks, int serverDownTick, int strikeFrom) {
        Vec3 v = this.mc.player.getDeltaMovement();
        return new DivePlanner.PlayerInput(
            this.mc.player.getX(),
            this.mc.player.getY(),
            this.mc.player.getZ(),
            v.x,
            v.y,
            v.z,
            this.mc.player.getGravity(),
            this.mc.player.hasEffect(MobEffects.SLOW_FALLING),
            this.diveRocketTicks(),
            glideTicks,
            course,
            this.mc.player.entityInteractionRange(),
            GrimUtils.getPossibleEyeHeights(this.mc.player),
            ground,
            40,
            this.fall.distance(),
            serverDownTick,
            strikeFrom,
            (Double)this.minFall.get()
        );
    }

    private void observeTarget() {
        InterpolationHandler lerp = this.target.getInterpolation();
        Vec3 server = lerp != null ? lerp.target().position() : this.target.position();
        Vec3 step = this.target.position().subtract(this.target.xo, this.target.yo, this.target.zo);
        this.track
            .observe(
                this.target.getId(),
                this.tick,
                server.x,
                server.y,
                server.z,
                step.x,
                step.y,
                step.z,
                motion(this.target)
            );
    }

    private static TargetTrack.Motion motion(LivingEntity entity) {
        if (entity.isPassenger() || entity.isInWater() || entity.isInLava()) {
            return TargetTrack.Motion.OTHER;
        } else if (entity.isFallFlying()) {
            return TargetTrack.Motion.GLIDE;
        } else {
            return entity.onGround() ? TargetTrack.Motion.GROUND : TargetTrack.Motion.AIR;
        }
    }

    private DivePlanner.Box[] predictTarget(AABB box, double ground) {
        InterpolationHandler lerp = this.target.getInterpolation();
        float yaw = lerp != null ? lerp.target().yRot() : this.target.getYRot();
        float pitch = lerp != null ? lerp.target().xRot() : this.target.getXRot();
        return this.track.predict(toBox(box), 40, this.target.getGravity(), ground, yaw, pitch, this.rocketTicks(this.target));
    }

    private double targetGround(AABB box) {
        if (this.target.onGround()) {
            return box.minY;
        } else {
            double top = Double.NEGATIVE_INFINITY;

            for (VoxelShape shape : this.mc.level.getBlockCollisions(this.target, box.expandTowards(0.0, -48.0, 0.0))) {
                for (AABB part : shape.toAabbs()) {
                    if (part.maxY <= box.minY + 1.0E-7) {
                        top = Math.max(top, part.maxY);
                    }
                }
            }

            return top;
        }
    }

    private static DivePlanner.Box toBox(AABB box) {
        return new DivePlanner.Box(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    private int rocketTicks(LivingEntity entity) {
        int best = 0;

        for (FireworkRocketEntity rocket : this.mc
            .level
            .getEntitiesOfClass(
                FireworkRocketEntity.class, entity.getBoundingBox().inflate(3.0), rocketx -> ((FireworkRocketEntityAccessor)rocketx).getAttachedToEntity() == entity
            )) {
            Fireworks fireworks = (Fireworks)rocket.getItem().get(DataComponents.FIREWORKS);
            int duration = fireworks == null ? 1 : fireworks.flightDuration();
            best = Math.max(best, 10 * (1 + duration) + 5 - rocket.tickCount);
        }

        return best;
    }

    private void look(float yaw, float pitch) {
        RotationUtils.getInstance().setRotationFullInstant(this, 22, yaw, pitch);
    }

    private boolean pastTarget(AABB box) {
        Vec3 eye = this.mc.player.getEyePosition();
        Vec3 to = box.getCenter().subtract(eye);
        double distance = Math.sqrt(GrimUtils.closestEyeDistanceSqTo(this.mc.player, box));
        return eye.y < box.minY - this.mc.player.entityInteractionRange()
            || distance > this.mc.player.entityInteractionRange() && to.dot(this.mc.player.getDeltaMovement()) < 0.0;
    }

    private boolean terrainAhead(AABB box) {
        Vec3 v = this.mc.player.getDeltaMovement();
        if (v.y >= 0.0) {
            return false;
        } else {
            double probe = Math.min(-v.y * 6.0 + 2.0, Math.max(0.0, this.mc.player.getY() - box.maxY));
            return probe > 0.5 && !this.mc.level.noCollision(this.mc.player, this.mc.player.getBoundingBox().expandTowards(0.0, -probe, 0.0));
        }
    }

    private boolean release(boolean plateReady) {
        if (plateReady && !ChestSwapGlide.ownsChestSlot() && ChestSwapReconciler.get().ready()) {
            ItemStack chest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
            if (!ChestPieces.isGlider(chest)) {
                return false;
            } else if (ChestSwapReconciler.binding(chest)) {
                this.abort("the worn elytra has Curse of Binding");
                return false;
            } else if (ChestSwapReconciler.binding(this.mc.player.getInventory().getItem(this.pairSlot))) {
                this.abort("the chestplate has Curse of Binding and would never come off");
                return false;
            } else if (!this.clickChestSwap(this.pairSlot)) {
                return false;
            } else {
                this.dropped = true;
                this.clearSeen = false;
                this.clickTick = this.tick;
                this.clickNanos = System.nanoTime();
                this.unreachableTicks = 0;
                this.enter(ElytraMace.Phase.DROP);
                return true;
            }
        } else {
            return false;
        }
    }

    private void drop() {
        this.quietInput();
        if (!this.targetValid()) {
            this.abort("the target is gone");
        } else if (this.mc.player.onGround()) {
            this.abort("landed before the hit");
        } else {
            SwapManager swaps = SwapManager.getInstance();
            int maceSlot = this.maceSlot(swaps);
            this.fence(swaps);
            if (!this.clearSeen && this.tick - this.clickTick > this.clearTicks() + 10) {
                this.abort("no glide clear came back for the chestplate click");
            } else {
                this.observeTarget();
                AABB box = this.target.getBoundingBox();
                this.targetPos = box.getCenter();
                int untilDown = this.serverFlagDown() ? 0 : Math.max(1, this.ticksUntilStrikeGap());
                int glide = this.clearSeen ? 0 : Math.max(1, this.clearTicks() - (this.tick - this.clickTick));
                double ground = this.targetGround(box);
                DivePlanner.PlayerInput in = this.input(this.predictTarget(box, ground), ground, glide, untilDown, untilDown);
                DivePlanner.Plan plan = DivePlanner.plan(in);
                boolean nextTickHits = plan.reaches() && plan.firstInReach() == 1;
                if (!this.strike(box, maceSlot, nextTickHits)) {
                    float[] aim = nextTickHits ? DivePlanner.preAim(in, plan.yaw(), plan.pitch()) : null;
                    if (aim != null) {
                        this.look(aim[0], aim[1]);
                    } else if (!this.clearSeen && ((Boolean)this.steer.get() || controlFlyActive())) {
                        this.look(plan.yaw(), plan.pitch());
                    }

                    if (plan.reaches()) {
                        this.unreachableTicks = 0;
                    } else if (++this.unreachableTicks > 2 || this.pastTarget(box)) {
                        this.abort(this.clearSeen ? "passed the target" : "the target left the planned pass - elytra back on");
                    }
                }
            }
        }
    }

    private boolean strike(AABB box, int maceSlot, boolean windowContinues) {
        double lag = this.grimLag(0);
        double reach = this.mc.player.entityInteractionRange() - 0.02 - Math.min(lag, 0.1);
        if (GrimUtils.closestEyeDistanceSqTo(this.mc.player, box) > reach * reach) {
            return false;
        } else if (lag > 0.1) {
            return this.withheld(Lang.f("Grim's copy of the target may still be %.2f off after the chest swap's held pongs", lag));
        } else if (!this.serverFlagDown()) {
            return this.withheld(
                Lang.f(
                    "%.0f ms since the chestplate click, %.0f needed for the server's flag to be down (its recent tick spacing)",
                    this.millisSinceClick(),
                    this.strikeGapMs()
                )
            );
        } else {
            double serverFall = this.fall.distance();
            if (serverFall < (Double)this.minFall.get()) {
                return this.withheld(Lang.f("%.1f blocks of fall on the server, %.1f wanted", serverFall, this.minFall.get()));
            } else if (maceSlot < 0) {
                return this.withheld("the mace is not in the hotbar yet");
            } else if (this.mc.player.isUsingItem() || this.mc.player.isHandsBusy()) {
                return this.withheld("hands busy");
            } else if (this.mc.gameMode != null && this.mc.getConnection() != null) {
                SwapManager swaps = SwapManager.getInstance();
                if (swaps.isAttackBlockedTick()) {
                    return this.withheld("a use, place or dig is already in this tick's window: Grim's PacketOrderI would cancel the hit");
                } else if (!swaps.isActionConflictTick()
                    && !swaps.isForeignSession(this, 21)
                    && !DeepSwapManager.getInstance().isReservedByOther(this, maceSlot)) {
                    DivePlanner.Box judged = toBox(box).shrink(Math.min(lag, 0.1));
                    Vec3 feet = this.mc.player.position();
                    double[] eyes = GrimUtils.getPossibleEyeHeights(this.mc.player);
                    RotationUtils rotations = RotationUtils.getInstance();
                    boolean lastLookOn = DivePlanner.rayHits(
                        judged, feet.x, feet.y, feet.z, rotations.getServerYaw(), rotations.getServerPitch(), reach, eyes
                    );
                    if (!lastLookOn && windowContinues) {
                        return this.withheld("the last look sent was off the target - aimed for the next tick");
                    } else if (!this.aimAtClosest(judged, reach)) {
                        return this.withheld("the look cannot be put on the target this tick");
                    } else {
                        double attack = this.mc.player.getAttributeValue(Attributes.ATTACK_DAMAGE);
                        double speed = this.mc.player.getAttributeValue(Attributes.ATTACK_SPEED);
                        int charge = AttackCooldownTracker.getInstance().serverCharge();
                        double strength = Math.clamp((charge + 0.5) / (20.0 / Math.max(speed, 0.05)), 0.0, 1.0);
                        boolean crit = strength > 0.9 && !InventoryManager.getInstance().isServerSprinting();
                        if (swaps.hold(this, maceSlot, 22, true, 2) && swaps.getServerSlot() == maceSlot) {
                            String name = this.target.getName().getString();
                            this.mc.gameMode.attack(this.mc.player, this.target);
                            this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                            swaps.releaseNow(this);
                            double damage = (attack * (0.2 + 0.8 * strength * strength) + MaceSmash.bonusDamage(serverFall)) * (crit ? 1.5 : 1.0);
                            this.info(
                                "Smash on (highlight)%s(default): %.1f blocks of fall, ~%.0f damage before armour%s.",
                                new Object[]{
                                    name,
                                    serverFall,
                                    damage,
                                    Lang.tr(crit ? ", crit" : (strength <= 0.9 ? " (no crit: the held item's charge was short)" : " (no crit: sprinting)"))
                                }
                            );
                            if (BepSettings.debug()) {
                                this.info(
                                    "Hit %d ticks (%.0f ms) after the click, %s, last look %s.",
                                    new Object[]{
                                        this.tick - this.clickTick,
                                        this.millisSinceClick(),
                                        this.clearSeen ? "falling" : "still gliding",
                                        lastLookOn ? "on the target" : "off it (last tick of the pass)"
                                    }
                                );
                            }

                            this.chainHits++;
                            this.chainMisses = 0;
                            this.enterEscape();
                            return true;
                        } else {
                            return this.withheld("the mace could not go on the server's hand");
                        }
                    }
                } else {
                    return this.withheld("the mace cannot go on the server's hand this tick");
                }
            } else {
                return false;
            }
        }
    }

    private boolean aimAtClosest(DivePlanner.Box box, double reach) {
        RotationUtils rotations = RotationUtils.getInstance();
        Vec3 feet = this.mc.player.position();
        double[] eyes = GrimUtils.getPossibleEyeHeights(this.mc.player);
        if (DivePlanner.rayHits(box, feet.x, feet.y, feet.z, rotations.getSentYaw(), rotations.getSentPitch(), reach, eyes)) {
            return true;
        } else {
            float[] rot = DivePlanner.aimInto(box, feet.x, feet.y, feet.z, eyes, reach);
            return rot != null
                && rotations.setRotationFullInstant(this, 22, rot[0], rot[1])
                && DivePlanner.rayHits(box, feet.x, feet.y, feet.z, rotations.getSentYaw(), rotations.getSentPitch(), reach, eyes);
        }
    }

    private boolean withheld(String why) {
        if (BepSettings.debug() && !why.equals(this.lastWithheld)) {
            this.info("Hit withheld: %s.", new Object[]{why});
        }

        this.lastWithheld = why;
        return false;
    }

    private boolean targetValid() {
        if (this.target != null
            && this.target.isAlive()
            && !this.target.isRemoved()
            && this.mc.level.getEntity(this.target.getId()) == this.target) {
            double limit = (Double)this.range.get() * 1.5;
            return this.target.distanceToSqr(this.mc.player) <= limit * limit;
        } else {
            return false;
        }
    }

    private void abort(String why) {
        String name = this.target != null ? this.target.getName().getString() : Lang.tr("the target");
        this.info(
            "Dive on (highlight)%s(default) called off: %s%s.",
            new Object[]{name, Lang.tr(why), this.lastWithheld != null ? Lang.f(" (last hit check: %s)", Lang.tr(this.lastWithheld)) : ""}
        );
        this.chainMisses++;
        SwapManager.getInstance().releaseNow(this);
        if (this.mc.player.onGround()) {
            this.finish(why);
        } else {
            this.enterEscape();
        }
    }

    private void enterEscape() {
        this.strikeY = this.mc.player.getY();
        this.rocketsLit = 0;
        this.lastRocketTick = this.tick - (Integer)this.rocketSpacing.get();
        this.startPressTick = -1;
        this.redeployed = false;
        if ((Boolean)this.rocketBoost.get() && (Integer)this.rockets.get() > 0) {
            this.linkBoost();
        }

        this.enter(ElytraMace.Phase.ESCAPE);
    }

    private void enter(ElytraMace.Phase next) {
        this.phase = next;
        this.phaseTicks = 0;
    }

    private void escape(boolean gliding) {
        this.quietInput();
        if (this.mc.player.onGround()) {
            this.finish("landed");
        } else {
            if (this.targetValid()) {
                this.targetPos = this.target.position();
                this.observeTarget();
            }

            boolean swapBusy = ChestSwapGlide.engaged() != null;
            if (!swapBusy && !ChestSwapGlide.gliderWorn() && (this.dropped || !gliding)) {
                this.releaseJumpKey();
                this.putGliderBack();
            }

            if (!gliding) {
                if (!swapBusy) {
                    if (ChestSwapGlide.gliderWorn() && this.airborneTicks >= 2) {
                        boolean press = !this.jumpKeyDown;
                        this.setJumpKey(press);
                        if (press) {
                            this.startPressTick = this.phaseTicks;
                        }
                    }
                } else {
                    this.releaseJumpKey();
                }

                if (this.phaseTicks > (Integer)this.recoverTicks.get()) {
                    this.finish("the escape ran out of time");
                }
            } else {
                if (this.startPressTick >= 0) {
                    this.redeployed = true;
                }

                this.releaseJumpKey();
                RotationUtils.getInstance().setRotationFullInstant(this, 22, this.escapeYaw(), ((Double)this.recoverPitch.get()).floatValue());
                this.escapeRocket(swapBusy);
                if (this.mc.player.getY() >= this.strikeY + (Double)this.recoverHeight.get()) {
                    this.endEscape("back up", swapBusy);
                } else if (this.phaseTicks > (Integer)this.recoverTicks.get()) {
                    this.endEscape("the escape ran out of time", swapBusy);
                }
            }
        }
    }

    private void escapeRocket(boolean swapBusy) {
        if (this.rocketsLit < (Integer)this.rockets.get()
            && this.tick - this.lastRocketTick >= (Integer)this.rocketSpacing.get()
            && !this.mc.player.isUsingItem()
            && this.serverGlides(swapBusy)) {
            int used = Utils.firework(this.mc, false);
            if (used >= 0) {
                this.rocketsLit++;
                this.lastRocketTick = this.tick;
                this.noRocketsNoted = false;
            } else if (used != -2 && !this.noRocketsNoted) {
                this.warning("No firework rockets for the escape.", new Object[0]);
                this.noRocketsNoted = true;
            }
        }
    }

    private void endEscape(String why, boolean swapBusy) {
        boolean live = this.targetValid();
        if ((Boolean)this.repeat.get() && live && this.chainMisses < 2) {
            if (this.serverGlides(swapBusy)) {
                if (BepSettings.debug()) {
                    this.info("Escape over: %s - turning back on %s.", new Object[]{why, this.target.getName().getString()});
                }

                this.dropped = false;
                this.rocketsLit = 0;
                this.enter(ElytraMace.Phase.RETURN);
                return;
            }

            if (this.phaseTicks <= (Integer)this.recoverTicks.get()) {
                return;
            }
        }

        if ((Boolean)this.repeat.get() && live && this.chainMisses >= 2) {
            this.info(
                "Repeat on (highlight)%s(default) stopped: %d dives in a row without a hit.",
                new Object[]{this.target.getName().getString(), this.chainMisses}
            );
        }

        this.finish(why);
    }

    private void returnToTarget(boolean gliding) {
        this.quietInput();
        if (!gliding) {
            this.finish(this.mc.player.onGround() ? "landed" : "the glide ended");
        } else if (!this.targetValid()) {
            this.finish("the target is gone");
        } else if (!(Boolean)this.repeat.get()) {
            this.finish("repeat turned off");
        } else if (this.phaseTicks > 200) {
            this.info("Repeat on (highlight)%s(default) stopped: no pass onto it in %d seconds.", new Object[]{this.target.getName().getString(), 10});
            this.finish("no pass onto the target");
        } else {
            SwapManager swaps = SwapManager.getInstance();
            this.maceSlot(swaps);
            this.fence(swaps);
            if (ChestSwapGlide.engaged() == null) {
                this.preparePlate();
            }

            this.observeTarget();
            AABB box = this.target.getBoundingBox();
            this.targetPos = box.getCenter();
            double ground = this.targetGround(box);
            DivePlanner.Box[] course = this.predictTarget(box, ground);
            boolean steered = (Boolean)this.steer.get() || controlFlyActive();
            boolean high = this.mc.player.getY() - this.target.getY() >= (Double)this.minDrop.get();
            boolean reaches = false;
            if (high) {
                DivePlanner.Plan plan = DivePlanner.plan(this.input(course, ground, Integer.MAX_VALUE, Integer.MAX_VALUE, this.strikeGapTicks()));
                reaches = plan.reaches();
                if (reaches && this.ticksToCrit() <= plan.firstInReach()) {
                    if (!this.ready()) {
                        this.finish("not ready for the next dive");
                        return;
                    }

                    if (steered) {
                        this.look(plan.yaw(), plan.pitch());
                    }

                    this.beginDive(this.target);
                    if (BepSettings.debug()) {
                        this.info(
                            "Diving on %s again (hit %d so far), %.0f blocks below.",
                            new Object[]{this.target.getName().getString(), this.chainHits, this.mc.player.getY() - this.target.getY()}
                        );
                    }

                    return;
                }
            }

            if (steered) {
                DivePlanner.Box next = course[1];
                Vec3 here = this.mc.player.position();
                Vec3 to = new Vec3(next.centerX() - here.x, 0.0, next.centerZ() - here.z);
                float yaw = to.lengthSqr() < 1.0E-4 ? this.mc.player.getYRot() : RotationUtils.getRotationsTo(here, here.add(to))[0];
                this.look(yaw, high && !this.blockedAhead() ? 0.0F : ((Double)this.recoverPitch.get()).floatValue());
            }

            if (!reaches && this.rocketTicks(this.mc.player) <= 0) {
                this.escapeRocket(ChestSwapGlide.engaged() != null);
            }
        }
    }

    private int ticksToCrit() {
        int needed = MaceSmash.critChargeTicks(this.mc.player.getAttributeValue(Attributes.ATTACK_SPEED));
        return Math.max(0, needed - AttackCooldownTracker.getInstance().serverCharge());
    }

    private boolean blockedAhead() {
        Vec3 v = this.mc.player.getDeltaMovement();
        return !this.mc.level.noCollision(this.mc.player, this.mc.player.getBoundingBox().expandTowards(v.scale(6.0)));
    }

    private boolean serverGlides(boolean swapBusy) {
        if (swapBusy) {
            return false;
        } else {
            return this.dropped && !this.redeployed
                ? !this.clearSeen && ChestSwapGlide.gliderWorn() && this.tick - this.clickTick > this.clearTicks() + 10
                : true;
        }
    }

    private float escapeYaw() {
        Vec3 here = this.mc.player.position();
        Vec3 velocity = this.mc.player.getDeltaMovement();
        Vec3 along = new Vec3(velocity.x, 0.0, velocity.z);

        Vec3 direction = switch ((ElytraMace.Escape)this.escape.get()) {
            case Away -> {
                Vec3 away = this.targetPos == null
                    ? along
                    : new Vec3(here.x - this.targetPos.x, 0.0, here.z - this.targetPos.z);
                yield !(along.lengthSqr() >= 1.0E-4) || !(away.lengthSqr() < 0.25) && !(away.dot(along) < 0.0) ? away : along;
            }
            case Keep -> along;
            case Back -> this.diveStart == null
                ? along
                : new Vec3(this.diveStart.x - here.x, 0.0, this.diveStart.z - here.z);
        };
        return direction.lengthSqr() < 1.0E-4 ? this.mc.player.getYRot() : RotationUtils.getRotationsTo(here, here.add(direction))[0];
    }

    private void finish(String why) {
        if (BepSettings.debug() && (this.phase == ElytraMace.Phase.ESCAPE || this.phase == ElytraMace.Phase.RETURN)) {
            this.info("Escape over: %s.", new Object[]{why});
        }

        if (this.target != null && this.chainHits > 0 && this.target.isDeadOrDying()) {
            this.info(
                "(highlight)%s(default) is down after %d smash%s.",
                new Object[]{this.target.getName().getString(), this.chainHits, this.chainHits == 1 ? "" : "es"}
            );
        }

        if (this.dropped
            && this.mc.player != null
            && this.mc.level != null
            && this.mc.player.isAlive()
            && !ChestSwapGlide.gliderWorn()
            && !this.putGliderBack()
            && this.gliderRestore == null) {
            this.gliderRestore = new ElytraMace.DeferredGliderRestore();
        }

        this.letGo();
        this.phase = ElytraMace.Phase.IDLE;
        this.target = null;
        if (this.gliderRestore == null) {
            this.dropped = false;
        }

        this.rearmTicks = 20;
    }

    private void letGo() {
        this.stopDeploySequence();
        SwapManager.getInstance().releaseNow(this);
        DeepSwapManager.getInstance().restoreNow(this);
        RotationUtils.getInstance().release(this);
        this.releaseJumpKey();
        this.unlinkBoost();
    }

    private void linkBoost() {
        RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
        if (boost != null && !boost.isActive()) {
            boost.toggle();
            this.boostToggledByUs = boost.isActive();
        }
    }

    private void unlinkBoost() {
        if (this.boostToggledByUs) {
            this.boostToggledByUs = false;
            RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
            if (boost != null && boost.isActive()) {
                boost.toggle();
            }
        }
    }

    private void driveBoost() {
        RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
        if (boost != null && boost.isActive()) {
            switch (this.phase) {
                case IDLE:
                default:
                    break;
                case APPROACH:
                case DROP:
                    boost.suppress();
                    break;
                case ESCAPE:
                case RETURN:
                    boost.declareTravelling();
            }
        }
    }

    private void fence(SwapManager swaps) {
        if (!this.mc.player.isUsingItem()) {
            swaps.hold(this, ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot(), 22, true, 2);
        }
    }

    private boolean preparePlate() {
        int slot = this.pairSlotNow();
        if (slot >= 0) {
            this.pairSlot = slot;
            return true;
        } else {
            int selected = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
            int from = ChestPieces.isChestArmor(this.mc.player.getInventory().getItem(selected)) ? selected : this.plateInventorySlot();
            if (from < 0) {
                return false;
            } else {
                if (HotbarFetch.room() < 0) {
                    this.problem("ElytraMace: no free hotbar slot for the chestplate - free one, or set the inventory swap slot in the BepHax tab.");
                } else {
                    this.plateFetch.fetch(from);
                }

                return false;
            }
        }
    }

    private void plateFetched(int slot) {
        this.pairSlot = slot;
        this.lastProblem = null;
        if (BepSettings.debug()) {
            this.info("Chestplate moved into hotbar slot %d for the dives.", new Object[]{slot + 1});
        }
    }

    private int pairSlotNow() {
        Inventory inventory = this.mc.player.getInventory();
        int selected = inventory.getSelectedSlot();
        if (this.pairSlot >= 0 && this.pairSlot != selected && ChestPieces.isChestArmor(inventory.getItem(this.pairSlot))) {
            return this.pairSlot;
        } else if (ChestPieces.isChestArmor(this.mc.player.getOffhandItem())) {
            return 40;
        } else {
            DeepSwapManager deep = DeepSwapManager.getInstance();
            return ChestPieces.bestPiece(false, 0, 9, i -> i == selected || deep.isReservedByOther(null, i));
        }
    }

    private boolean clickChestSwap(int slot) {
        if (slot < 0 || this.mc.gameMode == null || this.mc.getConnection() == null) {
            return false;
        } else if (this.mc.player.containerMenu == this.mc.player.inventoryMenu
            && this.mc.player.containerMenu.getCarried().isEmpty()
            && !this.mc.player.isUsingItem()) {
            if (!DeepSwapManager.getInstance().reserveInventoryClick(false)) {
                return false;
            } else {
                Inventory inventory = this.mc.player.getInventory();
                ItemStack chest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST).copy();
                ItemStack held = inventory.getItem(slot).copy();
                if (!InventoryManager.getInstance().click(this.mc.player.inventoryMenu, 6, slot, ContainerInput.SWAP)) {
                    return false;
                } else {
                    boolean exchanged = ItemStack.matches(this.mc.player.getItemBySlot(EquipmentSlot.CHEST), held)
                        && ItemStack.matches(inventory.getItem(slot), chest);
                    if (!exchanged) {
                        this.problem("ElytraMace: the armour click did not exchange the chest piece - leaving the inventory alone.");
                    }

                    return exchanged;
                }
            }
        } else {
            return false;
        }
    }

    private boolean putGliderBack() {
        if (!ChestSwapGlide.gliderWorn()
            && (
                ChestPieces.isChestArmor(this.mc.player.getItemBySlot(EquipmentSlot.CHEST))
                    || this.mc.player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
            )) {
            Inventory inventory = this.mc.player.getInventory();
            int slot = -1;
            if (this.pairSlot >= 0 && ChestPieces.isChestGlider(inventory.getItem(this.pairSlot))) {
                slot = this.pairSlot;
            } else if (ChestPieces.isChestGlider(this.mc.player.getOffhandItem())) {
                slot = 40;
            } else {
                for (int i = 0; i < 9 && slot < 0; i++) {
                    if (ChestPieces.isChestGlider(inventory.getItem(i))) {
                        slot = i;
                    }
                }
            }

            if (slot < 0) {
                return false;
            } else {
                this.pairSlot = slot;
                return this.clickChestSwap(slot);
            }
        } else {
            return false;
        }
    }

    private int maceSlot(SwapManager swaps) {
        int slot = this.hotbarSlot(Items.MACE);
        DeepSwapManager deep = DeepSwapManager.getInstance();
        if (slot >= 0) {
            if (deep.stagedSlot(this) == slot) {
                deep.scheduleRestore(this, 40);
            }

            return slot;
        } else if (BepSettings.deepSwap() && !swaps.isActionConflictTick()) {
            int designated = BepSettings.inventorySwapSlot() - 1;
            if (designated >= 0 && designated == this.pairSlot) {
                this.problem("ElytraMace: the BepHax inventory swap slot holds the chestplate - pick another, or keep the mace in the hotbar.");
                return -1;
            } else {
                int invSlot = -1;
                Inventory inventory = this.mc.player.getInventory();

                for (int i = 9; i < 36 && invSlot < 0; i++) {
                    if (inventory.getItem(i).is(Items.MACE) && !deep.isReservedByOther(this, i)) {
                        invSlot = i;
                    }
                }

                if (invSlot < 0) {
                    return -1;
                } else {
                    int staging = this.stagingSlot();
                    if (staging < 0) {
                        this.problem(
                            "ElytraMace: no hotbar slot to fetch the mace into besides the hand and the chestplate's - free one, or keep the mace in the hotbar."
                        );
                        return -1;
                    } else {
                        deep.stage(this, invSlot, 22, 40, false, staging);
                        return -1;
                    }
                }
            }
        } else {
            return -1;
        }
    }

    private int stagingSlot() {
        Inventory inventory = this.mc.player.getInventory();
        int selected = inventory.getSelectedSlot();
        DeepSwapManager deep = DeepSwapManager.getInstance();
        int best = -1;
        int bestCost = Integer.MAX_VALUE;
        int bestDistance = -1;

        for (int i = 0; i < 9; i++) {
            if (i != selected && i != this.pairSlot && !deep.isReservedByOther(this, i)) {
                int cost = inventory.getItem(i).isEmpty() ? 0 : 1;
                int distance = Math.abs(i - selected);
                if (cost < bestCost || cost == bestCost && distance > bestDistance) {
                    best = i;
                    bestCost = cost;
                    bestDistance = distance;
                }
            }
        }

        return best;
    }

    private boolean maceReachable() {
        return BepSettings.deepSwap() && DeepSwapManager.getInstance().canReach(this, stack -> stack.is(Items.MACE));
    }

    private int clearTicks() {
        int estimate = (int)Math.ceil(this.latencyMs() / 50.0) + 1;
        return this.measuredClear <= 0.0 ? estimate : (int)Math.round(Math.clamp(this.measuredClear, (double)(estimate - 1), (double)(estimate + 3)));
    }

    private void measureClear(int ticks) {
        this.measuredClear = this.measuredClear <= 0.0 ? ticks : this.measuredClear * 0.6 + ticks * 0.4;
    }

    private int latencyMs() {
        PlayerInfo info = this.mc.getConnection() != null && this.mc.player != null
            ? this.mc.getConnection().getPlayerInfo(this.mc.player.getUUID())
            : null;
        return info != null && info.getLatency() > 0 ? info.getLatency() : 100;
    }

    private double strikeGapMs() {
        float tps = TickRate.INSTANCE.getTickRate();
        double tick = 1000.0 / Math.clamp(tps > 0.0F ? tps : 20.0F, 5.0F, 20.0F);
        long last = this.lastArrivalNanos;
        double silence = last == 0L ? 0.0 : (System.nanoTime() - last) / 1000000.0;
        return Math.max(tick, Math.max(this.arrivalSpikeMs, silence)) + 60.0;
    }

    private int strikeGapTicks() {
        return (int)Math.ceil(this.strikeGapMs() / 50.0);
    }

    private int ticksUntilStrikeGap() {
        return (int)Math.ceil((this.strikeGapMs() - this.millisSinceClick()) / 50.0);
    }

    private double millisSinceClick() {
        return (System.nanoTime() - this.clickNanos) / 1000000.0;
    }

    private boolean serverFlagDown() {
        return this.dropped && (this.clearSeen || this.millisSinceClick() >= this.strikeGapMs());
    }

    private double grimLag(int ahead) {
        if (this.pongsHeld) {
            return Double.MAX_VALUE;
        } else {
            return this.lastHoldTicks <= 0 ? 0.0 : this.track.speed() * this.lastHoldTicks * Math.pow(0.6666666666666666, this.ticksSinceHold + ahead);
        }
    }

    private boolean fallReset() {
        return this.mc.player.hasEffect(MobEffects.SLOW_FALLING) || this.mc.player.hasEffect(MobEffects.LEVITATION);
    }

    private void quietInput() {
        this.mc.options.keyUp.setDown(false);
        this.mc.options.keyDown.setDown(false);
        this.mc.options.keyLeft.setDown(false);
        this.mc.options.keyRight.setDown(false);
        this.mc.options.keyShift.setDown(false);
        this.mc.options.keySprint.setDown(false);
        if (!this.jumpKeyDown) {
            this.mc.options.keyJump.setDown(false);
        }

        if (this.mc.player.isSprinting()) {
            this.mc.player.setSprinting(false);
        }
    }

    private int hotbarSlot(Item item) {
        Inventory inventory = this.mc.player.getInventory();

        for (int i = 0; i < 9; i++) {
            if (inventory.getItem(i).is(item)) {
                return i;
            }
        }

        return -1;
    }

    private int plateInventorySlot() {
        DeepSwapManager deep = DeepSwapManager.getInstance();
        return ChestPieces.bestPiece(false, 9, 36, i -> deep.isReservedByOther(null, i));
    }

    private void setJumpKey(boolean down) {
        this.jumpKeyDown = down;
        this.mc.options.keyJump.setDown(down);
    }

    private void releaseJumpKey() {
        if (this.jumpKeyDown) {
            this.setJumpKey(false);
        }
    }

    public String getInfoString() {
        return switch (this.phase) {
            case IDLE -> null;
            case APPROACH -> this.target != null ? this.target.getName().getString() : Lang.tr("approach");
            case DROP -> Lang.tr("dropping");
            case ESCAPE -> Lang.tr("escaping");
            case RETURN -> this.target != null ? Lang.f("back on %s", this.target.getName().getString()) : Lang.tr("returning");
        };
    }

    private final class DeferredGliderRestore {
        private static final int GIVE_UP_TICKS = 200;
        private final Player player = ElytraMace.this.mc.player;
        private final Object connection = ElytraMace.this.mc.getConnection();
        private final ConsumerListener<Pre> tickListener = new ConsumerListener<Pre>(Pre.class, -100, this::onTick);
        private final ConsumerListener<GameLeftEvent> leftListener = new ConsumerListener<GameLeftEvent>(GameLeftEvent.class, this::onGameLeft);
        private int ticks;

        private DeferredGliderRestore() {
            MeteorClient.EVENT_BUS.subscribe(this.tickListener);
            MeteorClient.EVENT_BUS.subscribe(this.leftListener);
        }

        private void onTick(Pre event) {
            if (ElytraMace.this.mc.player != null && ElytraMace.this.mc.level != null) {
                if (ElytraMace.this.mc.player == this.player
                    && ElytraMace.this.mc.getConnection() == this.connection
                    && ElytraMace.this.mc.player.isAlive()) {
                    if (ElytraMace.this.gliderRestore != this || !ChestSwapGlide.gliderWorn() && !ElytraMace.this.putGliderBack()) {
                        if (++this.ticks >= 200) {
                            ElytraMace.this.warning(
                                "ElytraMace: the elytra could not be put back in 10 s (no glider in the pair slot, off hand or hotbar, or no click allowed) - equip it by hand.",
                                new Object[0]
                            );
                            this.stop();
                        }
                    } else {
                        this.stop();
                    }
                } else {
                    this.stop();
                }
            } else {
                this.stop();
            }
        }

        private void onGameLeft(GameLeftEvent event) {
            this.stop();
        }

        private void stop() {
            MeteorClient.EVENT_BUS.unsubscribe(this.tickListener);
            MeteorClient.EVENT_BUS.unsubscribe(this.leftListener);
            if (ElytraMace.this.gliderRestore == this) {
                ElytraMace.this.gliderRestore = null;
                ElytraMace.this.dropped = false;
                ElytraMace.this.pairSlot = -1;
            }
        }
    }

    private static enum Sorting {
        CROSSHAIR,
        DISTANCE,
        HEALTH
    }

    public static enum Escape {
        Away,
        Keep,
        Back;

        private Escape() {
        }
    }

    private static enum Phase {
        IDLE,
        APPROACH,
        DROP,
        ESCAPE,
        RETURN;

        private Phase() {
        }
    }

    public static enum Trigger {
        Look,
        Auto;

        private Trigger() {
        }
    }
}
