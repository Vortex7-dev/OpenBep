package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.FlightPathClearance;
import bep.hax.util.Lang;
import bep.hax.util.RocketLaunchTracker;
import bep.hax.util.RotationUtils;
import bep.hax.util.TickPacer;
import bep.hax.util.TravelForecast;
import bep.hax.util.Utils;
import java.util.Set;
import java.util.stream.Collectors;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.meteor.ActiveModulesChangedEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.movement.elytrafly.ElytraFlightModes;
import meteordevelopment.meteorclient.systems.modules.movement.elytrafly.ElytraFly;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class Pitch40 extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgRockets = this.settings.createGroup("Rockets");
    private final SettingGroup sgRecast = this.settings.createGroup("Auto Recast");
    private final SettingGroup sgChestSwap = this.settings.createGroup("Chest Swap");
    private final Setting<Boolean> guardedEconomy = this.sgRockets
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("guarded-economy"))
                        .description(
                            "Use previewed climb and coast pitches and spend reserve rockets only near the lower bound. Requires RocketBoost guarded-flight if linked."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> rocketReserve = this.sgRockets
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("rocket-reserve"))
                            .description("With guarded-economy, keep this many rockets for recovery near the lower bound."))
                        .defaultValue(4))
                    .range(0, 64)
                    .sliderRange(0, 16)
                    .visible(this.guardedEconomy::get))
                .build()
        );
    private Vec3 economyPosition;
    private boolean economyEmergency;
    private boolean economyNeedsRocket;
    private String economyStatus = "calibrating";
    public final Setting<Double> pitch40LowerBounds = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("pitch40-lower-bounds"))
                        .description("Bottom height boundary. Below it you start pitching upwards. Synced with ElytraFly."))
                    .defaultValue(360.0)
                    .min(-128.0)
                    .sliderRange(-64.0, 500.0)
                    .onChanged(this::syncLowerBoundsToElytraFly))
                .build()
        );
    public final Setting<Double> pitch40UpperBounds = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("pitch40-upper-bounds"))
                        .description(
                            "Upper height boundary that Keep rockets hold the corridor to. Synced with ElytraFly while Pitch40 runs; previous values are restored on release."
                        ))
                    .defaultValue(420.0)
                    .min(-128.0)
                    .sliderRange(-64.0, 500.0)
                    .onChanged(this::syncUpperBoundsToElytraFly))
                .build()
        );
    public final Setting<Pitch40.Rockets> rockets = this.sgRockets
        .add(
            new meteordevelopment.meteorclient.settings.EnumSetting.Builder<Pitch40.Rockets>()
                .name("rockets")
                .description(
                    "Off: free glide only, about 30 b/s. Keep: a rocket only when the corridor sinks below the bounds. Boost: Keep plus a rocket on every climb, about 40 b/s."
                )
                .defaultValue(Pitch40.Rockets.Keep)
                .onChanged(val -> {
                    this.armFirstClimb();
                    this.syncBoost();
                })
                .build()
        );
    public final Setting<Double> heightTolerance = this.sgRockets
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("height-tolerance"))
                        .description(
                            "How far under the upper bounds the top of a cycle may fall before a rocket is spent on the next climb. Bigger means fewer rockets, lower corridor."
                        ))
                    .defaultValue(10.0)
                    .min(0.0)
                    .sliderRange(0.0, 50.0)
                    .visible(() -> this.rockets.get() != Pitch40.Rockets.Off))
                .build()
        );
    public final Setting<Integer> climbsPerRocket = this.sgRockets
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("climbs-per-rocket"))
                            .description(
                                "Boost lights a rocket on every Nth climb and glides the others free. 1 is fastest; beyond 3 or 4 it is barely faster than the free glide."
                            ))
                        .defaultValue(1))
                    .min(1)
                    .max(10)
                    .sliderRange(1, 6)
                    .visible(() -> this.rockets.get() == Pitch40.Rockets.Boost))
                .build()
        );
    public final Setting<Boolean> rocketBoost = this.sgRockets
        .add(
            ((Builder)((Builder)((Builder)((Builder)((Builder)new Builder().name("rocket-boost"))
                                .description(
                                    "Run RocketBoost on the rockets Pitch40 spends, for more speed per rocket (about 56 b/s in Boost). Turn off if the server rubberbands on a rocket."
                                ))
                            .defaultValue(false))
                        .visible(() -> this.rockets.get() != Pitch40.Rockets.Off))
                    .onChanged(val -> this.syncBoost()))
                .build()
        );
    public final Setting<Boolean> autoRecast = this.sgRecast
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("auto-recast"))
                            .description(
                                "Enable ElytraRecast while Pitch40 is active and disable it afterwards. It recovers a lost glide or sunk corridor, fetching the elytra when needed."
                            ))
                        .defaultValue(true))
                    .onChanged(val -> {
                        if (this.isActive()) {
                            if (val) {
                                this.enableRecast();
                            } else {
                                this.disableRecast();
                            }
                        }
                    }))
                .build()
        );
    public final Setting<Boolean> chestSwap = this.sgChestSwap
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("chest-swap"))
                        .description(
                            "No elytra durability loss: wear the elytra and carry a chestplate anywhere in the inventory - it is moved to the hotbar and swapped silently, any hotbar slot works. Swaps only run with enough clear air below. Interval: chest-swap-interval in the BepHax tab. While it runs with the pair in a hotbar slot, every swap resets the weapon's attack charge on the server: KillAura does not swing and melee hits land weak."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final ChestSwapGlide glideSwap = new ChestSwapGlide(this, BepSettings::chestSwapInterval, this::flightContext);
    private final Pitch40.GlideCycle cycle = new Pitch40.GlideCycle();
    private final RocketLaunchTracker rocket = new RocketLaunchTracker();
    private final Pitch40.OwnedBound lowerBound = new Pitch40.OwnedBound();
    private final Pitch40.OwnedBound upperBound = new Pitch40.OwnedBound();
    private Object flightPlayer;
    private Object flightWorld;
    private Vec3 lastGlidePosition;
    private Set<Integer> attachedRockets = Set.of();
    private boolean conflictPaused;
    private boolean resumeBoostAfterConflict;
    private boolean resumeRecastAfterConflict;
    private ElytraBounce elytraBounce;
    private RocketBoost rocketBoostModule;
    private boolean boostToggledByUs = false;
    private Module elytraFly;
    private ElytraFlightModes oldValue;
    private Setting<ElytraFlightModes> elytraFlyMode;
    private boolean elytraFlyToggledByUs;
    private boolean elytraFlySuspended;
    private double blocksSinceRocket = 0.0;
    private int launchRetryDelay = 0;
    private int debugTicks = 0;
    private boolean rocketWanted = false;
    private boolean waypointRocket;
    private ElytraRecast elytraRecast = null;
    private boolean recastToggledByUs = false;
    private ResourceKey<Level> lastDimension = null;
    private boolean userDisabledElytraFly = false;
    private boolean wasElytraFlyActive = false;
    private boolean waitingNoticeShown = false;
    private boolean noRocketsNoticeShown = false;
    private int clickBlockedTicks = 0;
    private boolean inputBlockedNoticeShown = false;
    private int elytraFlyRetryDelay = 0;
    private static final int ELYTRA_FLY_RETRY_DELAY_TICKS = 20;
    private static final int LAUNCH_RETRY_DELAY_TICKS = 20;
    private static final int CLICK_BLOCKED_NOTICE_TICKS = 40;
    private static final double EMERGENCY_SAG_BLOCKS = 10.0;
    private static final double EMERGENCY_DEEP_BLOCKS = 30.0;
    private static final double STALL_SPEED = 0.8;
    private static final double VELOCITY_DEADBAND = 0.02;
    private static final double ROCKET_GATE = 0.7;
    private static final float RIDE_TRIGGER_PITCH = 5.0F;

    public Pitch40() {
        super(
            Bep.HUNT_CATEGORY,
            "Pitch40",
            "Pitch40 elytra travel: rockets spent only where they pay, optional RocketBoost, ElytraRecast as safety net and a durability-free chest swap."
        );
    }

    public boolean holdsCorridor() {
        Module fly = this.getElytraFly();
        Setting<ElytraFlightModes> mode = this.getElytraFlyMode();
        return this.isActive()
            && fly != null
            && fly.isActive()
            && !this.elytraFlySuspended
            && mode != null
            && mode.get() == ElytraFlightModes.Pitch40
            && this.mc.player != null
            && this.mc.player.isFallFlying()
            && !this.movementConflict();
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        this.glideSwap.onPacketReceive(event);
    }

    @EventHandler
    private void onPacketSend(Send event) {
        this.glideSwap.onPacketSend(event);
    }

    @EventHandler(
        priority = 200
    )
    private void onGameLeft(GameLeftEvent event) {
        this.elytraFlySuspended = false;
        this.glideSwap.reset();
        this.resetFlightState();
        this.flightPlayer = null;
        this.flightWorld = null;
        this.lastDimension = null;
    }

    public String getInfoString() {
        String info = switch ((Pitch40.Rockets)this.rockets.get()) {
            case Off -> Lang.tr("free");
            case Keep -> Lang.tr("keep");
            case Boost -> this.climbsPerRocket.get() == 1 ? Lang.tr("boost") : Lang.f("boost 1/%s", this.climbsPerRocket.get());
        };
        if (this.rockets.get() != Pitch40.Rockets.Off && this.riding()) {
            info = info + " " + Lang.tr("ride");
        }

        if ((Boolean)this.guardedEconomy.get()) {
            info = info + " | " + Lang.tr(this.economyStatus);
        }

        if (this.rocket.attempts() > 0) {
            info = info + " " + Lang.f("%s/%s observed", this.rocket.observed(), this.rocket.attempts());
        }

        if (this.rocket.uncertain()) {
            info = info + " | " + Lang.tr("rocket unconfirmed");
        }

        if ((Boolean)this.chestSwap.get() && this.glideSwap.isEngaged()) {
            info = info + " | " + Lang.f("swap %s", this.glideSwap.bursts());
        }

        return info;
    }

    private RocketBoost getRocketBoost() {
        if (this.rocketBoostModule == null) {
            this.rocketBoostModule = (RocketBoost)Modules.get().get(RocketBoost.class);
        }

        return this.rocketBoostModule;
    }

    private boolean riding() {
        RocketBoost boost = this.getRocketBoost();
        return boost != null && boost.isActive();
    }

    private void syncBoost() {
        if (this.isActive()) {
            if ((Boolean)this.rocketBoost.get() && this.rockets.get() != Pitch40.Rockets.Off) {
                this.enableBoost();
            } else {
                this.disableBoost();
            }
        }
    }

    private void enableBoost() {
        RocketBoost boost = this.getRocketBoost();
        if (boost != null && !boost.isActive()) {
            boost.toggle();
            this.boostToggledByUs = boost.isActive();
        }
    }

    private void disableBoost() {
        if (this.boostToggledByUs) {
            this.boostToggledByUs = false;
            RocketBoost boost = this.getRocketBoost();
            if (boost != null && boost.isActive()) {
                boost.toggle();
            }
        }
    }

    boolean relinquishBoostOwnership(RocketBoost boost) {
        if (this.boostToggledByUs && boost != null && boost == this.rocketBoostModule && boost.isActive()) {
            this.boostToggledByUs = false;
            this.resumeBoostAfterConflict = true;
            return true;
        } else {
            return false;
        }
    }

    boolean reclaimBoostOwnership(RocketBoost boost) {
        if (!this.boostToggledByUs
            && !this.conflictPaused
            && boost != null
            && boost == this.rocketBoostModule
            && boost.isActive()
            && this.isActive()
            && this.oldValue != null
            && (Boolean)this.rocketBoost.get()
            && this.rockets.get() != Pitch40.Rockets.Off) {
            this.boostToggledByUs = true;
            this.resumeBoostAfterConflict = false;
            return true;
        } else {
            return false;
        }
    }

    private void driveBoost() {
        if (this.mc.player != null && this.mc.player.isFallFlying()) {
            RocketBoost boost = this.getRocketBoost();
            if (boost != null && boost.isActive()) {
                boost.declareTravelling();
                boost.declareHeadingPinned();
            }
        }
    }

    private void enableRecast() {
        if (this.elytraRecast == null) {
            this.elytraRecast = (ElytraRecast)Modules.get().get(ElytraRecast.class);
        }

        if (this.elytraRecast != null && !this.elytraRecast.isActive()) {
            this.elytraRecast.toggle();
            this.recastToggledByUs = this.elytraRecast.isActive();
        }
    }

    private void disableRecast() {
        if (this.recastToggledByUs) {
            this.recastToggledByUs = false;
            if (this.elytraRecast != null && this.elytraRecast.isActive()) {
                this.elytraRecast.toggle();
            }
        }
    }

    @EventHandler
    private void onActiveModulesChanged(ActiveModulesChangedEvent event) {
        if (this.recastToggledByUs && this.elytraRecast != null && !this.elytraRecast.isActive()) {
            this.recastToggledByUs = false;
        }

        if (this.boostToggledByUs && this.rocketBoostModule != null && !this.rocketBoostModule.isActive()) {
            this.boostToggledByUs = false;
        }

        if (this.elytraFlyToggledByUs && this.elytraFly != null && !this.elytraFly.isActive()) {
            this.elytraFlyToggledByUs = false;
            this.elytraFlySuspended = false;
            this.userDisabledElytraFly = true;
        }
    }

    @EventHandler(
        priority = 100
    )
    private void onAuxiliaryTick(Pre event) {
        this.refreshFlightContext();
        if (!this.releaseChangedMode()) {
            if (this.movementConflict()) {
                if (!this.conflictPaused) {
                    this.resumeBoostAfterConflict = this.resumeBoostAfterConflict | this.boostToggledByUs;
                    this.resumeRecastAfterConflict = this.recastToggledByUs;
                    this.conflictPaused = true;
                }

                Module fly = this.getElytraFly();
                if (fly != null) {
                    this.suspendElytraFly(fly);
                }

                this.disableRecast();
                this.disableBoost();
                this.resetGlideTracking();
            } else {
                if (this.conflictPaused) {
                    this.conflictPaused = false;
                    if (this.resumeBoostAfterConflict && (Boolean)this.rocketBoost.get() && this.rockets.get() != Pitch40.Rockets.Off) {
                        this.enableBoost();
                    }

                    if (this.resumeRecastAfterConflict && (Boolean)this.autoRecast.get()) {
                        this.enableRecast();
                    }

                    this.resumeBoostAfterConflict = false;
                    this.resumeRecastAfterConflict = false;
                }
            }
        }
    }

    private boolean releaseChangedMode() {
        Module fly = this.getElytraFly();
        Setting<ElytraFlightModes> mode = this.getElytraFlyMode();
        if (fly != null && (mode == null || mode.get() != ElytraFlightModes.Pitch40)) {
            this.restoreBounds();
            this.disableRecast();
            this.disableBoost();
            this.resumeElytraFlyHandlers(fly);
            this.elytraFlyToggledByUs = false;
            this.oldValue = null;
            this.conflictPaused = false;
            this.resumeBoostAfterConflict = false;
            this.resumeRecastAfterConflict = false;
            this.resetFlightState();
            return true;
        } else {
            return false;
        }
    }

    private boolean movementConflict() {
        if (this.elytraBounce == null) {
            this.elytraBounce = (ElytraBounce)Modules.get().get(ElytraBounce.class);
        }

        if (this.elytraBounce != null && this.elytraBounce.isActive() && this.elytraBounce.shouldAutoJump()) {
            return true;
        } else {
            ControlFly control = (ControlFly)Modules.get().get(ControlFly.class);
            return control != null && control.isActive() && this.mc.player != null && this.mc.player.isFallFlying();
        }
    }

    private void suspendElytraFly(Module fly) {
        if (this.elytraFlyToggledByUs && !this.elytraFlySuspended && fly.isActive()) {
            MeteorClient.EVENT_BUS.unsubscribe(fly);
            this.elytraFlySuspended = true;
        }
    }

    private void resumeElytraFlyHandlers(Module fly) {
        if (this.elytraFlySuspended) {
            this.elytraFlySuspended = false;
            if (fly.isActive()) {
                MeteorClient.EVENT_BUS.subscribe(fly);
            }
        }
    }

    private Module getElytraFly() {
        if (this.elytraFly == null) {
            this.elytraFly = Modules.get().get(ElytraFly.class);
        }

        return this.elytraFly;
    }

    private Setting<ElytraFlightModes> getElytraFlyMode() {
        if (this.elytraFlyMode == null) {
            Module fly = this.getElytraFly();
            if (fly == null) {
                return null;
            }

            this.elytraFlyMode = (Setting<ElytraFlightModes>)fly.settings.get("mode");
        }

        return this.elytraFlyMode;
    }

    private void syncLowerBoundsToElytraFly(Double value) {
        if (this.canSyncBounds() && value != null) {
            Setting<Double> elytraLower = (Setting<Double>)this.getElytraFly().settings.get("pitch40-lower-bounds");
            if (elytraLower != null) {
                this.lowerBound.capture((Double)elytraLower.get(), value);
                elytraLower.set(value);
            }
        }
    }

    private void syncUpperBoundsToElytraFly(Double value) {
        if (this.canSyncBounds() && value != null) {
            Setting<Double> elytraUpper = (Setting<Double>)this.getElytraFly().settings.get("pitch40-upper-bounds");
            if (elytraUpper != null) {
                this.upperBound.capture((Double)elytraUpper.get(), value);
                elytraUpper.set(value);
            }
        }
    }

    private boolean canSyncBounds() {
        Setting<ElytraFlightModes> mode = this.getElytraFlyMode();
        return this.isActive() && mode != null && mode.get() == ElytraFlightModes.Pitch40;
    }

    private void restoreBounds() {
        Module fly = this.getElytraFly();
        if (fly != null) {
            Setting<Double> lower = (Setting<Double>)fly.settings.get("pitch40-lower-bounds");
            Setting<Double> upper = (Setting<Double>)fly.settings.get("pitch40-upper-bounds");
            if (lower != null) {
                lower.set(this.lowerBound.release((Double)lower.get()));
            }

            if (upper != null) {
                upper.set(this.upperBound.release((Double)upper.get()));
            }
        }
    }

    public void onActivate() {
        Module fly = this.getElytraFly();
        Setting<ElytraFlightModes> mode = this.getElytraFlyMode();
        if (fly != null && mode != null) {
            this.elytraFlyToggledByUs = false;
            this.elytraFlySuspended = false;
            if (fly.isActive()) {
                fly.toggle();
            }

            this.oldValue = (ElytraFlightModes)mode.get();
            mode.set(ElytraFlightModes.Pitch40);
            this.resetFlightState();
            this.rocket.reset();
            this.conflictPaused = false;
            this.resumeBoostAfterConflict = false;
            this.resumeRecastAfterConflict = false;
            this.flightPlayer = this.mc.player;
            this.flightWorld = this.mc.level;
            this.launchRetryDelay = 0;
            this.elytraFlyRetryDelay = 0;
            this.debugTicks = 0;
            this.elytraRecast = (ElytraRecast)Modules.get().get(ElytraRecast.class);
            this.lastDimension = this.mc.level != null ? this.mc.level.dimension() : null;
            this.userDisabledElytraFly = false;
            this.waitingNoticeShown = false;
            this.noRocketsNoticeShown = false;
            this.clickBlockedTicks = 0;
            this.inputBlockedNoticeShown = false;
            this.wasElytraFlyActive = fly.isActive();
            this.glideSwap.reset();
            this.syncLowerBoundsToElytraFly((Double)this.pitch40LowerBounds.get());
            this.syncUpperBoundsToElytraFly((Double)this.pitch40UpperBounds.get());
            this.syncBoost();
            if ((Boolean)this.autoRecast.get()) {
                this.enableRecast();
            }
        } else {
            this.error("ElytraFly not available.", new Object[0]);
            this.toggle();
        }
    }

    public void onDeactivate() {
        this.restoreBounds();
        Module fly = this.getElytraFly();
        if (fly != null) {
            Setting<ElytraFlightModes> mode = this.getElytraFlyMode();
            if (fly.isActive() && mode != null && mode.get() == ElytraFlightModes.Pitch40) {
                fly.toggle();
            } else {
                this.resumeElytraFlyHandlers(fly);
            }

            if (!fly.isActive() && mode != null && this.oldValue != null && mode.get() == ElytraFlightModes.Pitch40) {
                mode.set(this.oldValue);
            }
        }

        this.oldValue = null;
        this.elytraFlyToggledByUs = false;
        this.elytraFlySuspended = false;
        this.disableRecast();
        this.disableBoost();
        this.glideSwap.reset();
        this.resetFlightState();
        this.conflictPaused = false;
        this.resumeBoostAfterConflict = false;
        this.resumeRecastAfterConflict = false;
        this.flightPlayer = null;
        this.flightWorld = null;
        this.noRocketsNoticeShown = false;
        this.clickBlockedTicks = 0;
        this.inputBlockedNoticeShown = false;
    }

    @EventHandler(
        priority = -100
    )
    private void onTick(Pre event) {
        if (this.isActive()) {
            if (this.mc.player != null && this.mc.level != null) {
                WaypointFollower follower = (WaypointFollower)Modules.get().get(WaypointFollower.class);
                this.waypointRocket = this.waypointRocket | (follower != null && follower.consumeRocketRequest(this));
                if (this.launchRetryDelay > 0) {
                    this.launchRetryDelay--;
                }

                if (this.mc.player.isFallFlying()) {
                    TickPacer.arm();
                }

                this.attachedRockets = this.attachedRocketIds();
                this.trackRocket();
                if (this.releaseChangedMode()) {
                    this.glideSwap.tick(false);
                } else if (this.movementConflict()) {
                    this.resetGlideTracking();
                    this.glideSwap.tick(false);
                } else {
                    this.driveBoost();
                    Module fly = this.getElytraFly();
                    if (fly != null) {
                        boolean elytraRecastRecovering = this.elytraRecast != null && this.elytraRecast.isActive() && this.elytraRecast.isRecovering();
                        ResourceKey<Level> currentDimension = this.mc.level.dimension();
                        if (this.lastDimension != null && !this.lastDimension.equals(currentDimension)) {
                            this.info("Dimension changed! Syncing bounds to ElytraFly.", new Object[0]);
                            this.lastDimension = currentDimension;
                            this.glideSwap.reset();
                            this.userDisabledElytraFly = false;
                            this.waitingNoticeShown = false;
                            this.noRocketsNoticeShown = false;
                            this.clickBlockedTicks = 0;
                            this.inputBlockedNoticeShown = false;
                            this.elytraFlyRetryDelay = 0;
                            this.syncLowerBoundsToElytraFly((Double)this.pitch40LowerBounds.get());
                            this.syncUpperBoundsToElytraFly((Double)this.pitch40UpperBounds.get());
                            this.resetGlideTracking();
                        } else {
                            this.lastDimension = currentDimension;
                            boolean elytraFlyActive = fly.isActive() && !this.elytraFlySuspended;
                            if (this.wasElytraFlyActive && !fly.isActive()) {
                                this.userDisabledElytraFly = true;
                            }

                            this.wasElytraFlyActive = elytraFlyActive;
                            boolean wantBurst = this.rocketWanted;
                            this.rocketWanted = false;
                            boolean supportedGlide = this.mc.player.isAlive()
                                && this.mc.player.isFallFlying()
                                && !this.mc.player.onGround()
                                && !this.mc.player.isPassenger()
                                && !this.mc.player.isInWater()
                                && !this.mc.player.isInLava();
                            boolean rocketBurst = wantBurst
                                && elytraFlyActive
                                && supportedGlide
                                && !elytraRecastRecovering
                                && this.rockets.get() != Pitch40.Rockets.Off
                                && !this.rocketInFlight()
                                && Utils.fireworkAtHand(this.mc);
                            boolean economyFirst = (Boolean)this.guardedEconomy.get() && elytraFlyActive && supportedGlide && !elytraRecastRecovering;
                            boolean economyReady = false;
                            if (economyFirst) {
                                this.trackGlideCycle();
                                economyReady = this.steerEconomy();
                            } else {
                                this.economyPosition = null;
                                this.releaseEconomyAim();
                            }

                            this.glideSwap.tick((Boolean)this.chestSwap.get() && elytraFlyActive && supportedGlide && !elytraRecastRecovering, rocketBurst);
                            if (!elytraFlyActive) {
                                this.resetGlideTracking();
                                boolean isValidDimension = Level.OVERWORLD.equals(currentDimension) || Level.END.equals(currentDimension);
                                if (this.elytraFlyRetryDelay > 0) {
                                    this.elytraFlyRetryDelay--;
                                } else {
                                    if (!this.userDisabledElytraFly && isValidDimension) {
                                        if (elytraRecastRecovering || !this.meetsPitch40ModeBounds() || this.elytraFlySuspended && !ChestSwapGlide.gliderWorn()
                                            )
                                         {
                                            if (!this.waitingNoticeShown) {
                                                this.info("Waiting until back above Pitch40 bounds to re-enable ElytraFly.", new Object[0]);
                                                this.waitingNoticeShown = true;
                                            }

                                            return;
                                        }

                                        this.syncLowerBoundsToElytraFly((Double)this.pitch40LowerBounds.get());
                                        this.syncUpperBoundsToElytraFly((Double)this.pitch40UpperBounds.get());
                                        if (this.elytraFlySuspended) {
                                            fly.settings.onActivated();
                                            fly.onActivate();
                                            if (fly.isActive()) {
                                                this.resumeElytraFlyHandlers(fly);
                                            } else {
                                                this.elytraFlySuspended = false;
                                                this.elytraFlyToggledByUs = false;
                                            }
                                        } else {
                                            fly.toggle();
                                        }

                                        if (fly.isActive()) {
                                            this.elytraFlyToggledByUs = true;
                                            this.wasElytraFlyActive = true;
                                            this.userDisabledElytraFly = false;
                                            this.elytraFlyRetryDelay = 0;
                                            this.waitingNoticeShown = false;
                                        } else {
                                            this.elytraFlyRetryDelay = 20;
                                        }
                                    }
                                }
                            } else if (supportedGlide && !elytraRecastRecovering) {
                                if (!economyFirst) {
                                    this.trackGlideCycle();
                                }

                                if (!economyFirst || economyReady) {
                                    this.spendRocket(elytraRecastRecovering);
                                }

                                this.debugLine();
                            } else {
                                this.resetGlideTracking();
                                this.rocketWanted = false;
                            }
                        }
                    }
                }
            }
        }
    }

    private boolean steerEconomy() {
        Vec3 position = this.mc.player.position();
        Vec3 velocity = this.economyPosition == null ? null : position.subtract(this.economyPosition);
        this.economyPosition = position;
        if (velocity != null && !(velocity.length() > 40.0)) {
            RocketBoost boost = this.getRocketBoost();
            if (this.riding() && !boost.guardedFlight()) {
                this.economyStatus = "enable guarded-flight";
                this.releaseEconomyAim();
                return false;
            } else {
                double gravity = this.mc.player.getAttributeValue(Attributes.GRAVITY);
                if (Double.isFinite(gravity)
                    && !(gravity < 0.0)
                    && !this.mc.player.onClimbable()
                    && !this.mc.player.hasEffect(MobEffects.LEVITATION)
                    && !this.mc.player.noPhysics) {
                    double y = position.y;
                    double lower = (Double)this.pitch40LowerBounds.get();
                    double upper = (Double)this.pitch40UpperBounds.get();
                    this.economyEmergency = this.waypointRocket || y + Math.min(0.0, velocity.y) * 8.0 < lower + 8.0;
                    this.economyNeedsRocket = this.economyEmergency || this.cycle.needsRocket;
                    boolean spending = this.rockets.get() != Pitch40.Rockets.Off
                        && this.economyNeedsRocket
                        && TravelForecast.maySpend(this.rocketCount(), (Integer)this.rocketReserve.get(), this.economyEmergency);
                    boolean powered = this.isRocketBoosting() || this.riding() && boost.observedWindow();
                    boolean possible = powered || this.rocket.pending() || spending;
                    TravelForecast.Model model = new TravelForecast.Model(
                        gravity,
                        this.mc.player.hasEffect(MobEffects.SLOW_FALLING),
                        this.riding() ? boost.windowThreshold() : 0.0,
                        RocketBoost.antiTickSkipping(),
                        0.0,
                        this.riding() ? boost.pitchAlignmentDegrees() : 0.0,
                        this.riding() ? boost.speedCap() : 0.1
                    );
                    RotationUtils rotation = RotationUtils.getInstance();
                    if (!rotation.isOwner(null) && !rotation.isOwner(this)) {
                        this.economyStatus = "movement owner";
                        return false;
                    } else {
                        Vec3 lastLook = Vec3.directionFromRotation(rotation.getServerPitch(), rotation.getServerYaw());
                        float yaw = this.mc.player.getYRot();
                        float preferred = !this.economyEmergency && !spending
                            ? (y >= upper - 8.0 ? 20.0F : (velocity.y > 0.02 ? -5.0F : 10.0F))
                            : -30.0F;

                        for (float pitch : new float[]{preferred, 0.0F, -15.0F, 30.0F}) {
                            double score = TravelForecast.score(
                                velocity,
                                lastLook,
                                yaw,
                                TravelForecast.held(pitch),
                                model,
                                possible,
                                Math.min(0.0, lower - 8.0 - y),
                                Math.max(0.0, upper + 8.0 - y),
                                (offset, step) -> FlightPathClearance.isClear(this.mc.player, this.mc.level, offset, step)
                            );
                            if (Double.isFinite(score)) {
                                if (!rotation.setRotationFullInstant(this, 0, yaw, pitch)) {
                                    return false;
                                }

                                this.economyStatus = powered ? "observed burn" : (spending ? "recovery burn" : "coast / reserve");
                                return true;
                            }
                        }

                        this.economyStatus = "preview blocked";
                        this.releaseEconomyAim();
                        if (this.riding()) {
                            boost.suppress();
                        }

                        return false;
                    }
                } else {
                    this.economyStatus = "unsupported movement";
                    this.releaseEconomyAim();
                    return false;
                }
            }
        } else {
            this.economyStatus = "calibrating";
            this.releaseEconomyAim();
            return false;
        }
    }

    private int rocketCount() {
        int count = this.mc.player.getOffhandItem().is(Items.FIREWORK_ROCKET) ? this.mc.player.getOffhandItem().getCount() : 0;

        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = this.mc.player.getInventory().getItem(slot);
            if (stack.is(Items.FIREWORK_ROCKET)) {
                count += stack.getCount();
            }
        }

        return count;
    }

    private void releaseEconomyAim() {
        RotationUtils rotation = RotationUtils.getInstance();
        if (rotation.isOwner(this)) {
            rotation.clearRotations(this);
        }
    }

    private boolean meetsPitch40ModeBounds() {
        return validStartingHeight(this.mc.player.getY(), (Double)this.pitch40UpperBounds.get(), (Double)this.pitch40LowerBounds.get());
    }

    static boolean validStartingHeight(double y, double upper, double lower) {
        return Double.isFinite(y) && Double.isFinite(upper) && Double.isFinite(lower) && y >= upper && y - 40.0 >= lower;
    }

    private void resetGlideTracking() {
        this.waypointRocket = false;
        this.economyPosition = null;
        this.economyEmergency = this.economyNeedsRocket = false;
        this.releaseEconomyAim();
        this.cycle.reset();
        this.lastGlidePosition = null;
        this.rocketWanted = false;
    }

    private void armFirstClimb() {
        this.resetGlideTracking();
    }

    private void resetFlightState() {
        this.resetGlideTracking();
        this.rocket.clearPending();
        this.attachedRockets = Set.of();
        this.blocksSinceRocket = 0.0;
        this.launchRetryDelay = 0;
        this.elytraFlyRetryDelay = 0;
        this.noRocketsNoticeShown = false;
        this.clickBlockedTicks = 0;
        this.inputBlockedNoticeShown = false;
    }

    private void refreshFlightContext() {
        if (this.flightPlayer != this.mc.player || this.flightWorld != this.mc.level) {
            this.flightPlayer = this.mc.player;
            this.flightWorld = this.mc.level;
            this.resetFlightState();
            this.glideSwap.reset();
            Module fly = this.getElytraFly();
            if (fly != null) {
                this.suspendElytraFly(fly);
            }
        }
    }

    public static void beforeTeleportApplied() {
        Pitch40 module = (Pitch40)Modules.get().get(Pitch40.class);
        if (module != null && module.isActive()) {
            module.lastGlidePosition = null;
        }
    }

    private void trackGlideCycle() {
        Vec3 position = this.mc.player.position();
        if (this.lastGlidePosition != null) {
            this.blocksSinceRocket = this.blocksSinceRocket + position.subtract(this.lastGlidePosition).horizontalDistance();
        }

        this.lastGlidePosition = position;
        double playerY = this.mc.player.getY();
        double velocityY = this.mc.player.getDeltaMovement().y;
        boolean shortApex = this.cycle
            .sample(
                playerY,
                velocityY,
                (Pitch40.Rockets)this.rockets.get(),
                (Double)this.pitch40UpperBounds.get(),
                (Double)this.heightTolerance.get(),
                (Integer)this.climbsPerRocket.get(),
                this.riding()
            );
        if (shortApex && BepSettings.debug()) {
            this.info(
                "Top of the climb at Y %.0f, %.0f short of the upper bounds: a rocket on the next climb.",
                new Object[]{this.cycle.peakY, (Double)this.pitch40UpperBounds.get() - this.cycle.peakY}
            );
        }
    }

    private double getSpeedBPS() {
        return this.mc.player.getDeltaMovement().length() * 20.0;
    }

    private boolean isClimbing() {
        return this.mc.player.getXRot() < 0.0F || this.mc.player.getDeltaMovement().y > 0.02;
    }

    private boolean isRocketBoosting() {
        return !this.attachedRockets.isEmpty();
    }

    private Set<Integer> attachedRocketIds() {
        return this.mc.player != null && this.mc.level != null
            ? this.mc
                .level
                .getEntitiesOfClass(
                    FireworkRocketEntity.class,
                    this.mc.player.getBoundingBox().inflate(2.0),
                    entity -> ((FireworkRocketEntityAccessor)entity).getAttachedToEntity() == this.mc.player
                )
                .stream()
                .<Integer>map(Entity::getId)
                .collect(Collectors.toUnmodifiableSet())
            : Set.of();
    }

    private void trackRocket() {
        if (this.rocket.tick(this.attachedRockets) == RocketLaunchTracker.Observation.UNCONFIRMED && BepSettings.debug()) {
            this.warning("Rocket attachment not observed after %d ticks; firing again.", new Object[]{40});
        }
    }

    private boolean rocketInFlight() {
        return this.rocket.pending() || this.isRocketBoosting();
    }

    private void spendRocket(boolean recovering) {
        if (this.rockets.get() != Pitch40.Rockets.Off) {
            if (this.mc.player.isFallFlying()) {
                if (recovering) {
                    this.cycle.needsRocket = false;
                    this.cycle.rideArmed = false;
                } else {
                    double playerY = this.mc.player.getY();
                    Vec3 velocity = this.mc.player.getDeltaMovement();
                    double floor = (Double)this.pitch40LowerBounds.get();
                    boolean emergency = this.waypointRocket || playerY < floor - 10.0 && (velocity.length() < 0.8 || playerY < floor - 30.0);
                    if ((Boolean)this.guardedEconomy.get()) {
                        emergency = this.economyEmergency;
                        if (!this.economyNeedsRocket || !TravelForecast.maySpend(this.rocketCount(), (Integer)this.rocketReserve.get(), emergency)) {
                            return;
                        }

                        RotationUtils rotation = RotationUtils.getInstance();
                        if (!rotation.isOwner(this) || rotation.getSentPitch() >= 0.0F) {
                            return;
                        }

                        Vec3 look = Vec3.directionFromRotation(rotation.getSentPitch(), rotation.getSentYaw());
                        if (!emergency && !this.riding() && velocity.dot(look) >= 0.7) {
                            return;
                        }
                    }

                    if ((Boolean)this.guardedEconomy.get() || this.cycle.needsRocket || emergency) {
                        if (this.rocketInFlight()) {
                            this.waypointRocket = false;
                        } else {
                            if (!emergency && !(Boolean)this.guardedEconomy.get()) {
                                if (this.riding()) {
                                    if (this.cycle.goingUp && this.mc.player.getXRot() >= 5.0F) {
                                        this.cycle.rideArmed = true;
                                    }

                                    if (!this.cycle.rideArmed) {
                                        return;
                                    }
                                } else {
                                    if (!this.isClimbing()) {
                                        return;
                                    }

                                    if (velocity.dot(this.mc.player.getLookAngle()) >= 0.7) {
                                        return;
                                    }
                                }
                            }

                            if (this.launchRetryDelay <= 0) {
                                if (!this.glideSwap.isServerGliding()) {
                                    this.rocketWanted = true;
                                } else {
                                    int used = Utils.firework(this.mc, false);
                                    if (used == -2) {
                                        if (++this.clickBlockedTicks >= 40 && !this.inputBlockedNoticeShown) {
                                            this.warning(
                                                "No rocket could be lit for 2 seconds: one still on its way from the inventory waits on an open container, an item on the cursor or another inventory action, or another module holds the hotbar.",
                                                new Object[0]
                                            );
                                            this.inputBlockedNoticeShown = true;
                                        }
                                    } else {
                                        this.clickBlockedTicks = 0;
                                        if (used < 0) {
                                            this.launchRetryDelay = 20;
                                            if (!this.noRocketsNoticeShown) {
                                                this.warning("No firework rockets available.", new Object[0]);
                                                this.noRocketsNoticeShown = true;
                                            }
                                        } else {
                                            this.noRocketsNoticeShown = false;
                                            this.clickBlockedTicks = 0;
                                            this.inputBlockedNoticeShown = false;
                                            this.cycle.needsRocket = false;
                                            this.cycle.rideArmed = false;
                                            this.waypointRocket = false;
                                            this.rocket.begin(this.attachedRockets);
                                            if (BepSettings.debug()) {
                                                this.info(
                                                    "Rocket request %d %s at Y %.0f, pitch %.0f, (highlight)%.0f b/s(default), %.0f blocks since the last one%s.",
                                                    new Object[]{
                                                        this.rocket.attempts(),
                                                        emergency ? "under the floor" : (this.cycle.rocketForBoost ? "for the boost" : "to hold the corridor"),
                                                        playerY,
                                                        this.mc.player.getXRot(),
                                                        this.getSpeedBPS(),
                                                        this.blocksSinceRocket,
                                                        this.riding() ? ", RocketBoost riding it" : ""
                                                    }
                                                );
                                            }

                                            this.blocksSinceRocket = 0.0;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private String flightContext() {
        if (this.mc.player == null) {
            return "no player";
        } else {
            Vec3 velocity = this.mc.player.getDeltaMovement();
            String rocketStatus = this.rocket.pending()
                ? "rocket requested " + this.rocket.age() + " ticks ago, attachment unconfirmed"
                : (this.isRocketBoosting() ? "a rocket attached" : "no rocket");
            return String.format(
                "%s at %.0f b/s (%.1f vertical), pitch %.0f, Y %.0f, %s%s",
                this.cycle.goingUp ? "climb" : "dive",
                velocity.horizontalDistance() * 20.0,
                velocity.y * 20.0,
                this.mc.player.getXRot(),
                this.mc.player.getY(),
                rocketStatus,
                this.riding() ? ", RocketBoost riding" : ""
            );
        }
    }

    private void debugLine() {
        if (BepSettings.debug() && ++this.debugTicks >= 40) {
            this.debugTicks = 0;
            Vec3 velocity = this.mc.player.getDeltaMovement();
            this.info(
                "%.1f b/s | %.1f b/s vertical | Y %.0f | pitch %.0f | %d rocket requests, %.0f blocks since%s%s | %s, %d catch-up ticks paced",
                new Object[]{
                    velocity.horizontalDistance() * 20.0,
                    velocity.y * 20.0,
                    this.mc.player.getY(),
                    this.mc.player.getXRot(),
                    this.rocket.attempts(),
                    this.blocksSinceRocket,
                    this.riding() ? " | ride" : "",
                    this.chestSwap.get() && this.glideSwap.isEngaged() ? " | chest swap " + this.glideSwap.stats() : "",
                    this.glideSwap.telemetry(),
                    TickPacer.takeDeferred()
                }
            );
        }
    }

    static final class GlideCycle {
        boolean started;
        boolean goingUp;
        boolean needsRocket;
        boolean rocketForBoost;
        boolean rideArmed;
        int climbs;
        double peakY;

        GlideCycle() {
        }

        void reset() {
            this.started = false;
            this.goingUp = false;
            this.needsRocket = false;
            this.rocketForBoost = false;
            this.rideArmed = false;
            this.climbs = 0;
            this.peakY = 0.0;
        }

        boolean sample(double y, double velocityY, Pitch40.Rockets mode, double upper, double tolerance, int climbsPerRocket, boolean riding) {
            if (Double.isFinite(y)
                && Double.isFinite(velocityY)
                && Double.isFinite(upper)
                && Double.isFinite(tolerance)
                && !(tolerance < 0.0)
                && climbsPerRocket >= 1) {
                if (!this.started) {
                    this.started = true;
                    this.peakY = y;
                    this.needsRocket = mode == Pitch40.Rockets.Boost;
                    this.rocketForBoost = this.needsRocket;
                }

                boolean wasGoingUp = this.goingUp;
                if (velocityY > 0.02) {
                    this.goingUp = true;
                } else if (velocityY < -0.02) {
                    this.goingUp = false;
                }

                if (!wasGoingUp && this.goingUp) {
                    this.peakY = y;
                }

                if (wasGoingUp || this.goingUp) {
                    this.peakY = Math.max(this.peakY, y);
                }

                if (wasGoingUp && !this.goingUp) {
                    this.climbs++;
                    boolean shortApex = mode != Pitch40.Rockets.Off && upper - this.peakY > tolerance;
                    boolean boostTurn = mode == Pitch40.Rockets.Boost && this.climbs % climbsPerRocket == 0;
                    if (this.needsRocket && riding) {
                        this.rideArmed = true;
                    }

                    if (shortApex || boostTurn) {
                        this.needsRocket = true;
                        this.rocketForBoost = boostTurn;
                    }

                    return shortApex;
                } else {
                    return false;
                }
            } else {
                this.reset();
                return false;
            }
        }
    }

    static final class OwnedBound {
        private Double previous;
        private Double written;

        OwnedBound() {
        }

        void capture(double current, double desired) {
            if (this.written == null || Double.compare(current, this.written) != 0) {
                this.previous = current;
            }

            this.written = desired;
        }

        double release(double current) {
            double restored = this.written != null && Double.compare(current, this.written) == 0 ? this.previous : current;
            this.previous = null;
            this.written = null;
            return restored;
        }
    }

    public static enum Rockets {
        Off,
        Keep,
        Boost;

        private Rockets() {
        }
    }
}
