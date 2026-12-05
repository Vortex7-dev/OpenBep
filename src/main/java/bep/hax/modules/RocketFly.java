package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import bep.hax.util.PorpoiseSolver;
import bep.hax.util.RocketLaunchTracker;
import bep.hax.util.RotationUtils;
import bep.hax.util.Utils;
import java.util.Set;
import java.util.stream.Collectors;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.world.RaycastContext.FluidHandling;
import net.minecraft.world.RaycastContext.ShapeType;

public class RocketFly extends Module {
    private long lastRocketUse = 0L;
    private boolean launched = false;
    private double yTarget = -1.0;
    private float targetPitch = 0.0F;
    private boolean boostToggledByUs = false;
    private final RocketLaunchTracker rocket = new RocketLaunchTracker();
    private Set<Integer> attachedRockets = Set.of();
    private Object flightPlayer;
    private Object flightWorld;
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Integer> fireworkDelay = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("timed-delay")).description("The delay between firework usages in milliseconds."))
                    .defaultValue(4000))
                .sliderRange(0, 10000)
                .build()
        );
    private final Setting<Boolean> useManualY = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("use-manual-y-level"))
                        .description("Use a manually set Y level instead of the Y level when activated."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> manualYLevel = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)((Builder)((Builder)new Builder().name("manual-y-level"))
                                .description("The Y level to maintain when using manual Y level."))
                            .defaultValue(256))
                        .sliderRange(-64, 320)
                        .visible(this.useManualY::get))
                    .onChanged(val -> this.yTarget = val.intValue()))
                .build()
        );
    private final SettingGroup sgBoost = this.settings.createGroup("Firework Boost");
    private final Setting<Boolean> useBoost = this.sgBoost
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("firework-boost"))
                            .description(
                                "Ride the firework window while holding the Y level. Rockets stay on RocketFly's timed delay. Only pays on diagonals unless boost-porpoise is on."
                            ))
                        .defaultValue(false))
                    .onChanged(val -> {
                        if (this.isActive()) {
                            if (val) {
                                this.enableBoost();
                            } else {
                                this.disableBoost();
                            }
                        }
                    }))
                .build()
        );
    private final Setting<Boolean> boostPorpoise = this.sgBoost
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("boost-porpoise"))
                            .description(
                                "Alternate climb and dive legs instead of level flight, so the boost pays on any heading. Altitude stays within porpoise-height; jump and sneak bias the legs."
                            ))
                        .defaultValue(true))
                    .visible(this.useBoost::get))
                .build()
        );
    private final Setting<Integer> porpoiseHeight = this.sgBoost
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("porpoise-height"))
                            .description(
                                "Vertical blocks a climb or dive leg covers before flipping, centred on the Y lock. Longer legs turn less often but swing further from the lock."
                            ))
                        .defaultValue(24))
                    .min(4)
                    .max(128)
                    .sliderRange(8, 64)
                    .visible(() -> (Boolean)this.useBoost.get() && (Boolean)this.boostPorpoise.get()))
                .build()
        );
    private final Setting<Boolean> diagonalSnap = this.sgBoost
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("diagonal-snap"))
                            .description(
                                "Veer travel onto the nearest 45-degree diagonal. Only worth it with boost-porpoise off; with the porpoise on it gains nothing and costs your heading."
                            ))
                        .defaultValue(false))
                    .visible(this.useBoost::get))
                .build()
        );
    private static final double PORPOISE_CLEARANCE = 32.0;
    private static final int GROUND_WAIT_TICKS = 40;
    private static final int GROUND_STUCK_PAUSE_TICKS = 100;
    private boolean porpoising = false;
    private boolean porpoiseDescending = false;
    private boolean porpoiseRotating = false;
    private int porpoiseFlipTicks = 0;
    private int boostWindowGrace = 0;
    private int clickBlockedTicks = 0;
    private boolean jumpKeyDown = false;
    private int groundedTicks = 0;
    private boolean groundStuckWarned = false;

    public RocketFly() {
        super(Bep.HUNT_CATEGORY, "RocketFly", "Maintains a level Y-flight with fireworks and smooth pitch control.");
    }

    public void onActivate() {
        this.rocket.reset();
        this.attachedRockets = Set.of();
        this.flightPlayer = this.mc.player;
        this.flightWorld = this.mc.world;
        this.lastRocketUse = 0L;
        this.launched = false;
        this.yTarget = -1.0;
        this.porpoising = false;
        this.porpoiseRotating = false;
        this.porpoiseFlipTicks = 0;
        this.boostWindowGrace = 0;
        this.clickBlockedTicks = 0;
        this.jumpKeyDown = false;
        this.groundedTicks = 0;
        this.groundStuckWarned = false;
        if ((Boolean)this.useBoost.get()) {
            this.enableBoost();
        }

        if (this.mc.player == null || !this.mc.player.isGliding()) {
            this.info("You must be flying before enabling RocketFly.", new Object[0]);
        }
    }

    public void onDeactivate() {
        this.releaseJumpKey();
        this.endPorpoise();
        this.disableBoost();
        this.rocket.reset();
        this.attachedRockets = Set.of();
        this.flightPlayer = this.flightWorld = null;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.onDeactivate();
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

    private void enableBoost() {
        RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
        if (boost != null && !boost.isActive()) {
            boost.toggle();
            this.boostToggledByUs = true;
        }
    }

    private void disableBoost() {
        if (this.boostToggledByUs) {
            this.boostToggledByUs = false;
            RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
            if (boost != null && boost.isActive()) {
                boost.toggle();
            }
        }
    }

    private RocketBoost activeBoost() {
        if (!(Boolean)this.useBoost.get()) {
            return null;
        } else {
            RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
            return boost != null && boost.isActive() ? boost : null;
        }
    }

    private void driveBoost() {
        if (this.mc.player != null) {
            RocketBoost windowBoost = this.activeBoost();
            if (windowBoost != null && windowBoost.hasWindow()) {
                this.boostWindowGrace = 5;
            } else if (this.boostWindowGrace > 0) {
                this.boostWindowGrace--;
            }

            RocketBoost boost = (RocketBoost)Modules.get().get(RocketBoost.class);
            if (boost != null && boost.isActive() && this.mc.player.isGliding()) {
                boost.declareTravelling();
            }
        }
    }

    public void tickFlyLogic() {
        if (this.mc.player != null) {
            double currentY = this.mc.player.getY();
            if (this.mc.player.isGliding()) {
                this.releaseJumpKey();
                if (this.yTarget == -1.0 || !this.launched) {
                    if ((Boolean)this.useManualY.get()) {
                        this.yTarget = ((Integer)this.manualYLevel.get()).intValue();
                    } else {
                        this.yTarget = currentY;
                    }

                    this.launched = true;
                }

                if (!this.porpoiseTravel(currentY)) {
                    this.endPorpoise();
                    if (!(Boolean)this.useManualY.get()) {
                        double yDiffFromLock = currentY - this.yTarget;
                        if (Math.abs(yDiffFromLock) > 10.0) {
                            this.yTarget = currentY;
                            this.info("Y-lock reset due to altitude deviation.", new Object[0]);
                        }
                    }

                    double yDiff = currentY - this.yTarget;
                    if (Math.abs(yDiff) > 10.0) {
                        this.targetPitch = (float)(Math.atan2(yDiff, 100.0) * (180.0 / Math.PI));
                    } else if (yDiff > 2.0) {
                        this.targetPitch = 10.0F;
                    } else if (yDiff < -2.0) {
                        this.targetPitch = -10.0F;
                    } else {
                        this.targetPitch = 0.0F;
                    }

                    float currentPitch = this.mc.player.getPitch();
                    float pitchDiff = this.targetPitch - currentPitch;
                    this.mc.player.setPitch(currentPitch + pitchDiff * 0.1F);
                    if ((Boolean)this.useBoost.get() && (Boolean)this.diagonalSnap.get() && !this.steeredByWaypointFollower()) {
                        this.mc.player.setYaw(snapToDiagonal(this.mc.player.getYaw()));
                    }
                }

                if (System.nanoTime() - this.lastRocketUse > ((Integer)this.fireworkDelay.get()).intValue() * 1000000.0) {
                    this.tryUseFirework();
                }
            } else {
                this.endPorpoise();
                if (!this.launched) {
                    if (this.mc.player.isOnGround()) {
                        if (++this.groundedTicks > 40) {
                            this.releaseJumpKey();
                            if (!this.groundStuckWarned) {
                                this.warning(
                                    "Tried the jump for %s ticks without getting off the ground (a ceiling, a vehicle or a block you are stuck in) - waiting before the next try.",
                                    new Object[]{40}
                                );
                                this.groundStuckWarned = true;
                            }

                            if (this.groundedTicks >= 140) {
                                this.groundedTicks = 0;
                            }
                        } else if (this.groundedTicks % 2 == 1) {
                            this.setJumpKey(true);
                        } else {
                            this.releaseJumpKey();
                        }
                    } else {
                        this.groundedTicks = 0;
                        this.groundStuckWarned = false;
                        this.releaseJumpKey();
                        this.launched = true;
                    }
                }

                this.yTarget = -1.0;
            }
        }
    }

    private boolean porpoiseTravel(double y) {
        if ((Boolean)this.useBoost.get() && (Boolean)this.boostPorpoise.get() && this.boostWindowGrace != 0) {
            if (!(Math.abs(this.mc.player.getAttributeValue(EntityAttributes.GRAVITY) - 0.08) > 1.0E-9)
                && !this.mc.player.hasStatusEffect(StatusEffects.SLOW_FALLING)
                && !this.mc.player.hasStatusEffect(StatusEffects.LEVITATION)
                && !this.mc.player.isTouchingWater()
                && !this.mc.player.isInLava()
                && !this.mc.player.isClimbing()) {
                double half = ((Integer)this.porpoiseHeight.get()).intValue() / 2.0;
                if (!this.porpoising) {
                    this.porpoising = true;
                    this.porpoiseDescending = y > this.yTarget;
                    this.porpoiseFlipTicks = 0;
                }

                if (this.porpoiseFlipTicks > 0) {
                    this.porpoiseFlipTicks--;
                }

                boolean manualUp = this.mc.options.jumpKey.isPressed();
                boolean manualDown = this.mc.options.sneakKey.isPressed();
                if (manualUp || manualDown) {
                    this.porpoiseDescending = manualDown;
                    if (!(Boolean)this.useManualY.get()) {
                        this.yTarget = y;
                    }
                } else if (this.porpoiseFlipTicks == 0) {
                    if (this.porpoiseDescending && y <= this.yTarget - half) {
                        this.porpoiseDescending = false;
                    } else if (!this.porpoiseDescending && y >= this.yTarget + half) {
                        this.porpoiseDescending = true;
                    }
                }

                float yaw = this.mc.player.getYaw();
                if ((Boolean)this.diagonalSnap.get() && !this.steeredByWaypointFollower()) {
                    yaw = snapToDiagonal(yaw);
                }

                float magnitude = this.porpoisePitch();
                float pitch = this.porpoiseDescending ? magnitude : -magnitude;
                if (!manualUp && !manualDown && this.porpoiseFlipTicks == 0 && this.legObstructed(yaw, pitch)) {
                    this.porpoiseDescending = !this.porpoiseDescending;
                    pitch = -pitch;
                    this.porpoiseFlipTicks = 10;
                }

                if (RotationUtils.getInstance().setRotationFullInstant(this, 0, yaw, pitch)) {
                    this.porpoiseRotating = true;
                }

                return true;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    private float porpoisePitch() {
        RocketBoost boost = this.activeBoost();
        double alignment = boost == null ? 0.0 : boost.alignmentDegrees();
        double pitchAlignment = boost == null ? 0.0 : boost.pitchAlignmentDegrees();
        double threshold = boost == null ? 1.7 : boost.windowThreshold();
        return PorpoiseSolver.solvePitch(
            ((Integer)this.porpoiseHeight.get()).intValue(),
            this.mc.player.getYaw(),
            alignment,
            pitchAlignment,
            threshold,
            RocketBoost.antiTickSkipping()
        );
    }

    private boolean steeredByWaypointFollower() {
        WaypointFollower follower = (WaypointFollower)Modules.get().get(WaypointFollower.class);
        return follower != null && follower.isSteering(this);
    }

    private static float snapToDiagonal(float yaw) {
        return (float)(Math.floor(yaw / 90.0F) * 90.0 + 45.0);
    }

    private boolean legObstructed(float yaw, float pitch) {
        if (this.mc.world == null) {
            return false;
        } else {
            Vec3d look = Vec3d.fromPolar(pitch, yaw);
            Vec3d eye = this.mc.player.getEyePos();
            HitResult hit = this.mc
                .world
                .raycast(new RaycastContext(eye, eye.add(look.multiply(32.0)), ShapeType.COLLIDER, FluidHandling.NONE, this.mc.player));
            return hit.getType() != Type.MISS;
        }
    }

    private void endPorpoise() {
        this.porpoising = false;
        this.porpoiseFlipTicks = 0;
        if (this.porpoiseRotating) {
            this.porpoiseRotating = false;
            RotationUtils rotations = RotationUtils.getInstance();
            if (rotations.isOwner(this)) {
                rotations.clearRotations(this);
            }
        }
    }

    public void resetYLock() {
        this.yTarget = -1.0;
        this.launched = false;
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != this.flightPlayer || this.mc.world != this.flightWorld) {
            this.releaseJumpKey();
            this.endPorpoise();
            this.resetYLock();
            this.rocket.reset();
            this.flightPlayer = this.mc.player;
            this.flightWorld = this.mc.world;
        }

        if (this.mc.player != null && this.mc.world != null) {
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
            if (!this.mc.player.isGliding()) {
                this.rocket.clearPending();
            } else if (this.rocket.tick(this.attachedRockets) == RocketLaunchTracker.Observation.UNCONFIRMED && BepSettings.debug()) {
                this.warning("Rocket attachment not observed after %d ticks; no longer waiting on it.", new Object[]{40});
            }

            RotationUtils rotations = RotationUtils.getInstance();
            ControlFly control = (ControlFly)Modules.get().get(ControlFly.class);
            Pitch40 pitch40 = (Pitch40)Modules.get().get(Pitch40.class);
            ElytraBounce bounce = (ElytraBounce)Modules.get().get(ElytraBounce.class);
            ElytraRecast recast = (ElytraRecast)Modules.get().get(ElytraRecast.class);
            if (this.mc.player.isAlive()
                && !this.mc.player.hasVehicle()
                && (control == null || !control.isActive())
                && (pitch40 == null || !pitch40.isActive())
                && (bounce == null || !bounce.enabled())
                && (recast == null || !recast.isActive() || !recast.isRecovering())
                && (rotations.isOwner(null) || rotations.isOwner(this))) {
                this.driveBoost();
                this.tickFlyLogic();
            } else {
                this.releaseJumpKey();
                this.endPorpoise();
            }
        }
    }

    private void tryUseFirework() {
        if (this.mc.player.isGliding() && !this.rocket.pending()) {
            int used = Utils.firework(this.mc, false);
            if (used == -2) {
                if (++this.clickBlockedTicks == 40) {
                    this.warning("Rocket use is waiting for a clean inventory or held-item tick.", new Object[0]);
                }
            } else if (used >= 0) {
                this.clickBlockedTicks = 0;
                this.rocket.begin(this.attachedRockets);
                this.lastRocketUse = System.nanoTime();
            }
        }
    }
}
