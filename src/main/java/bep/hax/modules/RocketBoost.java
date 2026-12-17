package bep.hax.modules;

import baritone.api.BaritoneAPI;
import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.GrimFireworkCharge;
import bep.hax.util.Lang;
import bep.hax.util.RideWindow;
import bep.hax.util.RotationUtils;
import bep.hax.util.TickPacer;
import bep.hax.util.Utils;
import bep.hax.util.ViaProtocolUtil;
import meteordevelopment.meteorclient.events.entity.player.InteractItemEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.ActionResult;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.item.Items;
import net.minecraft.block.Blocks;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.block.BlockState;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.RaycastContext;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.component.type.FireworksComponent;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.world.RaycastContext.FluidHandling;
import net.minecraft.world.RaycastContext.ShapeType;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;

public class RocketBoost extends Module {
    private static final boolean BARITONE = baritonePresent();
    private static final double GRIM_FIREWORK_LIMIT = 1.7;
    private static final double ANTI_TICK_SKIPPING = 0.05;
    private static final double MAX_PLAUSIBLE_MOVEMENT = 40.0;
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> groundTimer = this.sgGeneral
        .add(
            new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("ground-timer")
                .description("9b9t bypass: x4 timer while on the ground, 1.0 in the air.")
                .defaultValue(true)
                .onChanged(value -> bep.hax.util.GroundTimer.set(this, (Boolean)value && this.isActive()))
                .build()
        );
    private final SettingGroup sgSafety = this.settings.createGroup("Safety");
    private final SettingGroup sgChestSwap = this.settings.createGroup("Chest Swap");
    private final Setting<Boolean> guardedFlight = this.sgSafety
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("guarded-flight"))
                        .description(
                            "Require a clean movement sample, a living rocket and an exact heading match before boosting. May decline boosts during turns."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> persistAfterPortal = this.sgSafety
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("persist-after-portal"))
                        .description(
                            "Keep the firework window open with no live rocket after you cross a dimension while a rocket is attached - fire one just before a Nether/End portal (or leaving the End) and glide through while it is still burning. The server never destroys the old world's rocket on a cross-world respawn, so Grim leaves it in its firework set with no timeout and the 1.7-per-axis window stays open all session. No rockets are consumed. Server acceptance is unverified and not flight-confirmed on 2b2t; a miss just rubberbands. Incompatible with guarded-flight (it wants a live rocket)."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Double> speed = this.sgGeneral
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                        .name("speed"))
                    .description(
                        "Cap on the resulting velocity in blocks per tick (1 b/t is 72 km/h). A boost the window cannot satisfy under this cap is declined."
                    ))
                .defaultValue(9.5)
                .min(0.1)
                .max(20.0)
                .sliderRange(1.7, 10.0)
                .build()
        );
    private final Setting<Double> amount = this.sgGeneral
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                        .name("amount"))
                    .description(
                        "Per-axis allowance of the firework window estimate, in blocks per tick. Grim uses 1.7. Step down towards 1.6 if you rubberband while boosting."
                    ))
                .defaultValue(1.68)
                .min(0.1)
                .max(1.7)
                .sliderRange(1.0, 1.7)
                .build()
        );
    private final Setting<Double> alignment = this.sgGeneral
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                        .name("alignment"))
                    .description(
                        "Maximum yaw (and, in manual flight, pitch) deviation from your aim in degrees within the estimated window. ControlFly selects pitch separately."
                    ))
                .defaultValue(15.0)
                .min(0.0)
                .max(90.0)
                .sliderRange(0.0, 45.0)
                .build()
        );
    private final Setting<Boolean> requireInput = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("require-input"))
                        .description(
                            "Only boost while holding a movement key. Off by default: plain gliding needs no key held, so this would stop the boost for a normal glider."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> wallCheck = this.sgSafety
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("wall-check"))
                        .description(
                            "Throttle the declared speed when a block is coming up along the path actually flown, so alignment can never steer you into terrain."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> lookahead = this.sgSafety
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                            .name("lookahead"))
                        .description("Ticks of clear space to keep ahead. The speed is capped so obstacles stay at least this far away."))
                    .defaultValue(10))
                .range(2, 40)
                .sliderRange(2, 40)
                .build()
        );
    private final Setting<Boolean> chunkCheck = this.sgSafety
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("chunk-check"))
                        .description("Throttle the speed when flying towards chunks that have not loaded yet."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> pauseInFluid = this.sgSafety
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("pause-in-fluid"))
                        .description("Fall back to vanilla gliding in water or lava, where the server predicts a different movement."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> baritoneSync = this.sgSafety
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("baritone-sync"))
                        .description(
                            "Follow Baritone's elytra aim exactly while it flies you, so the boost cannot steer you into terrain Baritone never checked."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> chestSwap = this.sgChestSwap
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("chest-swap"))
                        .description(
                            "No elytra durability loss while flying by hand with RocketBoost: wear the elytra and carry a chestplate anywhere in the inventory - it is moved to the hotbar and swapped silently, any hotbar slot works. Swaps only run with enough clear air below. A rocket you light goes out with the next swap, a few ticks late; eating or any other held use pauses the swap until it is done. Off under ControlFly, Pitch40, RocketFly and Baritone (ControlFly and Pitch40 have their own chest-swap). Interval: chest-swap-interval in the BepHax tab. While it runs with the pair in a hotbar slot, every swap resets the weapon's attack charge on the server: KillAura does not swing and melee hits land weak."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final ChestSwapGlide glideSwap = new ChestSwapGlide(this, BepSettings::chestSwapInterval, this::flightContext);
    private int rocketWantedTicks = 0;
    private static final int ROCKET_WANTED_TICKS = 60;
    private boolean lighting = false;
    private Vec3d prevPos = null;
    private Vec3d lastGlidePos = null;
    private Object trackedPlayer;
    private Object trackedWorld;
    private volatile boolean repositioned = false;
    private RocketBoost.MotionSample motionSample;
    private boolean externalVelocity;
    private boolean windowOpen = false;
    private int latchedRocketId = -1;
    private int latchGraceTicks = 0;
    private int suppressTicks = 0;
    private int travellingTicks = 0;
    private int pitchFreeTicks = 0;
    private int headingPinnedTicks = 0;
    private String state = "not gliding";
    private String limiter = "speed";
    private int appliedInWindow = 0;
    private int debugTicks = 0;
    private double appliedSpeed = 0.0;
    private double appliedOffAim = 0.0;
    private boolean syncedToBaritone = false;

    private static boolean baritonePresent() {
        try {
            Class.forName("baritone.api.BaritoneAPI");
            return true;
        } catch (Throwable var1) {
            return false;
        }
    }

    public RocketBoost() {
        super(
            Bep.HUNT_CATEGORY,
            "RocketBoost",
            "Changes firework flight velocity using a local Grim-model estimate. Server acceptance is unverified. Light rockets yourself or with a flight module."
        );
    }

    public void onActivate() {
        bep.hax.util.GroundTimer.set(this, (Boolean)this.groundTimer.get());
        this.glideSwap.reset();
        this.rocketWantedTicks = 0;
        this.trackedPlayer = this.mc.player;
        this.trackedWorld = this.mc.world;
        this.prevPos = this.mc.player == null ? null : this.mc.player.getEntityPos();
        this.lastGlidePos = null;
        this.repositioned = false;
        this.motionSample = this.mc.player == null ? null : new RocketBoost.MotionSample(this.mc.player, this.mc.player.getVelocity());
        this.externalVelocity = false;
        this.windowOpen = false;
        this.latchedRocketId = -1;
        this.latchGraceTicks = 0;
        this.suppressTicks = 0;
        this.travellingTicks = 0;
        this.pitchFreeTicks = 0;
        this.headingPinnedTicks = 0;
        this.state = "not gliding";
        this.appliedInWindow = 0;
        this.debugTicks = 0;
    }

    public void onDeactivate() {
        bep.hax.util.GroundTimer.release(this);
        this.glideSwap.reset();
        this.rocketWantedTicks = 0;
        this.trackedPlayer = this.trackedWorld = null;
        this.windowOpen = false;
        this.latchedRocketId = -1;
        this.latchGraceTicks = 0;
        this.prevPos = null;
        this.lastGlidePos = null;
        this.motionSample = null;
        this.externalVelocity = false;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.onDeactivate();
    }

    @EventHandler(
        priority = -200
    )
    private void onPacketReceive(Receive event) {
        if (!event.isCancelled() && event.packet instanceof PlayerPositionLookS2CPacket) {
            this.repositioned = true;
        }
    }

    @EventHandler(
        priority = 200
    )
    private void onSwapPacketReceive(Receive event) {
        this.glideSwap.onPacketReceive(event);
    }

    @EventHandler(
        priority = -200
    )
    private void onMoveDispatched(Send event) {
        this.glideSwap.onPacketSend(event);
    }

    @EventHandler
    private void onInteractItem(InteractItemEvent event) {
        if (!this.lighting && this.glideSwap.isEngaged() && this.mc.player != null) {
            if (this.mc.player.getStackInHand(event.hand).isOf(Items.FIREWORK_ROCKET)) {
                this.rocketWantedTicks = 60;
                event.toReturn = ActionResult.CONSUME;
            }
        }
    }

    @EventHandler(
        priority = -201
    )
    private void onMotionTickPre(Pre event) {
        this.externalVelocity = this.mc.player != null
            && this.motionSample != null
            && this.motionSample.changed(this.mc.player, this.mc.player.getVelocity());
        if (this.externalVelocity) {
            this.lastGlidePos = null;
        }
    }

    @EventHandler
    private void onTickPre(Pre event) {
        if (this.mc.player != this.trackedPlayer || this.mc.world != this.trackedWorld) {
            this.onActivate();
        }

        if (this.mc.player != null && this.mc.world != null && this.mc.player.isAlive()) {
            if (!this.mc.player.isGliding()) {
                this.lastGlidePos = null;
            }

            this.trackWindow();
            if (this.suppressTicks > 0) {
                this.suppressTicks--;
            }

            if (this.travellingTicks > 0) {
                this.travellingTicks--;
            }

            if (this.pitchFreeTicks > 0) {
                this.pitchFreeTicks--;
            }

            if (this.headingPinnedTicks > 0) {
                this.headingPinnedTicks--;
            }

            this.keepAimFresh();
            this.driveChestSwap();
        } else {
            this.lastGlidePos = null;
            this.windowOpen = false;
            this.latchedRocketId = -1;
            this.latchGraceTicks = 0;
            this.rocketWantedTicks = 0;
            this.glideSwap.tick(false);
        }
    }

    private void driveChestSwap() {
        boolean gliding = this.mc.player.isGliding()
            && !this.mc.player.isOnGround()
            && !this.mc.player.hasVehicle()
            && !this.mc.player.isTouchingWater()
            && !this.mc.player.isInLava();
        boolean armed = (Boolean)this.chestSwap.get() && gliding && !this.flownByModule();
        if (armed) {
            TickPacer.arm();
        }

        if (!gliding) {
            this.rocketWantedTicks = 0;
        }

        boolean wanted = this.rocketWantedTicks > 0;
        if (wanted && --this.rocketWantedTicks == 0) {
            this.warning("Chest swap: the rocket was not lit - no swap could go out for %d ticks. Light it again.", new Object[]{60});
        }

        boolean impulse = this.motionSample != null && this.motionSample.changed(this.mc.player, this.mc.player.getVelocity());
        boolean flush = impulse && this.glideSwap.isEngaged() && ChestSwapGlide.holdsGlideClear();
        this.glideSwap.tick(armed, flush || wanted && Utils.fireworkAtHand(this.mc));
        if (wanted && this.glideSwap.isServerGliding()) {
            this.lighting = true;

            try {
                if (Utils.firework(this.mc, false) != -2) {
                    this.rocketWantedTicks = 0;
                }
            } finally {
                this.lighting = false;
            }
        }
    }

    private boolean flownByModule() {
        Modules modules = Modules.get();
        ControlFly controlFly = (ControlFly)modules.get(ControlFly.class);
        if (controlFly != null && controlFly.isActive()) {
            return true;
        } else {
            Pitch40 pitch40 = (Pitch40)modules.get(Pitch40.class);
            if (pitch40 != null && pitch40.isActive()) {
                return true;
            } else {
                RocketFly rocketFly = (RocketFly)modules.get(RocketFly.class);
                if (rocketFly != null && rocketFly.isActive()) {
                    return true;
                } else {
                    TridentFly tridentFly = (TridentFly)modules.get(TridentFly.class);
                    if (tridentFly != null && tridentFly.isActive()) {
                        return true;
                    } else if (this.baritoneFlying()) {
                        return true;
                    } else {
                        ElytraBounce bounce = (ElytraBounce)modules.get(ElytraBounce.class);
                        if (bounce != null && bounce.isActive() && bounce.enabled() && bounce.shouldAutoJump()) {
                            return true;
                        } else {
                            ElytraMace mace = (ElytraMace)modules.get(ElytraMace.class);
                            if (mace != null && mace.isActive() && mace.isFlying()) {
                                return true;
                            } else {
                                ElytraRecast recast = (ElytraRecast)modules.get(ElytraRecast.class);
                                return recast != null && recast.isActive() && recast.isRecovering();
                            }
                        }
                    }
                }
            }
        }
    }

    private String flightContext() {
        if (this.mc.player != null && this.mc.player.isGliding() && !this.flownByModule()) {
            Vec3d velocity = this.mc.player.getVelocity();
            return String.format(
                "hand flight at %.0f b/s (%.1f vertical), pitch %.0f, Y %.0f, %s, boost: %s",
                velocity.horizontalLength() * 20.0,
                velocity.y * 20.0,
                this.mc.player.getPitch(),
                this.mc.player.getY(),
                this.windowOpen ? "a rocket attached" : "no rocket",
                this.state
            );
        } else {
            return null;
        }
    }

    public String getInfoString() {
        return this.glideSwap.isEngaged() ? Lang.tr("swap ") + this.glideSwap.bursts() : null;
    }

    private void keepAimFresh() {
        if (this.mc.player.isGliding() && this.windowOpen && this.allowed()) {
            RotationUtils.getInstance().keepWireFresh();
        }
    }

    private void trackWindow() {
        if (!this.mc.player.isGliding()) {
            this.windowOpen = false;
            this.latchedRocketId = -1;
            this.latchGraceTicks = 0;
        } else {
            FireworkRocketEntity attached = this.findAttachedRocket();
            if (attached != null) {
                this.latchedRocketId = attached.getId();
                this.latchGraceTicks = 1;
                this.windowOpen = true;
            } else {
                if ((this.latchedRocketId == -1 ? null : this.mc.world.getEntityById(this.latchedRocketId)) instanceof FireworkRocketEntity firework
                    && firework.isAlive()) {
                    this.windowOpen = true;
                } else if (this.latchGraceTicks > 0) {
                    this.latchGraceTicks--;
                    this.windowOpen = true;
                } else if ((Boolean)this.persistAfterPortal.get() && GrimFireworkCharge.get().isCharged()) {
                    this.windowOpen = true;
                    this.latchedRocketId = -1;
                } else {
                    this.windowOpen = false;
                    this.latchedRocketId = -1;
                }
            }
        }
    }

    @EventHandler(
        priority = -200
    )
    private void onTickPost(Post event) {
        if (this.mc.player != null && this.mc.world != null) {
            this.motionSample = new RocketBoost.MotionSample(this.mc.player, this.mc.player.getVelocity());
            Vec3d pos = this.mc.player.getEntityPos();
            if (this.lastGlidePos != null
                && (
                    this.repositioned
                        || !this.mc.player.isAlive()
                        || pos.squaredDistanceTo(this.lastGlidePos) > 1600.0
                        || !canUseDisplacement(this.mc.player.horizontalCollision, this.mc.player.verticalCollision, this.hasBlockEffects(this.lastGlidePos, pos))
                )) {
                this.lastGlidePos = null;
            }

            Vec3d travelled = this.prevPos == null ? Vec3d.ZERO : pos.subtract(this.prevPos);
            if (travelled.length() > 40.0) {
                travelled = Vec3d.ZERO;
            }

            this.prevPos = pos;
            if (BepSettings.debug() && ++this.debugTicks >= 20) {
                double bpt = travelled.length();
                if (this.appliedInWindow > 0) {
                    this.info(
                        "(highlight)%.0f(default) km/h / %.0f b/s (%.2f b/t) - boosting %d/%d ticks at %.2f, %.1f deg off aim (yaw budget %.0f, pitch %s), limited by %s%s",
                        new Object[]{
                            bpt * 72.0,
                            bpt * 20.0,
                            bpt,
                            this.appliedInWindow,
                            this.debugTicks,
                            this.appliedSpeed,
                            this.appliedOffAim,
                            this.effectiveAlignment(),
                            this.pitchAlignment() >= 90.0 ? "free" : String.format("%.0f", this.pitchAlignment()),
                            this.limiter,
                            this.syncedToBaritone ? " - straightened onto Baritone's line" : ""
                        }
                    );
                } else {
                    this.info("(highlight)%.0f(default) km/h / %.0f b/s (%.2f b/t) - idle: %s", new Object[]{bpt * 72.0, bpt * 20.0, bpt, this.state});
                }

                if (this.glideSwap.isEngaged()) {
                    this.info("chest swap %s | %s", new Object[]{this.glideSwap.stats(), this.glideSwap.telemetry()});
                }

                this.debugTicks = 0;
                this.appliedInWindow = 0;
            }
        } else {
            this.motionSample = null;
            this.prevPos = null;
            this.lastGlidePos = null;
        }
    }

    public Vec3d glideVelocity(Vec3d oldVelocity, Vec3d vanilla) {
        if (this.mc.player != null && this.mc.world != null) {
            Vec3d pos = this.mc.player.getEntityPos();
            Vec3d previous = this.lastGlidePos;
            boolean calibrating = this.lastGlidePos == null;
            Vec3d start = calibrating ? oldVelocity : pos.subtract(this.lastGlidePos);
            boolean desynced = this.lastGlidePos != null && (this.repositioned || start.length() > 40.0);
            this.repositioned = false;
            this.lastGlidePos = pos;
            if (this.externalVelocity) {
                return this.note("taking external velocity");
            } else if (desynced) {
                return this.note("resyncing after a teleport");
            } else if (calibrating) {
                return this.note("calibrating glide displacement");
            } else if (!canUseDisplacement(this.mc.player.horizontalCollision, this.mc.player.verticalCollision, this.hasBlockEffects(previous, pos))) {
                this.lastGlidePos = null;
                return this.note("resampling after collision or block effects");
            } else if (!this.mc.player.isGliding()) {
                return this.note("not gliding");
            } else if (!this.allowed()) {
                return this.note("holding still - press a movement key");
            } else if (!this.windowOpen) {
                return this.note("no live rocket");
            } else if ((Boolean)this.guardedFlight.get() && !this.observedWindow()) {
                return this.note("waiting for observed rocket");
            } else if (!(Boolean)this.pauseInFluid.get() || !this.mc.player.isTouchingWater() && !this.mc.player.isInLava()) {
                if (this.windowThreshold() <= 0.0) {
                    return this.note("invalid firework allowance");
                } else {
                    RotationUtils rotations = RotationUtils.getInstance();
                    float pitch = rotations.getSentPitch();
                    Vec3d look = Vec3d.fromPolar(pitch, rotations.getSentYaw());
                    if (look.lengthSquared() < 1.0E-9) {
                        return this.note("no look direction");
                    } else {
                        Vec3d velocity = this.rideBox(start, look, pitch, (Double)this.speed.get());
                        if (velocity == null) {
                            return this.note("no room in the window");
                        } else {
                            double flown = velocity.length();
                            if (flown > 1.0E-9) {
                                double cap = this.throttledSpeed(velocity.multiply(1.0 / flown));
                                if (cap < flown) {
                                    velocity = this.rideBox(start, look, pitch, cap);
                                }
                            }

                            if (velocity == null) {
                                return this.note("no modeled velocity within the terrain cap");
                            } else if (velocity.dotProduct(look) <= vanilla.dotProduct(look)) {
                                return this.note("vanilla is faster on this heading");
                            } else {
                                this.state = "boosting";
                                this.syncedToBaritone = (Boolean)this.baritoneSync.get() && this.baritoneFlying();
                                this.appliedSpeed = velocity.length();
                                this.appliedOffAim = Math.toDegrees(
                                    Math.acos(MathHelper.clamp(velocity.dotProduct(look) / Math.max(this.appliedSpeed, 1.0E-9), -1.0, 1.0))
                                );
                                this.appliedInWindow++;
                                return velocity;
                            }
                        }
                    }
                }
            } else {
                return this.note("in fluid");
            }
        } else {
            return null;
        }
    }

    private Vec3d note(String why) {
        this.state = why;
        return null;
    }

    static boolean canUseDisplacement(boolean horizontalCollision, boolean verticalCollision, boolean blockEffects) {
        return !horizontalCollision && !verticalCollision && !blockEffects;
    }

    private boolean hasBlockEffects(Vec3d previous, Vec3d current) {
        return this.mc
            .world
            .getStatesInBox(this.mc.player.getBoundingBox().stretch(previous.subtract(current)).stretch(0.0, -0.500001, 0.0).expand(1.0E-7))
            .anyMatch(RocketBoost::changesCarry);
    }

    static boolean changesCarry(BlockState state) {
        return state.getBlock().getVelocityMultiplier() != 1.0F
            || !state.getFluidState().isEmpty()
            || state.isOf(Blocks.COBWEB)
            || state.isOf(Blocks.SWEET_BERRY_BUSH)
            || state.isOf(Blocks.POWDER_SNOW)
            || state.isOf(Blocks.HONEY_BLOCK)
            || state.isOf(Blocks.BUBBLE_COLUMN);
    }

    private Vec3d rideBox(Vec3d start, Vec3d look, float pitch, double cap) {
        RotationUtils rotations = RotationUtils.getInstance();
        Vec3d lastLook = Vec3d.fromPolar(rotations.getServerPitch(), rotations.getServerYaw());
        return this.guardedFlight.get()
            ? RideWindow.rideAligned(
                start,
                look,
                lastLook,
                pitch,
                this.effectiveGravity(start.y),
                this.windowThreshold(),
                antiTickSkipping(),
                this.effectiveAlignment(),
                this.pitchAlignment(),
                cap
            )
            : RideWindow.ride(
                start,
                look,
                lastLook,
                pitch,
                this.effectiveGravity(start.y),
                this.windowThreshold(),
                antiTickSkipping(),
                this.effectiveAlignment(),
                this.pitchAlignment(),
                cap
            );
    }

    public static double antiTickSkipping() {
        return ViaProtocolUtil.isLegacyBand(ViaProtocolUtil.targetProtocol()) ? 0.0 : 0.05;
    }

    private double effectiveGravity(double velocityY) {
        double gravity = this.mc.player.getAttributeValue(EntityAttributes.GRAVITY);
        return velocityY <= 0.0 && this.mc.player.hasStatusEffect(StatusEffects.SLOW_FALLING) ? Math.min(gravity, 0.01) : gravity;
    }

    private double throttledSpeed(Vec3d dir) {
        double capped = (Double)this.speed.get();
        int ticks = (Integer)this.lookahead.get();
        double reach = Math.max(4.0, capped * ticks);
        Vec3d eye = this.mc.player.getEyePos();
        this.limiter = "speed";
        if ((Boolean)this.wallCheck.get()) {
            Vec3d end = eye.add(dir.multiply(reach));
            HitResult hit = this.mc.world.raycast(new RaycastContext(eye, end, ShapeType.COLLIDER, FluidHandling.NONE, this.mc.player));
            if (hit.getType() != Type.MISS) {
                double limit = hit.getPos().distanceTo(eye) / ticks;
                if (limit < capped) {
                    capped = limit;
                    this.limiter = "wall ahead";
                }
            }
        }

        if ((Boolean)this.chunkCheck.get()) {
            for (double d = 16.0; d <= reach; d += 16.0) {
                Vec3d at = eye.add(dir.multiply(d));
                if (!this.mc.world.getChunkManager().isChunkLoaded(ChunkSectionPos.getSectionCoord(at.x), ChunkSectionPos.getSectionCoord(at.z))) {
                    if (d / ticks < capped) {
                        capped = d / ticks;
                        this.limiter = "unloaded chunks";
                    }
                    break;
                }
            }
        }

        return capped;
    }

    private boolean allowed() {
        if (this.suppressTicks > 0) {
            return false;
        } else if (!(Boolean)this.requireInput.get()) {
            return true;
        } else if (this.travellingTicks > 0) {
            return true;
        } else {
            return this.baritoneSync.get() && this.baritoneFlying()
                ? true
                : this.mc.options.forwardKey.isPressed()
                    || this.mc.options.backKey.isPressed()
                    || this.mc.options.leftKey.isPressed()
                    || this.mc.options.rightKey.isPressed()
                    || this.mc.options.jumpKey.isPressed()
                    || this.mc.options.sneakKey.isPressed();
        }
    }

    public void suppress() {
        this.suppressTicks = 3;
    }

    public void clearSuppression() {
        this.suppressTicks = 0;
    }

    public void declareTravelling() {
        this.travellingTicks = 3;
    }

    private boolean baritoneFlying() {
        if (!BARITONE) {
            return false;
        } else {
            try {
                return BaritoneAPI.getProvider().getPrimaryBaritone().getElytraProcess().isActive();
            } catch (Throwable var2) {
                return false;
            }
        }
    }

    private double effectiveAlignment() {
        if (this.headingPinnedTicks > 0) {
            return 0.0;
        } else {
            return this.baritoneSync.get() && this.baritoneFlying() ? 0.0 : (Double)this.alignment.get();
        }
    }

    private double pitchAlignment() {
        if ((Boolean)this.baritoneSync.get() && this.baritoneFlying()) {
            return 0.0;
        } else {
            return this.pitchFreeTicks > 0 ? 90.0 : (Double)this.alignment.get();
        }
    }

    public double alignmentDegrees() {
        return this.effectiveAlignment();
    }

    public double pitchAlignmentDegrees() {
        return this.pitchAlignment();
    }

    public void declarePitchFree() {
        this.pitchFreeTicks = 3;
    }

    public void declareHeadingPinned() {
        this.headingPinnedTicks = 3;
    }

    public double windowThreshold() {
        return boundedAmount((Double)this.amount.get());
    }

    static double boundedAmount(double configured) {
        return Double.isFinite(configured) ? Math.max(0.0, Math.min(configured, 1.7)) : 0.0;
    }

    public boolean hasWindow() {
        return this.isActive() && this.windowOpen;
    }

    public boolean guardedFlight() {
        return (Boolean)this.guardedFlight.get();
    }

    public double speedCap() {
        return (Double)this.speed.get();
    }

    public boolean observedWindow() {
        return this.hasWindow()
            && this.mc.world != null
            && this.latchedRocketId != -1
            && this.mc.world.getEntityById(this.latchedRocketId) instanceof FireworkRocketEntity rocket
            && rocket.isAlive();
    }

    private FireworkRocketEntity findAttachedRocket() {
        FireworkRocketEntity best = null;
        int bestRemaining = Integer.MIN_VALUE;

        for (Entity entity : this.mc.world.getEntities()) {
            if (entity instanceof FireworkRocketEntity firework
                && firework.isAlive()
                && ((FireworkRocketEntityAccessor)firework).getAttachedToEntity() == this.mc.player) {
                int remaining = earliestDeath(firework);
                if (remaining > bestRemaining) {
                    bestRemaining = remaining;
                    best = firework;
                }
            }
        }

        return best;
    }

    public static int earliestDeath(FireworkRocketEntity firework) {
        FireworksComponent fireworks = (FireworksComponent)firework.getStack().get(DataComponentTypes.FIREWORKS);
        return earliestDeath(fireworks, ((FireworkRocketEntityAccessor)firework).getLife());
    }

    static int earliestDeath(FireworksComponent fireworks, int life) {
        int duration = fireworks != null ? fireworks.flightDuration() : 0;
        return 10 * (1 + duration) + 1 - life;
    }

    record MotionSample(Object player, Vec3d velocity) {
        boolean changed(Object player, Vec3d velocity) {
            return this.player != player || this.velocity != velocity;
        }
    }
}
