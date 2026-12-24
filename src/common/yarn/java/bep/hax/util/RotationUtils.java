package bep.hax.util;

import java.util.Random;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.math.Vec2f;
import net.minecraft.util.math.Vec3d;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.TeleportConfirmC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.util.math.MathHelper;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.c2s.play.ClientTickEndC2SPacket;

public class RotationUtils {
    private static RotationUtils INSTANCE;
    public static final double DEFAULT_TURN_SPEED = 45.0;
    public static final double DEFAULT_ALIGN_EPS = 2.0;
    public static final int DEFAULT_DECAY_TICKS = 4;
    /** Ticks a silent aim is held after the action before the camera comes back. */
    public static final int KEEP_TICKS = 2;
    public static final double DECAY_TURN_SPEED = 80.0;
    private float serverYaw = 0.0F;
    private float serverPitch = 0.0F;
    private Float finalYaw = null;
    private Float finalPitch = null;
    private float currentYaw = 0.0F;
    private float currentPitch = 0.0F;
    private double turnSpeed = 45.0;
    private boolean syncMovement = false;
    private static final float WIRE_NUDGE = 0.01F;
    private int wireFreshTicks = 0;
    private float wireNudge = 0.0F;
    /** Smallest aim change Grim accepts between two looks: below it, AimDuplicateLook and DuplicateRotPlace flag. */
    private static final float MIN_AIM_DELTA = 0.05F;
    /** Below this the requested aim is the one already held: rewriting it would only put a sub-pixel look on the wire. */
    private static final float SAME_AIM_EPS = 0.1F;
    /**
     * Ticks a held aim survives once it has caught up with its target, before its owner is released. Every
     * absolute request refreshes it ({@link #KEEP_TICKS}); lattice offsets carry their own
     * {@link #offsetKeepTicks} instead. Repeating the same aim inside this window costs nothing on the wire.
     */
    private int keepTicks = 0;
    private boolean instant;
    private boolean decaying = false;
    private int decayTicks = 0;
    private Object decayOwner;
    private Integer offsetK = null;
    private float offsetPitch = 0.0F;
    private int offsetKeepTicks = 0;
    private boolean direct;
    private int cachedInputSteps = 0;
    private boolean inputStepsValid = false;
    private boolean initialized = false;
    private RotationUtils.ItemUseAim itemUseAim;
    private boolean itemUseTickSent;
    private boolean itemUseDispatched;
    private boolean movedSinceTickEnd;
    private boolean clearAfterItemUse;
    private Object owner;
    private int ownerPriority;
    private final float quantum;
    private final Random random = new Random();
    private static final boolean[][] INPUT_DIRS = new boolean[][]{
        {true, false, false, false},
        {true, false, false, true},
        {false, false, false, true},
        {false, true, false, true},
        {false, true, false, false},
        {false, true, true, false},
        {false, false, true, false},
        {true, false, true, false}
    };

    private RotationUtils() {
        float sens = 0.35F + this.random.nextFloat() * 0.3F;
        float f = sens * 0.6F + 0.2F;
        this.quantum = f * f * f * 8.0F * 0.15F;
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static RotationUtils getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new RotationUtils();
        }

        return INSTANCE;
    }

    @EventHandler(
        priority = -200
    )
    public void onPacketSent(Sent event) {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.world != null
            && MeteorClient.mc.getNetworkHandler() != null
            && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
            if (event.packet instanceof TeleportConfirmC2SPacket
                || event.packet instanceof PlayerInteractItemC2SPacket
                || event.packet instanceof PlayerMoveC2SPacket
                || event.packet instanceof ClientTickEndC2SPacket) {
                if (!MeteorClient.mc.isOnThread()) {
                    Packet<?> packet = event.packet;
                    ClientConnection connection = event.connection;
                    MeteorClient.mc.execute(() -> this.onPacketSent(new Sent(packet, connection)));
                } else {
                    if (event.packet instanceof TeleportConfirmC2SPacket) {
                        this.beforeTeleportApplied(MeteorClient.mc.getNetworkHandler());
                    }

                    if (this.itemUseAim != null && event.packet instanceof PlayerInteractItemC2SPacket) {
                        this.itemUseDispatched = true;
                    }

                    boolean movement = event.packet instanceof PlayerMoveC2SPacket;
                    boolean tickEnd = event.packet instanceof ClientTickEndC2SPacket;
                    if (this.itemUseAim != null && isItemUseTickBoundary(movement, tickEnd, this.movedSinceTickEnd)) {
                        this.itemUseTickSent = true;
                    }

                    if (movement) {
                        this.movedSinceTickEnd = true;
                    }

                    if (tickEnd) {
                        this.movedSinceTickEnd = false;
                    }

                    if (event.packet instanceof PlayerMoveC2SPacket packet && packet.changesLook()) {
                        this.serverYaw = packet.getYaw(this.serverYaw);
                        this.serverPitch = packet.getPitch(this.serverPitch);
                    }
                }
            }
        }
    }

    public void beforeTeleportApplied(ClientPlayNetworkHandler listener) {
        if (MeteorClient.mc.isOnThread() && listener != null && MeteorClient.mc.getNetworkHandler() == listener) {
            this.itemUseAim = null;
            this.itemUseTickSent = this.movedSinceTickEnd = false;
            this.clearAfterItemUse = false;
            this.clearAll();
        }
    }

    @EventHandler
    public void onGameLeft(GameLeftEvent event) {
        this.itemUseAim = null;
        this.itemUseTickSent = this.movedSinceTickEnd = false;
        this.clearAfterItemUse = false;
        this.clearAll();
        this.initialized = false;
        this.wireFreshTicks = 0;
        this.wireNudge = 0.0F;
        this.serverYaw = 0.0F;
        this.serverPitch = 0.0F;
        this.currentYaw = 0.0F;
        this.currentPitch = 0.0F;
    }

    @EventHandler(
        priority = 202
    )
    public void onTickPre(Pre event) {
        if (this.itemUseAim == null || this.itemUseTickSent) {
            this.itemUseAim = null;
            this.itemUseTickSent = false;
            if (this.clearAfterItemUse) {
                this.clearAll();
                this.clearAfterItemUse = false;
            }
        }

        this.inputStepsValid = false;
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            if (this.wireFreshTicks > 0) {
                this.wireFreshTicks--;
                // A fixed 0.01 again, not one mouse dot (quantum = f^3 * 8 * 0.15, so ~0.15 degrees at 50%
                // sensitivity and ~0.61 at 100%): RocketBoost derives its boost vector from getSentYaw(), so that
                // nudge changed the look it sent every tick and it took a setback on every tick on 1.21.11. Back to
                // the fixed nudge until that is solved some other way.
                this.wireNudge = this.wireNudge > 0.0F ? -WIRE_NUDGE : WIRE_NUDGE;
            } else {
                this.wireNudge = 0.0F;
            }

            if (!this.initialized) {
                this.serverYaw = MeteorClient.mc.player.getYaw();
                this.serverPitch = MeteorClient.mc.player.getPitch();
                this.currentYaw = this.serverYaw;
                this.currentPitch = this.serverPitch;
                this.initialized = true;
            }

            if (this.finalYaw != null || this.finalPitch != null) {
                if (this.syncMovement
                    || !MeteorClient.mc.player.isGliding() && !MeteorClient.mc.player.isSwimming() && !MeteorClient.mc.player.hasVehicle()) {
                    if (this.decaying) {
                        this.finalYaw = MeteorClient.mc.player.getYaw();
                        this.finalPitch = MeteorClient.mc.player.getPitch();
                    }

                    boolean ease = !this.direct || this.decaying;
                    double maxStep = this.decaying ? Math.min(this.turnSpeed, DECAY_TURN_SPEED) : this.turnSpeed;
                    double frac = 0.55 + 0.3 * this.random.nextDouble();
                    double yawRemaining = MathHelper.wrapDegrees(this.finalYaw - this.currentYaw);
                    double yawStep = MathHelper.clamp(ease ? yawRemaining * frac : yawRemaining, -maxStep, maxStep);
                    int yawDots = (int)Math.round(yawStep / this.quantum);
                    if (Math.abs(yawDots) >= 2) {
                        yawDots += this.random.nextInt(3) - 1;
                    }

                    this.currentYaw = this.currentYaw + yawDots * this.quantum;
                    double pitchRemaining = this.finalPitch - this.currentPitch;
                    double pitchStep = MathHelper.clamp(ease ? pitchRemaining * frac : pitchRemaining, -maxStep, maxStep);
                    int pitchDots = (int)Math.round(pitchStep / this.quantum);
                    if (Math.abs(pitchDots) >= 2) {
                        pitchDots += this.random.nextInt(3) - 1;
                    }

                    this.currentPitch = MathHelper.clamp(this.currentPitch + pitchDots * this.quantum, -90.0F, 90.0F);
                } else {
                    this.clearAll();
                }
            }
        }
    }

    @EventHandler(
        priority = -200
    )
    public void onTickPost(Post event) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            if (this.offsetK != null && this.offsetKeepTicks-- <= 0) {
                this.offsetK = null;
            }

            if (this.finalYaw == null && this.finalPitch == null) {
                if (this.offsetK == null) {
                    this.owner = null;
                    this.ownerPriority = 0;
                }
            } else if (this.decaying) {
                if (this.decayTicks-- <= 0 || this.alignedNow(DEFAULT_ALIGN_EPS)) {
                    this.clearAll();
                }
            } else if (this.alignedNow(DEFAULT_ALIGN_EPS)) {
                if (this.keepTicks > 0) {
                    this.keepTicks--;
                } else if (this.instant) {
                    this.clearAll();
                } else {
                    this.decaying = true;
                    this.syncMovement = false;
                    this.decayTicks = DEFAULT_DECAY_TICKS;
                    this.decayOwner = this.owner;
                    this.owner = null;
                    this.ownerPriority = 0;
                }
            }
        }
    }

    private boolean claim(Object owner, int priority) {
        if (this.itemUseAim != null) {
            return false;
        } else if (this.owner != null && this.owner != owner && !this.decaying && priority <= this.ownerPriority) {
            return false;
        } else {
            this.owner = owner;
            this.ownerPriority = owner == null ? 0 : priority;
            this.decayOwner = null;
            this.inputStepsValid = false;
            this.direct = false;
            return true;
        }
    }

    public boolean isOwner(Object owner) {
        return this.owner == owner;
    }

    public boolean isOwnDecay(Object owner) {
        return this.decaying && owner != null && this.decayOwner == owner;
    }

    public void release(Object owner) {
        if (this.owner == owner) {
            this.owner = null;
            this.ownerPriority = 0;
        }
    }

    public boolean setRotationSilent(float yaw, float pitch, double turnSpeed) {
        return this.setRotationSmooth(yaw, pitch, turnSpeed, false);
    }

    public boolean setRotationSilent(Object owner, int priority, float yaw, float pitch, double turnSpeed) {
        return this.setRotationSmooth(owner, priority, yaw, pitch, turnSpeed, false);
    }

    public boolean setRotationSilentDirect(Object owner, int priority, float yaw, float pitch, double turnSpeed) {
        if (!this.setRotationSmooth(owner, priority, yaw, pitch, turnSpeed, false)) {
            return false;
        } else {
            this.direct = true;
            return true;
        }
    }

    public boolean setRotationFull(Object owner, int priority, float yaw, float pitch, double turnSpeed) {
        return this.setRotationSmooth(owner, priority, yaw, pitch, turnSpeed, true);
    }

    public boolean setRotationSilentInstant(Object owner, int priority, float yaw, float pitch) {
        if (!this.claim(owner, priority)) {
            return false;
        } else if (this.holdsAim(yaw, pitch)) {
            this.keepTicks = KEEP_TICKS;
            this.syncMovement = false;
            this.instant = true;
            return true;
        } else {
            yaw = this.shortestYaw(yaw);
            pitch = this.varyAimPitch(yaw, pitch);
            this.finalYaw = yaw;
            this.finalPitch = MathHelper.clamp(pitch, -90.0F, 90.0F);
            this.currentYaw = yaw;
            this.currentPitch = this.finalPitch;
            this.turnSpeed = 45.0;
            this.syncMovement = false;
            this.keepTicks = KEEP_TICKS;
            this.instant = true;
            this.decaying = false;
            this.offsetK = null;
            this.offsetKeepTicks = 0;
            return true;
        }
    }

    public boolean setRotationFullInstant(Object owner, int priority, float yaw, float pitch) {
        if (!this.claim(owner, priority)) {
            return false;
        } else {
            yaw = this.shortestYaw(yaw);
            this.finalYaw = yaw;
            this.finalPitch = pitch;
            this.currentYaw = yaw;
            this.currentPitch = MathHelper.clamp(pitch, -90.0F, 90.0F);
            this.turnSpeed = 45.0;
            this.syncMovement = true;
            this.keepTicks = KEEP_TICKS;
            this.instant = true;
            this.decaying = false;
            this.offsetK = null;
            this.offsetKeepTicks = 0;
            return true;
        }
    }

    /**
     * True when the aim being requested is the one already held, jitter included: nothing to put on the wire, so
     * the caller only needs its hold refreshed. Anything beyond {@link #SAME_AIM_EPS} is a real change.
     */
    private boolean holdsAim(float yaw, float pitch) {
        if (this.decaying || this.direct || this.offsetK != null || !this.isRotating() || !this.alignedNow(SAME_AIM_EPS)) {
            return false;
        } else {
            float aim = this.shortestYaw(yaw);
            return Math.abs(MathHelper.wrapDegrees(aim - this.currentYaw)) <= SAME_AIM_EPS
                && Math.abs(this.varyAimPitch(aim, pitch) - this.currentPitch) <= SAME_AIM_EPS;
        }
    }

    private float shortestYaw(float yaw) {
        return this.serverYaw + MathHelper.wrapDegrees(yaw - this.serverYaw);
    }

    public boolean setRotationSmooth(float yaw, float pitch, double turnSpeed, boolean sync) {
        return this.setRotationSmooth(null, 0, yaw, pitch, turnSpeed, sync);
    }

    public boolean setRotationSmooth(Object owner, int priority, float yaw, float pitch, double turnSpeed, boolean sync) {
        if (!this.claim(owner, priority)) {
            return false;
        } else {
            if (this.finalYaw == null && this.finalPitch == null) {
                this.currentYaw = this.serverYaw;
                this.currentPitch = this.serverPitch;
            }

            this.finalYaw = yaw;
            this.finalPitch = pitch;
            this.turnSpeed = turnSpeed;
            this.syncMovement = sync;
            this.keepTicks = KEEP_TICKS;
            this.instant = false;
            this.decaying = false;
            this.offsetK = null;
            this.offsetKeepTicks = 0;
            return true;
        }
    }

    public boolean setRotationOffset(Object owner, int priority, int k45, float pitch) {
        if (!this.claim(owner, priority)) {
            return false;
        } else {
            this.offsetK = k45;
            this.offsetPitch = MathHelper.clamp(pitch, -90.0F, 90.0F);
            this.offsetKeepTicks = 2;
            this.finalYaw = null;
            this.finalPitch = null;
            this.syncMovement = false;
            this.keepTicks = 0;
            this.instant = false;
            this.decaying = false;
            this.decayTicks = 0;
            return true;
        }
    }

    public boolean isOffsetRotation() {
        return this.offsetK != null;
    }

    public void clearRotations() {
        this.clearRotations(null);
    }

    public void clearRotations(Object owner) {
        if (this.owner == null || this.owner == owner) {
            if (this.itemUseAim != null) {
                this.clearAfterItemUse = true;
            } else {
                this.clearAll();
            }
        }
    }

    private void clearAll() {
        this.finalYaw = null;
        this.finalPitch = null;
        this.syncMovement = false;
        this.keepTicks = 0;
        this.decaying = false;
        this.decayTicks = 0;
        this.offsetK = null;
        this.offsetKeepTicks = 0;
        this.owner = null;
        this.ownerPriority = 0;
        this.decayOwner = null;
        this.inputStepsValid = false;
        this.direct = false;
        this.instant = false;
    }

    public boolean isRotating() {
        return this.itemUseAim != null || this.finalYaw != null || this.finalPitch != null || this.offsetK != null;
    }

    public float getRotationYaw() {
        if (this.itemUseAim != null) {
            return this.itemUseAim.yaw();
        } else if (this.offsetK != null && MeteorClient.mc.player != null) {
            return MeteorClient.mc.player.getYaw() + this.offsetK.intValue() * 45.0F;
        } else {
            return this.finalYaw == null && this.finalPitch == null
                ? (MeteorClient.mc.player != null ? MeteorClient.mc.player.getYaw() : 0.0F)
                : this.currentYaw;
        }
    }

    public float getRotationPitch() {
        if (this.itemUseAim != null) {
            return this.itemUseAim.pitch();
        } else if (this.offsetK != null) {
            return this.offsetPitch;
        } else {
            return this.finalYaw == null && this.finalPitch == null
                ? (MeteorClient.mc.player != null ? MeteorClient.mc.player.getPitch() : 0.0F)
                : this.currentPitch;
        }
    }

    public float getSentYaw() {
        return this.itemUseAim != null ? this.itemUseAim.yaw() : this.shortestYaw(this.getRotationYaw()) + this.wireNudge;
    }

    public float getSentPitch() {
        return this.getRotationPitch();
    }

    /**
     * Offsets a pitch by a step derived from the aim itself, so two different blocks get different looks while the
     * same block keeps the same one: an aim that does not move must not put a sub-pixel look on the wire
     * ({@link #setRotationSilentInstant} then keeps the held aim as is). Yaw is left exact: the face and ray checks
     * downstream depend on it.
     */
    public float varyAimPitch(float yaw, float pitch) {
        int step = (int)Math.floor(Math.abs(yaw) * 7.0 + Math.abs(pitch) * 3.0) & 3;
        return MathHelper.clamp(pitch + step * MIN_AIM_DELTA, -90.0F, 90.0F);
    }

    public boolean prepareItemUse() {
        if (MeteorClient.mc.isOnThread() && MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            this.itemUseTickSent = false;
            if (this.itemUseAim != null) {
                return true;
            } else {
                float yaw = this.getSentYaw();
                float pitch = this.getSentPitch();
                boolean sync = this.syncMovement || !this.isRotating();
                if (Float.isFinite(yaw) && Float.isFinite(pitch) && !(Math.abs(pitch) > 90.0F)) {
                    this.itemUseAim = new RotationUtils.ItemUseAim(yaw, pitch, sync, this.offsetK);
                    this.itemUseDispatched = false;
                    this.inputStepsValid = false;
                    return true;
                } else {
                    return false;
                }
            }
        } else {
            return false;
        }
    }

    public void finishItemUse() {
        if (this.itemUseAim != null && !this.itemUseDispatched) {
            this.itemUseAim = null;
            this.itemUseTickSent = false;
            this.inputStepsValid = false;
            if (this.clearAfterItemUse) {
                this.clearAll();
                this.clearAfterItemUse = false;
            }
        }
    }

    static boolean isItemUseTickBoundary(boolean movement, boolean tickEnd, boolean movedSinceTickEnd) {
        return movement || tickEnd && !movedSinceTickEnd;
    }

    public void keepWireFresh() {
        this.wireFreshTicks = 2;
    }

    public boolean isWireFresh() {
        return this.wireNudge != 0.0F;
    }

    public boolean isAligned(double eps) {
        return this.owner != null ? false : this.alignedNow(eps);
    }

    public boolean isAligned() {
        return this.isAligned(2.0);
    }

    public boolean isAlignedFor(Object owner, double eps) {
        return this.owner != owner ? false : this.alignedNow(eps);
    }

    public boolean isAlignedFor(Object owner) {
        return this.isAlignedFor(owner, 2.0);
    }

    private boolean alignedNow(double eps) {
        if (this.offsetK != null) {
            return true;
        } else if (!this.isRotating()) {
            return true;
        } else {
            double dy = this.finalYaw == null ? 0.0 : Math.abs(MathHelper.wrapDegrees(this.finalYaw - this.currentYaw));
            double dp = this.finalPitch == null ? 0.0 : Math.abs(this.finalPitch - this.currentPitch);
            return dy <= eps && dp <= eps;
        }
    }

    public Float getMovementPitch() {
        if (this.itemUseAim != null) {
            return this.itemUseAim.sync() ? this.itemUseAim.pitch() : null;
        } else {
            return this.syncMovement && this.isRotating() ? this.currentPitch : null;
        }
    }

    public Float getMovementYaw() {
        if (this.itemUseAim != null) {
            return this.itemUseAim.sync() ? this.itemUseAim.yaw() : null;
        } else {
            return this.syncMovement && this.isRotating() ? this.currentYaw : null;
        }
    }

    public int getInputSteps() {
        if (!this.inputStepsValid) {
            this.cachedInputSteps = this.computeInputSteps();
            this.inputStepsValid = true;
        }

        return this.cachedInputSteps;
    }

    private int computeInputSteps() {
        if (MeteorClient.mc.player == null) {
            return 0;
        } else if (this.itemUseAim != null) {
            if (this.itemUseAim.sync()) {
                return 0;
            } else if (this.itemUseAim.offset() != null) {
                return -this.itemUseAim.offset();
            } else {
                float delta = MathHelper.wrapDegrees(MeteorClient.mc.player.getYaw() - this.itemUseAim.yaw());
                return !MeteorClient.mc.player.isUsingItem() && !MeteorClient.mc.player.shouldSlowDown()
                    ? Math.round(delta / 45.0F)
                    : 2 * Math.round(delta / 90.0F);
            }
        } else if (this.offsetK != null) {
            return -this.offsetK;
        } else if (this.finalYaw == null && this.finalPitch == null) {
            return 0;
        } else if (this.syncMovement) {
            return 0;
        } else {
            float delta = MathHelper.wrapDegrees(MeteorClient.mc.player.getYaw() - this.currentYaw);
            boolean scaled = MeteorClient.mc.player.isUsingItem() || MeteorClient.mc.player.isInSneakingPose() || MeteorClient.mc.player.isCrawling();
            return scaled ? 2 * Math.round(delta / 90.0F) : Math.round(delta / 45.0F);
        }
    }

    public Float getMoveYaw() {
        if (MeteorClient.mc.player == null || !this.isRotating()) {
            return null;
        } else if (this.itemUseAim == null) {
            if (this.offsetK != null) {
                return this.getSentYaw();
            } else {
                return this.syncMovement ? this.currentYaw : this.currentYaw + this.getInputSteps() * 45.0F;
            }
        } else {
            return !this.itemUseAim.sync() && this.itemUseAim.offset() == null ? this.itemUseAim.yaw() + this.getInputSteps() * 45.0F : this.itemUseAim.yaw();
        }
    }

    public PlayerInput rotateDeclaredInput(PlayerInput in) {
        return rotateInput(in, this.getInputSteps());
    }

    static PlayerInput rotateInput(PlayerInput in, int k) {
        if (k == 0) {
            return in;
        } else {
            int s = (in.left() ? 1 : 0) - (in.right() ? 1 : 0);
            int f = (in.forward() ? 1 : 0) - (in.backward() ? 1 : 0);
            if (s == 0 && f == 0) {
                return in;
            } else {
                int idx = 0;

                for (int i = 0; i < 8; i++) {
                    int ds = (INPUT_DIRS[i][2] ? 1 : 0) - (INPUT_DIRS[i][3] ? 1 : 0);
                    int df = (INPUT_DIRS[i][0] ? 1 : 0) - (INPUT_DIRS[i][1] ? 1 : 0);
                    if (ds == s && df == f) {
                        idx = i;
                        break;
                    }
                }

                boolean[] d = INPUT_DIRS[Math.floorMod(idx + k, 8)];
                return new PlayerInput(d[0], d[1], d[2], d[3], in.jump(), in.sneak(), in.sprint());
            }
        }
    }

    public Vec2f rotateMovementInput(Vec2f original) {
        return MeteorClient.mc.player != null && (this.itemUseAim == null ? this.offsetK : this.itemUseAim.offset()) != null
            ? movementInput(this.rotateDeclaredInput(MeteorClient.mc.player.input.playerInput))
            : original;
    }

    static Vec2f movementInput(PlayerInput input) {
        return new Vec2f((input.left() ? 1 : 0) - (input.right() ? 1 : 0), (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0))
            .normalize();
    }

    public float getMoveSpeedScale() {
        if (this.itemUseAim == null || !this.itemUseAim.sync() && this.itemUseAim.offset() == null) {
            if (MeteorClient.mc.player == null || this.offsetK != null || this.syncMovement) {
                return 1.0F;
            } else if (this.finalYaw == null && this.finalPitch == null) {
                return 1.0F;
            } else {
                int k = this.getInputSteps();
                if ((k & 1) == 0) {
                    return 1.0F;
                } else {
                    PlayerInput in = MeteorClient.mc.player.input.playerInput;
                    int s = (in.left() ? 1 : 0) - (in.right() ? 1 : 0);
                    int f = (in.forward() ? 1 : 0) - (in.backward() ? 1 : 0);
                    if (s == 0 && f == 0) {
                        return 1.0F;
                    } else {
                        boolean realDiagonal = s != 0 && f != 0;
                        return realDiagonal ? 0.98F : 1.0204082F;
                    }
                }
            }
        } else {
            return 1.0F;
        }
    }

    public boolean isSprintBlocked() {
        if (this.itemUseAim != null && this.itemUseAim.sync()) {
            return false;
        } else {
            return MeteorClient.mc.player != null && !this.syncMovement && this.isRotating()
                ? sprintBlocked(MeteorClient.mc.player.input.playerInput, this.getInputSteps())
                : false;
        }
    }

    static boolean sprintBlocked(PlayerInput input, int steps) {
        return steps != 0 && !rotateInput(input, steps).forward();
    }

    public float getServerYaw() {
        return this.serverYaw;
    }

    public float getServerPitch() {
        return this.serverPitch;
    }

    public static float[] getRotationsTo(Vec3d src, Vec3d dest) {
        double diffX = dest.x - src.x;
        double diffY = dest.y - src.y;
        double diffZ = dest.z - src.z;
        double yaw = Math.toDegrees(Math.atan2(diffZ, diffX)) - 90.0;
        double pitch = -Math.toDegrees(Math.atan2(diffY, Math.hypot(diffX, diffZ)));
        return new float[]{MathHelper.wrapDegrees((float)yaw), MathHelper.wrapDegrees((float)pitch)};
    }

    public static Vec3d getRotationVector(float pitch, float yaw) {
        float pitchRad = pitch * (float) (Math.PI / 180.0);
        float yawRad = -yaw * (float) (Math.PI / 180.0);
        float cosPitch = MathHelper.cos(pitchRad);
        float sinPitch = MathHelper.sin(pitchRad);
        float cosYaw = MathHelper.cos(yawRad);
        float sinYaw = MathHelper.sin(yawRad);
        return new Vec3d(sinYaw * cosPitch, -sinPitch, cosYaw * cosPitch);
    }

    private record ItemUseAim(float yaw, float pitch, boolean sync, Integer offset) {
    }
}
