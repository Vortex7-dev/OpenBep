package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.InputJumpOverride;
import bep.hax.util.Lang;
import bep.hax.util.RotationUtils;
import bep.hax.util.Utils;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;

/**
 * Gliding flight held at the pitch the server predicts from.
 * <p>
 * The aim is requested through {@link RotationUtils#setRotationFull}, which is the only form that survives
 * while gliding ({@code RotationUtils.java:201-230} drops a non-synced aim for a gliding player) and the only
 * one that moves the look vector the flight physics is computed from ({@code MixinEntity.java:124-138}
 * redirects {@code getYaw()}/{@code getPitch()} inside {@code getRotationVector()}). Because vanilla applies
 * an attached firework's push along {@code attachedToEntity.getLookAngle()}, that same redirect is what
 * aligns the local rocket with the aim on the wire: no rocket-entity rewrite is needed. Nothing is forged
 * here, the module only decides which rotation goes into the movement packet.
 */
public class GrimElytraFly extends Module {
    private static final int ROTATION_PRIORITY = 0;
    /** Degrees of pitch per block/tick of over-speed, fitted on the prediction table of {@code reports/OPEN-32.md}. */
    private static final double SERVO_SLOPE = 12.5;
    private static final double SERVO_FLOOR = -30.0;

    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgRocket = this.settings.createGroup("Rocket");
    private final SettingGroup sgLimits = this.settings.createGroup("Limits");
    private final SettingGroup sgBoost = this.settings.createGroup("Sprint Jump");
    private final SettingGroup sgStart = this.settings.createGroup("Start");

    private final Setting<Double> cruisePitch = this.sgGeneral
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                            .name("cruise-pitch"))
                        .description(
                            "Pitch held while cruising. Grim's elytra prediction glides almost level around -1, which is the angle the server computes the flight from."
                        ))
                    .defaultValue(-1.0)
                    .range(-90.0, 90.0)
                    .sliderRange(-20.0, 20.0))
                .build()
        );
    private final Setting<Double> climbPitch = this.sgGeneral
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                            .name("climb-pitch"))
                        .description("Pitch while jump is held. With no movement key the heading is reversed so the climb stays vertical."))
                    .defaultValue(-45.0)
                    .range(-90.0, 0.0)
                    .sliderRange(-90.0, -10.0))
                .build()
        );
    private final Setting<Double> descendPitch = this.sgGeneral
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                            .name("descend-pitch"))
                        .description("Pitch while sneak is held."))
                    .defaultValue(45.0)
                    .range(0.0, 90.0)
                    .sliderRange(10.0, 90.0))
                .build()
        );
    private final Setting<Boolean> followCamera = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("follow-camera"))
                        .description(
                            "Take the flight heading from your camera every tick. Off locks the heading to the one held when the module was turned on."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Double> jitter = this.sgGeneral
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                            .name("jitter"))
                        .description(
                            "Alternating degrees added to the sent yaw so no two looks on the wire are identical. Keep it small: the server predicts with the value it receives."
                        ))
                    .defaultValue(1.0)
                    .range(0.0, 3.0)
                    .sliderRange(0.0, 3.0))
                .build()
        );
    private final Setting<Double> turnSpeed = this.sgGeneral
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                            .name("turn-speed"))
                        .description("Degrees per tick the aim is allowed to move when it is re-requested."))
                    .defaultValue(45.0)
                    .range(5.0, 180.0)
                    .sliderRange(10.0, 90.0))
                .build()
        );
    private final Setting<Boolean> autoRocket = this.sgRocket
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("auto-rocket"))
                        .description("Light a firework before the attached one burns out, so the boost never lapses."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> rocketLead = this.sgRocket
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                            .name("rocket-lead"))
                        .description("Ticks before the attached rocket's earliest expiry to light the next one."))
                    .defaultValue(2)
                    .range(0, 20)
                    .sliderRange(0, 10)
                    .visible(this.autoRocket::get))
                .build()
        );
    private final Setting<Double> targetSpeed = this.sgLimits
        .add(
            ((DoubleSetting.Builder)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder()
                            .name("target-speed"))
                        .description(
                            "Horizontal speed the pitch servo holds, in blocks per tick. 1.2 is about 24 m/s and is what a -1 glide settles at."
                        ))
                    .defaultValue(1.2)
                    .range(0.2, 2.0)
                    .sliderRange(0.4, 1.8))
                .build()
        );
    private final Setting<Boolean> servo = this.sgLimits
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("speed-servo"))
                        .description(
                            "Steepen the pitch when faster than the target. Suspended while a rocket burns, because a burning rocket sets the speed, not the pitch."
                        ))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> setbackPause = this.sgLimits
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                            .name("setback-pause"))
                        .description(
                            "Ticks to stop steering for after the server moves you, so the module does not keep flying into a setback. 0 disables."
                        ))
                    .defaultValue(20)
                    .range(0, 100)
                    .sliderRange(0, 60))
                .build()
        );
    private final Setting<Boolean> sprintJump = this.sgBoost
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("sprint-jump"))
                        .description(
                            "Hold the jump key on a ground tick so vanilla relaunches the glide and the impulse Grim allows by default is carried back into it. Yields to ElytraBounce."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> startWithoutElytra = this.sgStart
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("start-without-elytra"))
                        .description(
                            "Send the glide start yourself while the chest slot holds no elytra. Grim's own elytra checks are off by default, so only the server's validation of the start can refuse it: this is the whole risk, and nothing here can make the server accept it."
                        ))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> startInterval = this.sgStart
        .add(
            ((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder()
                            .name("start-interval"))
                        .description("Ticks between two glide-start attempts. Keep it above 1: ElytraFrequency flags two starts in the same or consecutive ticks."))
                    .defaultValue(10)
                    .range(2, 40)
                    .sliderRange(2, 20)
                    .visible(this.startWithoutElytra::get))
                .build()
        );

    private Object trackedPlayer;
    private float lockedYaw;
    private boolean jitterNegative;
    private int setbackTicks;
    private int rocketCooldown;
    private boolean jumpForced;
    private float sentPitch;
    private int debugTicks;
    private int airborneTicks;
    private int startCooldown;

    public GrimElytraFly() {
        super(Bep.CATEGORY, "grim-elytra-fly", "Holds a gliding flight at the pitch Grim predicts, with the rocket aligned to the sent aim.");
    }

    public void onActivate() {
        this.resetFlight();
        this.trackedPlayer = this.mc.player;
        this.lockedYaw = this.mc.player == null ? 0.0F : this.mc.player.getYaw();
    }

    public void onDeactivate() {
        this.releaseRotation();
        this.clearJumpOverride();
        this.resetFlight();
        this.trackedPlayer = null;
    }

    private void resetFlight() {
        this.setbackTicks = 0;
        this.rocketCooldown = 0;
        this.jitterNegative = false;
        this.sentPitch = 0.0F;
        this.debugTicks = 0;
        this.airborneTicks = 0;
        this.startCooldown = 0;
    }

    private void releaseRotation() {
        RotationUtils.getInstance().clearRotations(this);
    }

    private void clearJumpOverride() {
        if (this.jumpForced) {
            this.jumpForced = false;
            InputJumpOverride.clear();
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.resetFlight();
        this.clearJumpOverride();
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        if (event.packet instanceof PlayerPositionLookS2CPacket && this.setbackTicks <= 0 && (Integer)this.setbackPause.get() > 0) {
            this.setbackTicks = (Integer)this.setbackPause.get();
            this.releaseRotation();
        }
    }

    @EventHandler(priority = 100)
    private void onTick(Pre event) {
        if (this.mc.player == null || this.mc.world == null) {
            this.releaseRotation();
            return;
        }

        if (this.mc.player != this.trackedPlayer) {
            this.releaseRotation();
            this.resetFlight();
            this.trackedPlayer = this.mc.player;
            this.lockedYaw = this.mc.player.getYaw();
        }

        if (this.setbackTicks > 0) {
            this.setbackTicks--;
            this.releaseRotation();
            return;
        }

        this.tickStartGlide();

        if (!this.canFly()) {
            this.releaseRotation();
            return;
        }

        float yaw = (Boolean)this.followCamera.get() ? this.mc.player.getYaw() : this.lockedYaw;
        boolean jumpHeld = ChestSwapGlide.rawJumpDown();
        boolean sneakHeld = this.mc.options.sneakKey.isPressed();
        boolean moving = this.hasMovementInput();

        if (jumpHeld && !moving) {
            yaw = MathHelper.wrapDegrees(yaw + 180.0F);
        }

        float pitch = this.servoed((float)this.basePitch(jumpHeld, sneakHeld));

        if ((Double)this.jitter.get() > 0.0) {
            yaw += (this.jitterNegative ? -1.0F : 1.0F) * (float)(double)this.jitter.get();
            this.jitterNegative = !this.jitterNegative;
        }

        if (!RotationUtils.getInstance().setRotationFull(this, ROTATION_PRIORITY, yaw, pitch, (Double)this.turnSpeed.get())) {
            return;
        }

        this.sentPitch = pitch;
        this.tickRocket();
        this.tickSprintJump();
        this.tickDebug();
    }

    @EventHandler(priority = -200)
    private void onTickPost(Post event) {
        this.clearJumpOverride();
    }

    private boolean canFly() {
        if (this.mc.player == null || this.mc.world == null) {
            return false;
        } else if (!this.mc.player.isAlive() || this.mc.player.hasVehicle() || this.mc.player.isSpectator()) {
            return false;
        } else {
            return this.mc.player.isGliding() && !this.bounceOwnsGlide();
        }
    }

    private boolean bounceOwnsGlide() {
        ElytraBounce bounce = (ElytraBounce)Modules.get().get(ElytraBounce.class);
        return bounce != null && bounce.isActive() && bounce.enabled() && bounce.shouldAutoJump();
    }

    /**
     * The elytra-start variant of the flight, kept apart from it because the server risk is not the same one.
     * A glide started without an elytra is only unchecked because Grim ships {@code experimental-checks: false}
     * ({@code ExperimentalChecksFeature.java:30}, {@code elytra/MissingElytra.java:14}); whether the server itself
     * refuses the start is outside this client's control, so the send is throttled and never guessed twice.
     */
    private void tickStartGlide() {
        if (!(Boolean)this.startWithoutElytra.get()
            || this.mc.player.isGliding()
            || this.mc.player.isOnGround()
            || this.mc.player.isTouchingWater()
            || this.mc.player.hasVehicle()
            || this.mc.player.getInventory().getStack(38).isOf(Items.ELYTRA)) {
            this.airborneTicks = 0;
            this.startCooldown = 0;
            return;
        }

        if (this.startCooldown > 0) {
            this.startCooldown--;
            return;
        }

        if (++this.airborneTicks < 2 || this.mc.getNetworkHandler() == null) {
            return;
        }

        this.startCooldown = (Integer)this.startInterval.get();
        this.mc.getNetworkHandler().sendPacket(new ClientCommandC2SPacket(this.mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
    }

    private boolean hasMovementInput() {
        PlayerInput input = this.mc.player.input.playerInput;
        return input.forward() || input.backward() || input.left() || input.right();
    }

    private double basePitch(boolean jumpHeld, boolean sneakHeld) {
        if (sneakHeld) {
            return (Double)this.descendPitch.get();
        } else {
            return jumpHeld ? (Double)this.climbPitch.get() : (Double)this.cruisePitch.get();
        }
    }

    /**
     * Steepens the pitch while the player is faster than the target. Measured on the prediction table of
     * {@code reports/OPEN-32.md}: between -1 and -10 degrees the terminal horizontal speed falls from 1.22
     * to 0.50 blocks per tick, so 12.5 degrees per block per tick. Nothing extra goes on the wire here; the
     * value only changes what the prediction is computed from.
     */
    private float servoed(float pitch) {
        if (!(Boolean)this.servo.get() || this.attachedRocket() != null) {
            return pitch;
        }

        double speed = this.horizontalSpeed();
        double target = (Double)this.targetSpeed.get();
        if (speed <= target) {
            return pitch;
        }

        return (float)MathHelper.clamp(pitch - (speed - target) * SERVO_SLOPE, SERVO_FLOOR, pitch);
    }

    private double horizontalSpeed() {
        if (this.mc.player == null) {
            return 0.0;
        } else {
            Vec3d velocity = this.mc.player.getVelocity();
            return Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
        }
    }

    private void tickRocket() {
        if (this.rocketCooldown > 0) {
            this.rocketCooldown--;
        } else if ((Boolean)this.autoRocket.get() && this.attachedRocketRemaining() <= (Integer)this.rocketLead.get()) {
            int result = Utils.firework(this.mc, true);
            if (result == 200 || result == -2) {
                this.rocketCooldown = 1;
            }
        }
    }

    private int attachedRocketRemaining() {
        FireworkRocketEntity rocket = this.attachedRocket();
        return rocket == null ? 0 : RocketBoost.earliestDeath(rocket);
    }

    private FireworkRocketEntity attachedRocket() {
        if (this.mc.player == null || this.mc.world == null) {
            return null;
        }

        for (Entity entity : this.mc.world.getEntities()) {
            if (entity instanceof FireworkRocketEntity firework
                && firework.isAlive()
                && ((FireworkRocketEntityAccessor)firework).getAttachedToEntity() == this.mc.player) {
                return firework;
            }
        }

        return null;
    }

    /**
     * A ground tick while gliding is the only moment the sprint-jump impulse exists. Grim only patches it
     * when the server sets {@code exploit.allow-sprint-jumping-when-using-elytra} to false; with the default
     * the impulse is left in place and the 0.99 glide friction carries it.
     */
    private void tickSprintJump() {
        if ((Boolean)this.sprintJump.get()
            && !this.jumpForced
            && InputJumpOverride.get() == null
            && this.mc.player.isOnGround()) {
            InputJumpOverride.set(Boolean.TRUE);
            this.jumpForced = true;
        }
    }

    private void tickDebug() {
        if (BepSettings.debug() && ++this.debugTicks >= 20) {
            this.debugTicks = 0;
            double speed = this.horizontalSpeed();
            this.info(
                "(highlight)%d(default) setback | %.2f b/t / %.0f m/s | pitch %.0f",
                new Object[]{this.setbackTicks, speed, speed * 20.0, this.sentPitch}
            );
        }
    }

    public String getInfoString() {
        if (this.mc.player == null || !this.mc.player.isGliding()) {
            return "idle";
        }

        double speed = this.horizontalSpeed();
        return Lang.f("%.2f b/t | %.0f m/s", speed, speed * 20.0);
    }
}
