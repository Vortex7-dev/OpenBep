package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.ChestPieces;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.ChestSwapReconciler;
import bep.hax.util.GrimUtils;
import bep.hax.util.Lang;
import bep.hax.util.RocketLaunchTracker;
import bep.hax.util.Utils;
import java.util.Set;
import java.util.stream.Collectors;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.util.Hand;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.world.World;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.world.RaycastContext.FluidHandling;
import net.minecraft.world.RaycastContext.ShapeType;

public class ElytraRecast extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgWallSafety = this.settings.createGroup("Wall Safety");
    private final SettingGroup sgNether = this.settings.createGroup("Nether");
    private final SettingGroup sgOverworld = this.settings.createGroup("Overworld/End");
    private final Setting<Boolean> disableIfNoRockets = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("disable-if-no-rockets"))
                        .description("Automatically disable ElytraRecast when no firework rockets are available."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> activationDelay = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("activation-delay"))
                        .description("Ticks to wait between jump and elytra activation attempts."))
                    .defaultValue(3))
                .range(1, 20)
                .sliderRange(1, 20)
                .build()
        );
    private final Setting<Integer> rocketDelay = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("rocket-delay"))
                        .description("Minimum ticks between rocket usages during ascent."))
                    .defaultValue(15))
                .range(5, 60)
                .sliderRange(5, 60)
                .build()
        );
    private final Setting<Boolean> smartRockets = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("smart-rockets"))
                        .description("Only fire a rocket when the previous boost has run out and climb speed drops, instead of on a fixed timer."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Double> minClimbSpeed = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("min-climb-speed"))
                        .description("Fire the next rocket only when vertical speed drops below this during ascent."))
                    .defaultValue(0.5)
                    .range(0.0, 2.0)
                    .sliderRange(0.0, 2.0)
                    .visible(this.smartRockets::get))
                .build()
        );
    private final Setting<Integer> wallClearance = this.sgWallSafety
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("wall-clearance"))
                        .description("Blocks of clear space needed in the look direction before firing a rocket. Prevents boosting into walls."))
                    .defaultValue(20))
                .range(5, 50)
                .sliderRange(5, 50)
                .build()
        );
    private final Setting<ElytraRecast.WallHitAction> wallHitAction = this.sgWallSafety
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("on-wall-hit"))
                        .description("What to do when you take fly-into-wall damage."))
                    .defaultValue(ElytraRecast.WallHitAction.Pause))
                .build()
        );
    private final Setting<Integer> pauseDuration = this.sgWallSafety
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("pause-duration"))
                            .description("Ticks to pause recovery after taking wall damage."))
                        .defaultValue(20))
                    .range(0, 200)
                    .sliderRange(0, 200)
                    .visible(() -> this.wallHitAction.get() == ElytraRecast.WallHitAction.Pause))
                .build()
        );
    private final Setting<Integer> maxWallHits = this.sgWallSafety
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("max-wall-hits"))
                            .description("Disable after this many wall impacts without 30 seconds of damage-free flight."))
                        .defaultValue(3))
                    .range(1, 10)
                    .sliderRange(1, 10)
                    .visible(() -> this.wallHitAction.get() == ElytraRecast.WallHitAction.Pause))
                .build()
        );
    private final Setting<Double> rotationSpeed = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("rotation-speed"))
                    .description("Degrees per tick to adjust pitch when ascending. Lower = smoother & more realistic."))
                .defaultValue(3.0)
                .range(0.5, 15.0)
                .sliderRange(0.5, 15.0)
                .build()
        );
    private final Setting<Double> targetPitch = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("target-pitch"))
                    .description("Target pitch angle when ascending. Negative = looking up."))
                .defaultValue(-70.0)
                .range(-89.0, 0.0)
                .sliderRange(-89.0, 0.0)
                .build()
        );
    private final Setting<Integer> netherFallDelay = this.sgNether
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("fall-delay"))
                        .description(
                            "Ticks to wait after losing flight in mid air before recovering, in the Nether and under Pitch40, so a glide lost up high is re-deployed at once."
                        ))
                    .defaultValue(5))
                .range(1, 40)
                .sliderRange(1, 40)
                .build()
        );
    private final Setting<Boolean> usePitch40Bounds = this.sgOverworld
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("use-pitch40-bounds"))
                        .description(
                            "Take altitudes from Pitch40's bounds: recover below its lower bounds, ascend above its upper. Uses the settings below when Pitch40 is inactive."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> overworldTargetAltitude = this.sgOverworld
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("target-altitude"))
                            .description("Target Y level to ascend to in Overworld/End. Ignored if use-pitch40-bounds is enabled."))
                        .defaultValue(360))
                    .sliderRange(50, 400)
                    .visible(() -> !(Boolean)this.usePitch40Bounds.get()))
                .build()
        );
    private final Setting<Integer> overworldMinAltitude = this.sgOverworld
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("min-altitude"))
                            .description("Trigger recovery if Y drops below this in Overworld/End. Ignored if use-pitch40-bounds is enabled."))
                        .defaultValue(310))
                    .sliderRange(10, 400)
                    .visible(() -> !(Boolean)this.usePitch40Bounds.get()))
                .build()
        );
    private static final int WALL_HIT_RESET_TICKS = 600;
    private static final int PITCH40_DEFER_BLOCKS = 30;
    private static final int GLIDER_WAIT_TICKS = 40;
    private static final int NO_GLIDER_PAUSE_TICKS = 100;
    private static final int GLIDER_STAGE_TICKS = 10;
    private ElytraRecast.State state;
    private int tickCounter;
    private int rocketTickCounter;
    private int notGlidingTicks;
    private boolean netherRocketUsed;
    private Pitch40 pitch40Util;
    private int pauseTicks;
    private int wallHits;
    private int ticksSinceWallHit;
    private volatile boolean pendingWallHit;
    private final RocketLaunchTracker rocket = new RocketLaunchTracker();
    private Set<Integer> attachedRockets = Set.of();
    private Object flightPlayer;
    private Object flightWorld;
    private boolean jumpKeyDown;
    private int clickBlockedTicks;
    private boolean rocketShortage;
    private boolean noGliderWarned;
    private int noGliderTicks;
    private int groundedTicks;
    private boolean groundStuckWarned;

    public ElytraRecast() {
        super(Bep.HUNT_CATEGORY, "ElytraRecast", "Flight recovery fallback. Monitors and recovers when you stop flying or drop too low.");
    }

    public boolean isRecovering() {
        return this.state == ElytraRecast.State.JUMPING || this.state == ElytraRecast.State.ACTIVATING || this.state == ElytraRecast.State.ASCENDING;
    }

    public void onActivate() {
        this.resetRecovery();
        if (this.mc.player != null) {
            if (!this.gliderReachable()) {
                if (ChestPieces.isGlider(this.mc.player.getEquippedStack(EquipmentSlot.CHEST))) {
                    this.warning("The worn elytra is about to break and there is no spare - waiting. Repair or replace it.", new Object[0]);
                } else {
                    this.warning("No elytra worn, in a hand or in the inventory - nothing to deploy until there is one.", new Object[0]);
                }

                this.noGliderWarned = true;
            }

            if (BepSettings.debug()) {
                this.info("Monitoring flight...", new Object[0]);
            }
        }
    }

    private void resetRecovery() {
        this.releaseJumpKey();
        SwapManager.getInstance().releaseNow(this);
        DeepSwapManager.getInstance().restoreNow(this);
        this.flightPlayer = this.mc.player;
        this.flightWorld = this.mc.world;
        this.tickCounter = 0;
        this.rocketTickCounter = 0;
        this.notGlidingTicks = 0;
        this.netherRocketUsed = false;
        this.pitch40Util = (Pitch40)Modules.get().get(Pitch40.class);
        this.pauseTicks = 0;
        this.wallHits = 0;
        this.ticksSinceWallHit = 0;
        this.pendingWallHit = false;
        this.rocket.reset();
        this.attachedRockets = Set.of();
        this.clickBlockedTicks = 0;
        this.rocketShortage = false;
        this.noGliderWarned = false;
        this.noGliderTicks = 0;
        this.groundedTicks = 0;
        this.groundStuckWarned = false;
        this.state = ElytraRecast.State.MONITORING;
    }

    public void onDeactivate() {
        this.releaseJumpKey();
        SwapManager.getInstance().releaseNow(this);
        DeepSwapManager.getInstance().restoreNow(this);
        this.rocket.reset();
        this.attachedRockets = Set.of();
        this.flightPlayer = this.flightWorld = null;
        this.state = null;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.onDeactivate();
    }

    @EventHandler(
        priority = -200
    )
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null) {
            if (this.state == null || this.flightPlayer != this.mc.player || this.flightWorld != this.mc.world) {
                this.resetRecovery();
            }

            if (this.mc.player.isAlive() && !this.mc.player.hasVehicle() && !this.mc.player.isSpectator()) {
                this.trackRocket();
                if (maceOwnsFlight()) {
                    this.releaseJumpKey();
                } else {
                    if (this.pendingWallHit) {
                        this.pendingWallHit = false;
                        this.handleWallHit();
                        if (!this.isActive()) {
                            return;
                        }
                    }

                    this.ticksSinceWallHit++;
                    if (this.wallHits > 0 && this.ticksSinceWallHit > 600) {
                        this.wallHits = 0;
                    }

                    this.tickCounter++;
                    this.rocketTickCounter++;
                    switch (this.state) {
                        case MONITORING:
                            this.handleMonitoring();
                            break;
                        case JUMPING:
                            this.handleJumping();
                            break;
                        case ACTIVATING:
                            this.handleActivating();
                            break;
                        case ASCENDING:
                            this.handleAscending();
                    }
                }
            } else {
                this.resetRecovery();
            }
        } else {
            this.releaseJumpKey();
        }
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        if (this.mc.player != null) {
            if (event.packet instanceof EntityDamageS2CPacket packet) {
                if (packet.entityId() == this.mc.player.getId()) {
                    if (packet.sourceType().matchesKey(DamageTypes.FLY_INTO_WALL)) {
                        this.pendingWallHit = true;
                    }
                }
            }
        }
    }

    private void handleWallHit() {
        this.wallHits++;
        this.ticksSinceWallHit = 0;
        if (this.wallHitAction.get() == ElytraRecast.WallHitAction.Disable) {
            this.error("Flew into a wall! Disabling.", new Object[0]);
            this.toggle();
        } else if (this.wallHits >= (Integer)this.maxWallHits.get()) {
            this.error("Flew into a wall %s times! Disabling.", new Object[]{this.wallHits});
            this.toggle();
        } else {
            this.warning(
                "Flew into a wall (%s/%s)! Pausing recovery for %s ticks.", new Object[]{this.wallHits, this.maxWallHits.get(), this.pauseDuration.get()}
            );
            this.releaseJumpKey();
            this.state = ElytraRecast.State.MONITORING;
            this.pauseTicks = (Integer)this.pauseDuration.get();
            this.tickCounter = 0;
            this.notGlidingTicks = 0;
            this.netherRocketUsed = false;
        }
    }

    private void handleMonitoring() {
        if (this.pauseTicks > 0) {
            this.pauseTicks--;
            this.notGlidingTicks = 0;
        } else {
            boolean currentlyGliding = this.mc.player.isGliding();
            double currentY = this.mc.player.getY();
            if (this.isInNether()) {
                if (!currentlyGliding) {
                    this.notGlidingTicks++;
                    if (this.notGlidingTicks >= (Integer)this.netherFallDelay.get()) {
                        if (BepSettings.debug()) {
                            this.info("Nether: Flight stopped for " + this.notGlidingTicks + " ticks! Recovering...", new Object[0]);
                        }

                        this.triggerRecovery();
                        this.notGlidingTicks = 0;
                        return;
                    }
                } else {
                    this.notGlidingTicks = 0;
                }
            } else {
                double minAlt = this.getEffectiveMinAltitude();
                if (!currentlyGliding && !this.mc.player.isOnGround() && this.pitch40Util != null && this.pitch40Util.isActive()) {
                    this.notGlidingTicks++;
                    if (this.notGlidingTicks >= (Integer)this.netherFallDelay.get()) {
                        if (BepSettings.debug()) {
                            this.info("Flight stopped for " + this.notGlidingTicks + " ticks at Y=" + (int)currentY + "! Recovering...", new Object[0]);
                        }

                        this.triggerRecovery();
                        this.notGlidingTicks = 0;
                        return;
                    }
                } else {
                    this.notGlidingTicks = 0;
                }

                if (currentY < minAlt) {
                    if (!currentlyGliding) {
                        if (BepSettings.debug()) {
                            this.info("Below min altitude (Y=" + (int)currentY + " < " + (int)minAlt + ") and not flying! Recovering...", new Object[0]);
                        }

                        this.triggerRecovery();
                        return;
                    }

                    if (!this.pitch40HoldsCorridor() || currentY < minAlt - 30.0) {
                        if (BepSettings.debug()) {
                            this.info("Altitude too low (Y=" + (int)currentY + " < " + (int)minAlt + ")! Ascending...", new Object[0]);
                        }

                        this.triggerRecovery();
                        return;
                    }
                }
            }
        }
    }

    private static boolean maceOwnsFlight() {
        ElytraMace mace = (ElytraMace)Modules.get().get(ElytraMace.class);
        return mace != null && mace.isActive() && mace.isFlying();
    }

    private boolean pitch40HoldsCorridor() {
        return this.pitch40Util != null && this.pitch40Util.isActive() && this.pitch40Util.holdsCorridor();
    }

    private double getEffectiveMinAltitude() {
        return this.usePitch40Bounds.get() && this.pitch40Util != null && this.pitch40Util.isActive()
            ? (Double)this.pitch40Util.pitch40LowerBounds.get() - 10.0
            : ((Integer)this.overworldMinAltitude.get()).intValue();
    }

    private double getEffectiveTargetAltitude() {
        return this.usePitch40Bounds.get() && this.pitch40Util != null && this.pitch40Util.isActive()
            ? Math.max((Double)this.pitch40Util.pitch40UpperBounds.get(), (Double)this.pitch40Util.pitch40LowerBounds.get() + 40.0) + 2.0
            : ((Integer)this.overworldTargetAltitude.get()).intValue();
    }

    private void triggerRecovery() {
        if (!this.gliderReachable()) {
            this.waitForGlider();
        } else {
            if (!this.hasRockets()) {
                if ((Boolean)this.disableIfNoRockets.get()) {
                    this.error("No firework rockets available! Disabling ElytraRecast.", new Object[0]);
                    this.toggle();
                    return;
                }

                this.warning("No firework rockets available! Recovery may fail.", new Object[0]);
            }

            this.tickCounter = 0;
            this.rocketTickCounter = (Integer)this.rocketDelay.get();
            this.netherRocketUsed = false;
            this.noGliderWarned = false;
            this.noGliderTicks = 0;
            this.groundedTicks = 0;
            if (this.mc.player.isGliding()) {
                this.state = ElytraRecast.State.ASCENDING;
            } else if (this.mc.player.isOnGround()) {
                this.state = ElytraRecast.State.JUMPING;
            } else {
                this.state = ElytraRecast.State.ACTIVATING;
            }
        }
    }

    private void handleJumping() {
        if (this.mc.player.isOnGround()) {
            if (++this.groundedTicks > 40) {
                if (!this.groundStuckWarned) {
                    this.warning(
                        "Tried the jump for %s ticks without getting off the ground (a ceiling, a vehicle or a block you are stuck in) - waiting before the next try.",
                        new Object[]{this.groundedTicks}
                    );
                    this.groundStuckWarned = true;
                }

                this.pauseRecovery();
                return;
            }

            if (this.groundedTicks % 2 == 1) {
                this.setJumpKey(true);
            } else {
                this.releaseJumpKey();
            }

            this.tickCounter = 0;
        } else {
            this.groundedTicks = 0;
            this.groundStuckWarned = false;
            this.releaseJumpKey();
            if (this.tickCounter >= (Integer)this.activationDelay.get()) {
                this.state = ElytraRecast.State.ACTIVATING;
                this.tickCounter = 0;
            }
        }
    }

    private void handleActivating() {
        this.releaseJumpKey();
        if (ChestSwapReconciler.get().ready()) {
            if (this.mc.player.isGliding()) {
                this.state = ElytraRecast.State.ASCENDING;
                this.rocketTickCounter = (Integer)this.rocketDelay.get();
                this.tickCounter = 0;
                this.noGliderTicks = 0;
            } else if (this.mc.player.isOnGround()) {
                this.state = ElytraRecast.State.JUMPING;
                this.tickCounter = 0;
            } else if (!this.usableGliderWorn()) {
                if (++this.noGliderTicks > 40) {
                    this.waitForGlider();
                } else {
                    if (this.tickCounter % 2 == 0) {
                        this.equipGlider();
                    }
                }
            } else {
                this.noGliderTicks = 0;
                if (this.tickCounter % 2 == 0) {
                    this.setJumpKey(true);
                }

                if (this.tickCounter > 15 && !this.hasRocketClearance()) {
                    this.adjustPitchUp();
                }

                if (this.tickCounter > 40) {
                    if (!this.hasRockets() && (Boolean)this.disableIfNoRockets.get()) {
                        this.error("No rockets and activation failed! Disabling.", new Object[0]);
                        this.toggle();
                        return;
                    }

                    this.state = ElytraRecast.State.JUMPING;
                    this.tickCounter = 0;
                }
            }
        }
    }

    private void handleAscending() {
        if (!this.mc.player.isGliding()) {
            if (!this.hasRockets() && (Boolean)this.disableIfNoRockets.get()) {
                this.error("Lost flight and no rockets! Disabling.", new Object[0]);
                this.toggle();
            } else {
                this.state = ElytraRecast.State.ACTIVATING;
                this.tickCounter = 0;
            }
        } else {
            if (this.isInNether()) {
                this.adjustPitchUp();
                if (!this.netherRocketUsed && this.hasRocketClearance()) {
                    if (this.useRocket()) {
                        this.netherRocketUsed = true;
                    } else if ((Boolean)this.disableIfNoRockets.get() && this.rocketShortage) {
                        this.error("No rockets for Nether recovery! Disabling.", new Object[0]);
                        this.toggle();
                        return;
                    }
                }

                if (this.netherRocketUsed ? this.tickCounter > 10 : this.tickCounter > 40) {
                    if (BepSettings.debug()) {
                        this.info(
                            this.netherRocketUsed
                                ? "Nether recovery complete - baritone takes over."
                                : "Nether recovery: no clear path for a rocket, handing back to monitoring.",
                            new Object[0]
                        );
                    }

                    this.state = ElytraRecast.State.MONITORING;
                    this.tickCounter = 0;
                    this.netherRocketUsed = false;
                    return;
                }
            } else {
                double currentY = this.mc.player.getY();
                double target = this.getEffectiveTargetAltitude();
                if (this.pitch40HoldsCorridor() && currentY >= this.getEffectiveMinAltitude()) {
                    if (BepSettings.debug()) {
                        this.info("Back inside Pitch40's corridor, its rockets take it from here.", new Object[0]);
                    }

                    this.state = ElytraRecast.State.MONITORING;
                    this.tickCounter = 0;
                    return;
                }

                if (currentY >= target) {
                    if (BepSettings.debug()) {
                        this.info("Target altitude Y=" + (int)target + " reached! Resuming monitoring.", new Object[0]);
                    }

                    this.state = ElytraRecast.State.MONITORING;
                    this.tickCounter = 0;
                    return;
                }

                this.adjustPitchUp();
                if (this.rocketTickCounter >= (Integer)this.rocketDelay.get() && this.shouldBoost()) {
                    if (this.useRocket()) {
                        this.rocketTickCounter = 0;
                    } else if ((Boolean)this.disableIfNoRockets.get() && this.rocketShortage) {
                        this.error("Out of rockets during ascent! Disabling.", new Object[0]);
                        this.toggle();
                        return;
                    }
                }
            }
        }
    }

    private boolean shouldBoost() {
        if (!this.hasRocketClearance()) {
            return false;
        } else {
            return !this.smartRockets.get()
                ? true
                : !this.rocket.pending() && !this.isBoosted() && this.mc.player.getVelocity().y < (Double)this.minClimbSpeed.get();
        }
    }

    private void trackRocket() {
        if (!this.mc.player.isGliding()) {
            this.rocket.clearPending();
            this.attachedRockets = Set.of();
        } else {
            this.attachedRockets = this.mc
                .world
                .getEntitiesByClass(
                    FireworkRocketEntity.class,
                    this.mc.player.getBoundingBox().expand(2.0),
                    entity -> entity.isAlive() && ((FireworkRocketEntityAccessor)entity).getAttachedToEntity() == this.mc.player
                )
                .stream()
                .<Integer>map(Entity::getId)
                .collect(Collectors.toUnmodifiableSet());
            if (this.rocket.tick(this.attachedRockets) == RocketLaunchTracker.Observation.UNCONFIRMED && BepSettings.debug()) {
                this.warning("Rocket attachment not observed after %d ticks; no longer waiting on it.", new Object[]{40});
            }
        }
    }

    private boolean hasRocketClearance() {
        Vec3d eye = this.mc.player.getEyePos();
        Vec3d end = eye.add(this.mc.player.getRotationVector().multiply(((Integer)this.wallClearance.get()).intValue()));
        return this.mc.world.raycast(new RaycastContext(eye, end, ShapeType.COLLIDER, FluidHandling.NONE, this.mc.player)).getType()
            == Type.MISS;
    }

    private boolean isBoosted() {
        return !this.attachedRockets.isEmpty();
    }

    private void adjustPitchUp() {
        float currentPitch = this.mc.player.getPitch();
        float target = ((Double)this.targetPitch.get()).floatValue();
        float speed = ((Double)this.rotationSpeed.get()).floatValue();
        float diff = target - currentPitch;
        if (!(Math.abs(diff) < 0.5F)) {
            float adjustment;
            if (Math.abs(diff) <= speed) {
                adjustment = diff;
            } else {
                adjustment = diff > 0.0F ? speed : -speed;
            }

            float newPitch = currentPitch + adjustment;
            newPitch = Math.max(-89.0F, Math.min(89.0F, newPitch));
            this.mc.player.setPitch(newPitch);
        }
    }

    private void setJumpKey(boolean down) {
        this.jumpKeyDown = down;
        this.mc.options.jumpKey.setPressed(down);
    }

    private void releaseJumpKey() {
        if (this.jumpKeyDown) {
            this.setJumpKey(false);
        }
    }

    private boolean hasRockets() {
        FindItemResult hotbar = InvUtils.findInHotbar(new Item[]{Items.FIREWORK_ROCKET});
        if (hotbar.found()) {
            return true;
        } else {
            FindItemResult inv = InvUtils.find(new Item[]{Items.FIREWORK_ROCKET});
            return inv.found();
        }
    }

    private boolean useRocket() {
        this.rocketShortage = false;
        if (this.mc.player.isGliding() && !this.rocket.pending() && !this.mc.player.isUsingItem()) {
            int used = Utils.firework(this.mc, false);
            if (used == -2) {
                this.clickBlocked();
                return false;
            } else {
                this.clickBlockedTicks = 0;
                if (used < 0) {
                    this.rocketShortage = true;
                    return false;
                } else {
                    this.rocketShortage = false;
                    this.rocket.begin(this.attachedRockets);
                    return true;
                }
            }
        } else {
            return false;
        }
    }

    private void clickBlocked() {
        this.rocketShortage = false;
        if (++this.clickBlockedTicks == 40) {
            this.warning("Rocket use is waiting for a clean inventory or held-item tick.", new Object[0]);
        }
    }

    private int findEmptyHotbarSlot() {
        for (int i = 0; i < 9; i++) {
            if (this.mc.player.getInventory().getStack(i).isEmpty() && EquipmentInventorySwap.available(this, i)) {
                return i;
            }
        }

        return -1;
    }

    private void equipGlider() {
        if (!ChestSwapGlide.ownsChestSlot() && !this.usableGliderWorn()) {
            DeepSwapManager deep = DeepSwapManager.getInstance();
            deep.scheduleRestore(this, 10);
            if (this.usableGliderAtHand()) {
                this.equipGliderAtHand();
            } else {
                int inv = this.findGliderInInventory();
                if (inv >= 0
                    && this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler
                    && this.mc.player.currentScreenHandler.getCursorStack().isEmpty()
                    && GrimUtils.inventoryClickClean()) {
                    deep.stageEquipment(this, inv, 35, 10, false, this.findEmptyHotbarSlot(), this.mc.player.getEquippedStack(EquipmentSlot.CHEST));
                }
            }
        }
    }

    private boolean equipGliderAtHand() {
        if (this.mc.interactionManager != null && this.mc.getNetworkHandler() != null && !this.mc.player.isUsingItem()) {
            ChestSwapReconciler equipment = ChestSwapReconciler.get();
            if (!equipment.ready()) {
                return false;
            } else {
                SwapManager swap = SwapManager.getInstance();
                if (swap.isActionConflictTick()) {
                    return false;
                } else if (chestGlider(this.mc.player.getOffHandStack())) {
                    return equipment.swap(Hand.OFF_HAND, message -> this.warning(message, new Object[0])) >= 0;
                } else {
                    int slot = ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
                    if (!chestGlider(this.mc.player.getInventory().getStack(slot))) {
                        slot = -1;

                        for (int i = 0; i < 9; i++) {
                            if (chestGlider(this.mc.player.getInventory().getStack(i))) {
                                slot = i;
                                break;
                            }
                        }
                    }

                    if (slot >= 0 && swap.hold(this, slot, 35, true, 2)) {
                        DeepSwapManager deep = DeepSwapManager.getInstance();
                        boolean staged = deep.stagedSlot(this) == slot;
                        ItemStack takenOff = this.mc.player.getEquippedStack(EquipmentSlot.CHEST).copy();

                        boolean var7;
                        try {
                            if (swap.actAsHeld(slot, () -> equipment.swap(Hand.MAIN_HAND, message -> this.warning(message, new Object[0])) >= 0)) {
                                if (staged) {
                                    deep.equipmentUsed(this, takenOff);
                                }

                                return true;
                            }

                            var7 = false;
                        } finally {
                            swap.scheduleRelease(this, 1);
                        }

                        return var7;
                    } else {
                        return false;
                    }
                }
            }
        } else {
            return false;
        }
    }

    private static boolean chestGlider(ItemStack stack) {
        EquippableComponent equippable = (EquippableComponent)stack.get(DataComponentTypes.EQUIPPABLE);
        return ChestPieces.usableGlider(stack) && equippable != null && equippable.swappable() && equippable.slot() == EquipmentSlot.CHEST;
    }

    private void waitForGlider() {
        if (!this.noGliderWarned) {
            if (this.gliderReachable()) {
                this.warning(
                    "Could not get the elytra on for %s ticks - another module's chest swap is holding it, or the click that fetches it keeps being cancelled - waiting before the next try.",
                    new Object[]{40}
                );
            } else if (ChestPieces.isGlider(this.mc.player.getEquippedStack(EquipmentSlot.CHEST))) {
                this.warning("The worn elytra is about to break and there is no spare - waiting. Repair or replace it.", new Object[0]);
            } else {
                this.warning("No elytra to deploy - waiting. Get one worn, in a hand or in the inventory.", new Object[0]);
            }

            this.noGliderWarned = true;
        }

        this.pauseRecovery();
    }

    private void pauseRecovery() {
        this.releaseJumpKey();
        this.state = ElytraRecast.State.MONITORING;
        this.pauseTicks = 100;
        this.tickCounter = 0;
        this.notGlidingTicks = 0;
        this.noGliderTicks = 0;
        this.groundedTicks = 0;
        this.netherRocketUsed = false;
    }

    private boolean gliderReachable() {
        return this.usableGliderWorn() || this.usableGliderAtHand() || this.findGliderInInventory() >= 0;
    }

    private boolean usableGliderWorn() {
        return ChestPieces.usableGlider(this.mc.player.getEquippedStack(EquipmentSlot.CHEST));
    }

    private boolean usableGliderAtHand() {
        if (chestGlider(this.mc.player.getOffHandStack())) {
            return true;
        } else {
            for (int i = 0; i < 9; i++) {
                if (chestGlider(this.mc.player.getInventory().getStack(i))) {
                    return true;
                }
            }

            return false;
        }
    }

    private int findGliderInInventory() {
        for (int i = 9; i < 36; i++) {
            if (ChestPieces.usableGlider(this.mc.player.getInventory().getStack(i))) {
                return i;
            }
        }

        return -1;
    }

    private boolean isInNether() {
        return this.mc.world == null ? false : this.mc.world.getRegistryKey() == World.NETHER;
    }

    public String getInfoString() {
        if (this.state == null) {
            return null;
        } else if (this.mc.player == null) {
            return Lang.tr(this.state.name());
        } else if (this.rocket.uncertain()) {
            return Lang.tr("Rocket unconfirmed");
        } else {
            double minAlt = this.isInNether() ? 0.0 : this.getEffectiveMinAltitude();

            return switch (this.state) {
                case MONITORING -> this.pauseTicks > 0
                    ? Lang.f("PAUSED %d", this.pauseTicks)
                    : (
                        this.isInNether()
                            ? String.format("Y=%.0f", this.mc.player.getY())
                            : Lang.f("Y=%.0f (min:%.0f)", this.mc.player.getY(), minAlt)
                    );
                case JUMPING -> Lang.tr("JUMP");
                case ACTIVATING -> Lang.tr("ACTIVATE");
                case ASCENDING -> this.isInNether()
                    ? String.format("\u2191%.0f", this.mc.player.getY())
                    : String.format("\u2191%.0f/%.0f", this.mc.player.getY(), this.getEffectiveTargetAltitude());
            };
        }
    }

    private static enum State {
        MONITORING,
        JUMPING,
        ACTIVATING,
        ASCENDING;

        private State() {
        }
    }

    public static enum WallHitAction {
        Pause,
        Disable;

        private WallHitAction() {
        }
    }
}
