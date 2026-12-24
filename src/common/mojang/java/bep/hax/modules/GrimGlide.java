package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.util.AttachedFirework;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.GlideOwnership;
import bep.hax.util.InputJumpOverride;
import bep.hax.util.InputKeys;
import bep.hax.util.InventoryManager;
import bep.hax.util.RocketLaunchTracker;
import bep.hax.util.RotationUtils;
import bep.hax.util.Utils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.world.PlaySoundEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * The sustained glide held at the pitch the server predicts, from {@code reports/OPEN-32.md}: the aim is the
 * only thing this module decides, and it is requested through the synchronised form of the rotation, which is
 * the one that survives a glide and the one the flight physics is computed from. The rocket needs no separate
 * alignment: vanilla pushes along the look angle, which is the value that goes on the wire.
 * <p>
 * ControlFly still owns the glide it was built for. When both modules are on, ControlFly drives this one from
 * its own tick (same call, same position in the tick) and stands its steering down for as long as this module
 * holds the aim, so nothing is decided or sent twice; this module drives itself when ControlFly is off.
 */
public class GrimGlide extends Module {
    /** Degrees of pitch per block/tick of over-speed, fitted on the prediction table of {@code reports/OPEN-32.md}. */
    private static final double GRIM_SERVO_SLOPE = 12.5;
    private static final double GRIM_SERVO_FLOOR = -30.0;
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgRocket = this.settings.createGroup("Rocket");
    private final SettingGroup sgLimits = this.settings.createGroup("Limits");
    private final SettingGroup sgSprintJump = this.settings.createGroup("Sprint Jump");
    private final SettingGroup sgStart = this.settings.createGroup("Start");
    private final Setting<Double> grimCruisePitch = this.sgGeneral.add(
        new DoubleSetting.Builder()
            .name("grim-cruise-pitch")
            .description(
                "Pitch held while cruising. Grim's elytra prediction glides almost level around -1, which is the angle the server computes the flight from."
            )
            .defaultValue(-1.0)
            .range(-90.0, 90.0)
            .sliderRange(-20.0, 20.0)
            .build()
    );
    private final Setting<Double> grimClimbPitch = this.sgGeneral.add(
        new DoubleSetting.Builder()
            .name("grim-climb-pitch")
            .description("Pitch while jump is held. With no movement key the heading is reversed so the climb stays vertical.")
            .defaultValue(-45.0)
            .range(-90.0, 0.0)
            .sliderRange(-90.0, -10.0)
            .build()
    );
    private final Setting<Double> grimDescendPitch = this.sgGeneral.add(
        new DoubleSetting.Builder()
            .name("grim-descend-pitch")
            .description("Pitch while sneak is held.")
            .defaultValue(45.0)
            .range(0.0, 90.0)
            .sliderRange(10.0, 90.0)
            .build()
    );
    private final Setting<Boolean> grimFollowCamera = this.sgGeneral.add(
        new BoolSetting.Builder()
            .name("grim-follow-camera")
            .description(
                "Take the flight heading from your camera every tick. Off locks the heading to the one held when the module was turned on."
            )
            .defaultValue(true)
            .build()
    );
    private final Setting<Double> grimJitter = this.sgGeneral.add(
        new DoubleSetting.Builder()
            .name("grim-jitter")
            .description(
                "Alternating degrees added to the sent yaw so no two looks on the wire are identical. Keep it small: the server predicts with the value it receives."
            )
            .defaultValue(1.0)
            .range(0.0, 3.0)
            .sliderRange(0.0, 3.0)
            .build()
    );
    private final Setting<Double> grimTurnSpeed = this.sgGeneral.add(
        new DoubleSetting.Builder()
            .name("grim-turn-speed")
            .description("Degrees per tick the aim is allowed to move when it is re-requested.")
            .defaultValue(45.0)
            .range(5.0, 180.0)
            .sliderRange(10.0, 90.0)
            .build()
    );
    private final Setting<Boolean> grimAutoRocket = this.sgRocket.add(
        new BoolSetting.Builder()
            .name("grim-auto-rocket")
            .description("Light a firework before the attached one burns out, so the boost never lapses.")
            .defaultValue(true)
            .build()
    );
    private final Setting<Integer> grimRocketLead = this.sgRocket.add(
        new IntSetting.Builder()
            .name("grim-rocket-lead")
            .description("Ticks before the attached rocket's earliest expiry to light the next one.")
            .defaultValue(2)
            .range(0, 20)
            .sliderRange(0, 10)
            .visible(this.grimAutoRocket::get)
            .build()
    );
    private final Setting<Boolean> grimSwap = this.sgRocket.add(
        new BoolSetting.Builder()
            .name("swap")
            .description(
                "Hide the elytra between rockets through the chest swap instead of wearing it out: the worn elytra is swapped for a chestplate and handed back by the same silent machinery ControlFly uses, on the interval set in the BepHax tab. Off glides on elytra durability."
            )
            .defaultValue(true)
            .build()
    );
    private final Setting<Double> grimTargetSpeed = this.sgLimits.add(
        new DoubleSetting.Builder()
            .name("grim-target-speed")
            .description(
                "Horizontal speed the pitch servo holds, in blocks per tick. 1.2 is about 24 m/s and is what a -1 glide settles at."
            )
            .defaultValue(1.2)
            .range(0.2, 2.0)
            .sliderRange(0.4, 1.8)
            .build()
    );
    private final Setting<Boolean> grimSpeedServo = this.sgLimits.add(
        new BoolSetting.Builder()
            .name("grim-speed-servo")
            .description(
                "Steepen the pitch when faster than the target. Suspended while a rocket burns, because a burning rocket sets the speed, not the pitch."
            )
            .defaultValue(true)
            .build()
    );
    private final Setting<Integer> grimSetbackPause = this.sgLimits.add(
        new IntSetting.Builder()
            .name("grim-setback-pause")
            .description(
                "Ticks to stop steering for after the server moves you, so the module does not keep flying into a setback. 0 disables."
            )
            .defaultValue(20)
            .range(0, 100)
            .sliderRange(0, 60)
            .build()
    );
    private final Setting<Boolean> grimSprintJump = this.sgSprintJump.add(
        new BoolSetting.Builder()
            .name("grim-sprint-jump")
            .description(
                "Hold the jump key on a ground tick so vanilla relaunches the glide and the impulse Grim allows by default is carried back into it. Yields to ElytraBounce."
            )
            .defaultValue(false)
            .build()
    );
    private final Setting<Boolean> grimStartWithoutElytra = this.sgStart.add(
        new BoolSetting.Builder()
            .name("grim-start-without-elytra")
            .description(
                "Send the glide start yourself while the chest slot holds no elytra. Each start takes a fresh jump press in the air: the jump release is already on the wire and the press follows the start, so Grim's ElytraInput check reads the vanilla order. Grim's experimental elytra checks stay off by default; the server can still refuse the start itself."
            )
            .defaultValue(false)
            .build()
    );
    private final Setting<Integer> grimStartInterval = this.sgStart.add(
        new IntSetting.Builder()
            .name("grim-start-interval")
            .description("Ticks between two glide-start attempts. Keep it above 1: ElytraFrequency flags two starts in the same or consecutive ticks.")
            .defaultValue(10)
            .range(2, 40)
            .sliderRange(2, 20)
            .visible(this.grimStartWithoutElytra::get)
            .build()
    );
    private final ChestSwapGlide glideSwap = new ChestSwapGlide(this, BepSettings::chestSwapInterval, this::flightContext);
    private final RocketLaunchTracker rocketLaunch = new RocketLaunchTracker();
    private final List<FireworkRocketEntity> attachedScan = new ArrayList<>();
    private Set<Integer> attachedRocketIds = Set.of();
    private Object trackedPlayer;
    private float grimLockedYaw;
    private boolean grimYawArmed;
    private boolean grimJitterNegative;
    private float grimSentPitch;
    private int grimSetbackTicks;
    private int grimRocketCooldown;
    private boolean grimJumpForced;
    private int grimAirborneTicks;
    private int grimStartCooldown;

    public GrimGlide() {
        super(Bep.CATEGORY, "grim-glide", "Holds a gliding flight at the pitch Grim predicts, with the rocket aligned to the sent aim.");
    }

    public void onActivate() {
        this.trackedPlayer = this.mc.player;
        this.grimLockedYaw = this.mc.player == null ? 0.0F : this.mc.player.getYRot();
        this.resetFlight();
    }

    public void onDeactivate() {
        this.releaseAim();
        this.endJumpOverride();
        this.resetFlight();
        this.glideSwap.reset();
        this.trackedPlayer = null;
    }

    public void resetFlight() {
        this.grimYawArmed = false;
        this.grimJitterNegative = false;
        this.grimSentPitch = 0.0F;
        this.grimSetbackTicks = 0;
        this.grimRocketCooldown = 0;
        this.grimAirborneTicks = 0;
        this.grimStartCooldown = 0;
        this.rocketLaunch.reset();
        this.attachedRocketIds = Set.of();
        this.endJumpOverride();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.releaseAim();
        this.resetFlight();
        this.glideSwap.reset();
        this.trackedPlayer = null;
    }

    /**
     * Drives the module when ControlFly is not, and stands down when it is: ControlFly calls {@link #tick} from
     * its own tick, so the glide keeps the exact position in the tick it had while it was one settings group.
     */
    @EventHandler
    private void onTick(Pre event) {
        if (!this.isActive() || this.mc.player == null || this.mc.level == null) {
            return;
        }

        ControlFly control = (ControlFly)Modules.get().get(ControlFly.class);
        if (control != null && control.isActive()) {
            // ControlFly drives tick() itself on the ticks drivesGrimGlide() accepts; on any other tick the swap is ours to release.
            if (!control.drivesGrimGlide()) {
                this.glideSwap.tick(false);
            }
            return;
        }

        if (this.mc.player != this.trackedPlayer) {
            this.releaseAim();
            this.resetFlight();
            this.trackedPlayer = this.mc.player;
            this.grimLockedYaw = this.mc.player.getYRot();
        }

        if (this.mc.player.isAlive()) {
            this.tickStartGlide();
            if (!this.mc.player.isPassenger() && this.mc.player.isFallFlying()) {
                this.tick(this.observeRockets());
                return;
            }
        }

        this.glideSwap.tick(false);
    }

    @EventHandler(priority = -200)
    private void onPacketSend(Send event) {
        this.glideSwap.onPacketSend(event);
    }

    @EventHandler(priority = 200)
    private void onPacketReceive(Receive event) {
        this.glideSwap.onPacketReceive(event);
        if (event.packet instanceof ClientboundPlayerPositionPacket && this.grimSetbackTicks <= 0 && (Integer)this.grimSetbackPause.get() > 0) {
            this.grimSetbackTicks = (Integer)this.grimSetbackPause.get();
        }
    }

    @EventHandler(priority = -200)
    private void onPlaySound(PlaySoundEvent event) {
        ControlFly control = (ControlFly)Modules.get().get(ControlFly.class);
        if (this.glideSwap.isEngaged() && control != null && control.mutesElytraSound() && event.sound != null) {
            String key = event.sound.getIdentifier().toString();
            if (key.contains("item.armor.equip") || key.contains("item.elytra.flying")) {
                event.cancel();
            }
        }
    }

    @EventHandler(priority = -200)
    private void onTickPost(Post event) {
        this.endJumpOverride();
    }

    /**
     * The sustained glide held at the pitch the server predicts. Returns whether the aim is held this tick, so
     * the driver knows to keep its own steering down. {@code observedRockets} is the attached set the driver has
     * already read for this tick, so the observation is not scanned twice.
     */
    public boolean tick(Set<Integer> observedRockets) {
        if (!this.isActive()) {
            return false;
        }

        this.attachedRocketIds = observedRockets;
        this.rocketLaunch.tick(observedRockets);
        if (!this.grimCanHold()) {
            this.releaseAim();
            this.resetFlight();
            this.glideSwap.tick(false);
            return false;
        }

        RotationUtils aim = RotationUtils.getInstance();
        if (!aim.isOwner(null) && !aim.isOwner(this)) {
            this.blocked("aim owner");
            this.glideSwap.tick(false);
            return false;
        }

        this.blocked(null);
        this.yieldTo();
        this.glideSwap.tick((Boolean)this.grimSwap.get() && !this.mc.player.onGround());
        RocketBoost driven = (RocketBoost)Modules.get().get(RocketBoost.class);
        if (driven != null && driven.isActive()) {
            driven.declarePitchFree();
        }

        if (this.grimSetbackTicks > 0) {
            this.grimSetbackTicks--;
            this.releaseAim();
            return true;
        }

        if ((Boolean)this.grimFollowCamera.get()) {
            this.grimLockedYaw = this.mc.player.getYRot();
            this.grimYawArmed = true;
        } else if (!this.grimYawArmed) {
            this.grimLockedYaw = this.mc.player.getYRot();
            this.grimYawArmed = true;
        }

        float yaw = this.grimLockedYaw;
        boolean jumpHeld = ChestSwapGlide.rawJumpDown();
        boolean sneakHeld = this.mc.options.keyShift.isDown();
        boolean moving = InputKeys.movement(this.mc.player.getYRot()).lengthSqr() >= 1.0E-4;
        if (jumpHeld && !moving) {
            yaw = Mth.wrapDegrees(yaw + 180.0F);
        }

        float pitch = this.grimServoed((float)this.grimBasePitch(jumpHeld, sneakHeld));
        if ((Double)this.grimJitter.get() > 0.0) {
            yaw += (this.grimJitterNegative ? -1.0F : 1.0F) * (float)(double)this.grimJitter.get();
            this.grimJitterNegative = !this.grimJitterNegative;
        }

        if (!RotationUtils.getInstance().setRotationFull(this, 0, yaw, pitch, (Double)this.grimTurnSpeed.get())) {
            return false;
        }

        this.grimSentPitch = pitch;
        this.grimTickRocket();
        this.grimTickSprintJump();
        return true;
    }

    public String state() {
        if (this.isActive() && this.mc.player != null && this.mc.player.isFallFlying()) {
            return String.format("grim glide at pitch %.0f", this.grimSentPitch);
        } else {
            return null;
        }
    }

    private void blocked(String reason) {
        ControlFly control = (ControlFly)Modules.get().get(ControlFly.class);
        if (control != null && control.isActive()) {
            control.glideBlocked(reason);
        }
    }

    private void yieldTo() {
        ControlFly control = (ControlFly)Modules.get().get(ControlFly.class);
        if (control != null && control.isActive()) {
            control.glideYielded();
        }
    }

    private void releaseAim() {
        RotationUtils aim = RotationUtils.getInstance();
        if (aim.isOwner(this)) {
            aim.clearRotations(this);
        }
    }

    public void endJumpOverride() {
        if (this.grimJumpForced) {
            this.grimJumpForced = false;
            InputJumpOverride.clear();
        }
    }

    private Set<Integer> observeRockets() {
        AttachedFirework.collect(this.mc.level, this.mc.player, this.attachedScan);
        Set<Integer> attached = new HashSet<>();
        for (FireworkRocketEntity rocket : this.attachedScan) {
            attached.add(rocket.getId());
        }

        return attached.isEmpty() ? Set.of() : Set.copyOf(attached);
    }

    private boolean grimCanHold() {
        if (this.mc.player == null || this.mc.level == null) {
            return false;
        } else if (!this.mc.player.isFallFlying()
            || !this.mc.player.isAlive()
            || this.mc.player.isPassenger()
            || this.mc.player.isSpectator()
            || GlideOwnership.diveOwnsFlight()
            || GlideOwnership.bounceOwnsGlide()) {
            return false;
        } else {
            ElytraRecast recast = (ElytraRecast)Modules.get().get(ElytraRecast.class);
            return recast == null || !recast.isActive() || !recast.isRecovering();
        }
    }

    private double grimBasePitch(boolean jumpHeld, boolean sneakHeld) {
        if (sneakHeld) {
            return (Double)this.grimDescendPitch.get();
        } else {
            return jumpHeld ? (Double)this.grimClimbPitch.get() : (Double)this.grimCruisePitch.get();
        }
    }

    /**
     * Steepens the pitch while the player is faster than the target. Between -1 and -10 degrees the terminal
     * horizontal speed falls from 1.23 to 0.50 blocks per tick (prediction table of {@code reports/OPEN-32.md}),
     * so 12.5 degrees per block per tick. Suspended while a rocket burns: a burning rocket sets the speed.
     */
    private float grimServoed(float pitch) {
        if (!(Boolean)this.grimSpeedServo.get() || this.grimAttachedRocket() != null) {
            return pitch;
        }

        double speed = this.grimHorizontalSpeed();
        double target = (Double)this.grimTargetSpeed.get();
        if (speed <= target) {
            return pitch;
        }

        return (float)Mth.clamp(pitch - (speed - target) * GRIM_SERVO_SLOPE, GRIM_SERVO_FLOOR, pitch);
    }

    private double grimHorizontalSpeed() {
        Vec3 velocity = this.mc.player.getDeltaMovement();
        return Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
    }

    private void grimTickRocket() {
        if (this.grimRocketCooldown > 0) {
            this.grimRocketCooldown--;
            return;
        }

        if (!(Boolean)this.grimAutoRocket.get()
            || this.rocketLaunch.pending()
            || this.mc.player.isUsingItem()
            || this.grimRocketRemaining() > (Integer)this.grimRocketLead.get()) {
            return;
        }

        this.grimRocketCooldown = 1;
        this.lightRocket();
    }

    /**
     * ControlFly records the launch in its own refire cadence, so the rocket goes through its firework path while
     * it is the driver; on its own the module prepares and lights the rocket the way every other glide does.
     */
    private void lightRocket() {
        ControlFly control = (ControlFly)Modules.get().get(ControlFly.class);
        boolean lit = control != null && control.isActive() ? control.lightFireworkForGrim() : Utils.firework(this.mc, false) == 200;
        if (lit) {
            this.rocketLaunch.begin(this.attachedRocketIds);
        } else {
            this.grimRocketCooldown = 5;
        }
    }

    private int grimRocketRemaining() {
        FireworkRocketEntity attached = this.grimAttachedRocket();
        return attached == null ? 0 : RocketBoost.earliestDeath(attached);
    }

    private FireworkRocketEntity grimAttachedRocket() {
        return AttachedFirework.first(this.mc.level, this.mc.player);
    }

    /**
     * A ground tick while gliding is the only moment the sprint-jump impulse exists. Grim only patches it when
     * {@code exploit.allow-sprint-jumping-when-using-elytra} is false; with the default the impulse stays and the
     * 0.99 glide friction carries it.
     */
    private void grimTickSprintJump() {
        if ((Boolean)this.grimSprintJump.get()
            && !this.grimJumpForced
            && InputJumpOverride.get() == null
            && this.mc.player.onGround()) {
            InputJumpOverride.set(Boolean.TRUE);
            this.grimJumpForced = true;
        }
    }

    /**
     * The elytra-start variant, kept apart from the flight because the server risk is not the same one: a glide
     * started without an elytra passes Grim's default elytra checks only if it looks like a real start, and
     * whether the server itself accepts the start is outside this client's control. Each start therefore takes
     * a fresh jump press in the air: the last input packet sent must have jump up (Grim's ElytraInput rejects a
     * start while it knows jump held), and this tick's own input packet then carries the press after our start,
     * before the movement packet, the order a real elytra start has on the wire. The send is throttled above
     * the ElytraFrequency window and never issued while an elytra is worn, a chest swap holds the slot, a screen
     * is open, or the player is levitating (Grim's experimental LevitationElytra), so it cannot double a vanilla
     * start and cannot fight the swap for the elytra.
     */
    public void tickStartGlide() {
        if (!this.isActive()
            || !(Boolean)this.grimStartWithoutElytra.get()
            || this.mc.player.isFallFlying()
            || this.mc.player.onGround()
            || this.mc.player.isInWater()
            || this.mc.player.isPassenger()
            || this.mc.player.isSpectator()
            || this.mc.player.hasEffect(MobEffects.LEVITATION)
            || this.mc.gui.screen() != null
            || this.glideSwap.isEngaged()
            || this.mc.player.getInventory().getItem(38).is(Items.ELYTRA)) {
            this.grimAirborneTicks = 0;
            this.grimStartCooldown = 0;
            return;
        }

        if (this.grimStartCooldown > 0) {
            this.grimStartCooldown--;
            return;
        }

        if (++this.grimAirborneTicks < 2 || this.mc.getConnection() == null) {
            return;
        }

        // The release must already be on the wire and the press must still go out later this tick, or
        // ElytraInput reads [no release] at the start or [no jump] at the next update packet.
        if (InventoryManager.getInstance().getServerInput().jump()
            || !ChestSwapGlide.rawJumpDown()
            || Boolean.FALSE.equals(InputJumpOverride.get())) {
            return;
        }

        this.grimStartCooldown = (Integer)this.grimStartInterval.get();
        this.mc.getConnection().send(new ServerboundPlayerCommandPacket(this.mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
    }

    private String flightContext() {
        if (this.mc.player != null && this.mc.level != null) {
            Vec3 velocity = this.mc.player.getDeltaMovement();
            return String.format(
                "grim glide at %.0f b/s (%.1f vertical), pitch %.0f, Y %.0f, %s",
                velocity.horizontalDistance() * 20.0,
                velocity.y * 20.0,
                this.mc.player.getXRot(),
                this.mc.player.getY(),
                this.grimAttachedRocket() != null ? "a rocket attached" : "no rocket"
            );
        } else {
            return "no player";
        }
    }
}
