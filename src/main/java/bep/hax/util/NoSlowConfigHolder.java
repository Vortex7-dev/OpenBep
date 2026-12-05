package bep.hax.util;

import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.movement.NoSlow;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.PlayerInput;
import net.minecraft.component.type.UseEffectsComponent;
import net.minecraft.SharedConstants;
import net.minecraft.item.ItemStack;
import net.minecraft.block.BedBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec2f;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.network.ClientConnection;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.network.packet.s2c.play.BlockEventS2CPacket;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ChunkDeltaUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ExplosionS2CPacket;
import net.minecraft.network.packet.s2c.play.UnloadChunkS2CPacket;
import net.minecraft.network.packet.s2c.play.ChunkDataS2CPacket;
import net.minecraft.block.BlockState;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityTrackerUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityAttributesS2CPacket;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInputC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.util.math.MathHelper;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.client.input.KeyboardInput;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.util.math.Direction.Axis;

public class NoSlowConfigHolder {
    private static Setting<NoSlowConfigHolder.Mode> modeSetting;
    private static Setting<Boolean> sprintWhileUsingSetting;
    private static final NoSlowConfigHolder.BedExperiment BED = new NoSlowConfigHolder.BedExperiment();

    public NoSlowConfigHolder() {
    }

    public static void setModeSetting(Setting<NoSlowConfigHolder.Mode> setting) {
        modeSetting = setting;
        resetBedExperiment();
    }

    public static void setSprintWhileUsingSetting(Setting<Boolean> setting) {
        sprintWhileUsingSetting = setting;
    }

    public static NoSlowConfigHolder.Mode mode() {
        return modeSetting != null && active() ? (NoSlowConfigHolder.Mode)modeSetting.get() : NoSlowConfigHolder.Mode.None;
    }

    public static boolean sprintWhileUsing() {
        return sprintWhileUsingSetting != null && active() ? (Boolean)sprintWhileUsingSetting.get() : false;
    }

    private static boolean active() {
        NoSlow noSlow = (NoSlow)Modules.get().get(NoSlow.class);
        return noSlow != null && noSlow.isActive();
    }

    public static void configureBedExperiment(
        Setting<Boolean> enabled, Setting<Boolean> debug, Setting<Boolean> items, Setting<Boolean> strict, Setting<Integer> span
    ) {
        BED.enabled = enabled;
        BED.debug = debug;
        BED.items = items;
        BED.strict = strict;
        BED.span = span;
        if (!BED.subscribed) {
            MeteorClient.EVENT_BUS.subscribe(BED);
            BED.subscribed = true;
        }
    }

    public static void resetBedExperiment() {
        BED.revision.incrementAndGet();
    }

    public static void setBedDebugEnabled(boolean enabled) {
        BED.budget.enable(enabled);
    }

    public static void beginBedInput(ClientPlayerEntity player, Vec2f input) {
        BED.beginInput(player, input);
    }

    public static void endBedInput(Vec2f output) {
        BED.endInput(output);
    }

    public static void closeBedInput() {
        BED.inputScope = false;
    }

    public static void beforeBedSend() {
        BED.sending = true;
    }

    public static void afterBedSend() {
        BED.finishSend();
    }

    public static int bedInputDecision() {
        if (BED.inputScope && BED.frame != null) {
            if (BED.frame.revision != BED.revision.get()) {
                BED.state.invalidate();
                BED.frame.decision = BED.state.recovery ? -1 : 0;
                BED.frame.eligible = false;
                BED.frame.reason = "event-before-input";
            }

            BED.frame.forcedSlow = BED.frame.forcedSlow | BED.frame.decision < 0;
            return BED.frame.decision;
        } else {
            return 0;
        }
    }

    record BedBox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        boolean intersects(NoSlowConfigHolder.BedBox other) {
            return other.maxX - 1.0E-7 > this.minX
                && other.minX + 1.0E-7 < this.maxX
                && other.maxY - 1.0E-7 > this.minY
                && other.minY + 1.0E-7 < this.maxY
                && other.maxZ - 1.0E-7 > this.minZ
                && other.minZ + 1.0E-7 < this.maxZ;
        }

        boolean bedContact(int blockY, NoSlowConfigHolder.BedBox shape) {
            NoSlowConfigHolder.BedBox query = new NoSlowConfigHolder.BedBox(
                this.minX - 2.0E-4, this.minY - 2.0E-4 - 0.2, this.minZ - 2.0E-4, this.maxX + 2.0E-4, this.maxY + 2.0E-4 - 0.2, this.maxZ + 2.0E-4
            );
            return Math.abs(blockY + 0.5625 - this.minY) <= 2.0E-4 && shape.intersects(query);
        }
    }

    record BedConfig(boolean active, boolean experimental, boolean duty, boolean items, boolean strict, int span) {
        boolean enabled() {
            return this.experimental && this.prerequisites();
        }

        boolean prerequisites() {
            return this.active && this.duty && this.items && !this.strict && this.span == 1;
        }

        static boolean nativeProtocol(boolean via, int target) {
            return !via || target >= 0 && target == SharedConstants.getProtocolVersion();
        }
    }

    static final class BedDiagnosticBudget {
        private boolean enabled;
        private boolean emittedAny;
        private int emitted;
        private long last;

        BedDiagnosticBudget() {
        }

        void enable(boolean enabled) {
            if (this.enabled != enabled) {
                this.emitted = 0;
            }

            this.enabled = enabled;
        }

        boolean take(long now) {
            if (this.enabled && this.emitted < 60 && (!this.emittedAny || now - this.last >= 1000000000L)) {
                this.emitted++;
                this.emittedAny = true;
                this.last = now;
                return true;
            } else {
                return false;
            }
        }
    }

    private static final class BedExperiment {
        Setting<Boolean> enabled;
        Setting<Boolean> debug;
        Setting<Boolean> items;
        Setting<Boolean> strict;
        Setting<Integer> span;
        final NoSlowConfigHolder.BedState state = new NoSlowConfigHolder.BedState();
        final NoSlowConfigHolder.BedDiagnosticBudget budget = new NoSlowConfigHolder.BedDiagnosticBudget();
        final AtomicLong revision = new AtomicLong();
        final AtomicLong corrections = new AtomicLong();
        final AtomicLong velocities = new AtomicLong();
        final AtomicLong impulses = new AtomicLong();
        volatile ClientConnection connection;
        volatile int entityId = -1;
        boolean subscribed;
        boolean inputScope;
        boolean sending;
        boolean wireSprint;
        NoSlowConfigHolder.BedFrame frame;
        Vec3d lastSent;
        PlayerInput wireInput;
        float wireYaw = Float.NaN;
        float wirePitch = Float.NaN;
        ItemStack main = ItemStack.EMPTY;
        ItemStack off = ItemStack.EMPTY;
        NoSlowConfigHolder.BedUse use = new NoSlowConfigHolder.BedUse(-1, -1, -1);
        long session;
        long seenImpulse;

        private BedExperiment() {
        }

        NoSlowConfigHolder.BedConfig config() {
            NoSlow noSlow = (NoSlow)Modules.get().get(NoSlow.class);
            return new NoSlowConfigHolder.BedConfig(
                noSlow != null && noSlow.isActive(),
                (Boolean)this.enabled.get(),
                NoSlowConfigHolder.modeSetting.get() == NoSlowConfigHolder.Mode.DutyCycle,
                (Boolean)this.items.get(),
                (Boolean)this.strict.get(),
                (Integer)this.span.get()
            );
        }

        private void clearWire() {
            this.lastSent = null;
            this.wireInput = null;
            this.wireYaw = this.wirePitch = Float.NaN;
            this.wireSprint = false;
            this.main = this.off = ItemStack.EMPTY;
            this.use = new NoSlowConfigHolder.BedUse(-1, -1, -1);
        }

        @EventHandler
        private void onLeft(GameLeftEvent event) {
            this.state.context(null, null, null, new NoSlowConfigHolder.BedConfig(false, false, false, false, true, 1), this.revision.incrementAndGet());
            this.clearWire();
            this.frame = null;
            this.connection = null;
            this.entityId = -1;
            this.inputScope = this.sending = false;
        }

        void beginInput(ClientPlayerEntity player, Vec2f input) {
            this.inputScope = false;
            if (this.enabled != null) {
                NoSlow noSlow = (NoSlow)Modules.get().get(NoSlow.class);
                NoSlowConfigHolder.BedConfig config = this.config();
                ClientConnection nowConnection = MeteorClient.mc.getNetworkHandler() == null ? null : MeteorClient.mc.getNetworkHandler().getConnection();
                long nowRevision = this.revision.get();
                if (this.state.context(player, MeteorClient.mc.world, nowConnection, config, nowRevision)) {
                    this.clearWire();
                }

                this.connection = nowConnection;
                this.entityId = player.getId();
                if (this.seenImpulse != this.impulses.get()) {
                    this.seenImpulse = this.impulses.get();
                    this.state.impulse();
                }

                if ((Boolean)this.enabled.get() || (Boolean)this.debug.get() || this.state.enabled || this.state.recovery) {
                    if (this.frame != null && this.frame.phase.equals("input")) {
                        this.state.invalidate();
                    }

                    NoSlowConfigHolder.BedUse nowUse = new NoSlowConfigHolder.BedUse(
                        ((PlayerInventoryAccessor)player.getInventory()).getSelectedSlot(),
                        player.isUsingItem() ? player.getActiveHand().ordinal() : -1,
                        player.getItemUseTime()
                    );
                    if (this.use
                        .changed(nowUse, ItemStack.areEqual(this.main, player.getMainHandStack()), ItemStack.areEqual(this.off, player.getOffHandStack()))) {
                        this.session++;
                        this.main = player.getMainHandStack().copy();
                        this.off = player.getOffHandStack().copy();
                    }

                    this.use = nowUse;
                    this.state.session(player.isUsingItem(), this.session);
                    this.frame = new NoSlowConfigHolder.BedFrame();
                    this.frame.player = player;
                    this.frame.world = MeteorClient.mc.world;
                    this.frame.config = config;
                    this.frame.start = player.getEntityPos();
                    this.frame.keys = player.input.playerInput;
                    this.frame.input = new NoSlowConfigHolder.BedInput(input.x, input.y);
                    this.frame.yaw = player.getYaw();
                    this.frame.pitch = player.getPitch();
                    this.frame.using = player.isUsingItem();
                    this.frame.slowInput = NoSlowConfigHolder.BedModel.transform(
                        this.frame.input,
                        this.frame.using && !player.hasVehicle()
                            ? ((UseEffectsComponent)player.getActiveItem().getOrDefault(DataComponentTypes.USE_EFFECTS, UseEffectsComponent.DEFAULT)).speedMultiplier()
                            : 1.0F,
                        player.shouldSlowDown() ? (float)player.getAttributeValue(EntityAttributes.SNEAKING_SPEED) : 1.0F
                    );
                    this.frame.sprinting = player.isSprinting();
                    this.frame.revision = nowRevision;
                    Box box = player.getBoundingBox();
                    if (MeteorClient.mc.world != null
                        && box.getLengthX() <= 0.61
                        && box.getLengthZ() <= 0.61
                        && box.getLengthY() <= 1.81
                        && Math.abs(player.getX()) < 2.999998E7
                        && Math.abs(player.getZ()) < 2.999998E7) {
                        this.frame.terrain = this.bedContact(box);
                    }

                    this.frame.reason = this.eligibility(player, noSlow, config);
                    this.frame.ordinary = this.frame.reason.equals("ready");
                    this.state.assess(this.frame.ordinary);
                    this.frame.eligible = this.frame.ordinary && this.state.ready(this.frame.terrain) && !this.state.recovery;
                    if (this.frame.ordinary && !this.frame.eligible) {
                        this.frame.reason = this.state.recovery ? "slowed-entry" : "sent-history";
                    }

                    this.frame.decision = this.state.decide(this.frame.eligible);
                    if (this.frame.decision > 0) {
                        this.frame.reason = "bed-input";
                    } else if (this.frame.eligible) {
                        this.frame.reason = "baseline-off";
                    }

                    this.inputScope = true;
                }
            }
        }

        String eligibility(ClientPlayerEntity player, NoSlow noSlow, NoSlowConfigHolder.BedConfig config) {
            if (MeteorClient.mc.world == null || this.connection == null || player != MeteorClient.mc.player) {
                return "context";
            } else if (!config.active || !config.duty || !config.items || config.span != 1) {
                return "mode-items-span";
            } else if (config.strict) {
                return "strict-mode-on";
            } else if (!NoSlowConfigHolder.BedConfig.nativeProtocol(ViaProtocolUtil.isPresent(), ViaProtocolUtil.targetProtocol())) {
                return "protocol";
            } else if (this.state.quarantine > 0) {
                return "velocity-settle";
            } else if (Modules.get().getActive().stream().anyMatch(module -> module != noSlow)) {
                return "other-module";
            } else if (!noSlow.airStrict() && !noSlow.sneaking() && !noSlow.slowness() && !noSlow.hunger() && !noSlow.fluidDrag()) {
                if (player.input.getClass() == KeyboardInput.class
                    && Float.isFinite(this.frame.yaw)
                    && Float.isFinite(this.frame.pitch)
                    && !Rotations.rotating
                    && !RotationUtils.getInstance().isRotating()
                    && !RotationUtils.getInstance().isWireFresh()
                    && RotationUtils.getInstance().getSentYaw() == this.frame.yaw
                    && RotationUtils.getInstance().getSentPitch() == this.frame.pitch) {
                    PlayerInput keys = this.frame.keys;
                    NoSlowConfigHolder.BedInput keyboard = NoSlowConfigHolder.BedModel.keyboard(
                        (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0), (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0)
                    );
                    if (keyboard.equals(this.frame.input)
                        && !keys.jump()
                        && !keys.sneak()
                        && (!player.isSprinting() || keys.forward() && !keys.backward())) {
                        if (!this.frame.using
                            || ((UseEffectsComponent)player.getActiveItem().getOrDefault(DataComponentTypes.USE_EFFECTS, UseEffectsComponent.DEFAULT)).speedMultiplier() != 0.2F
                            || !ItemStack.areEqual(player.getActiveItem(), player.getStackInHand(player.getActiveHand()))) {
                            return "item-multiplier";
                        } else if (player.isOnGround()
                            && player.getPose() == EntityPose.STANDING
                            && !player.hasVehicle()
                            && !player.isGliding()
                            && !player.getAbilities().flying
                            && !player.isSpectator()
                            && !player.isCreative()
                            && !player.isSwimming()
                            && !player.isTouchingWater()
                            && !player.isInLava()
                            && !player.isClimbing()
                            && !player.isSneaking()
                            && !player.horizontalCollision
                            && !player.noClip
                            && player.isAlive()
                            && player.hurtTime <= 0
                            && player.getStatusEffects().isEmpty()) {
                            float speed = player.getMovementSpeed();
                            if (!(Math.abs(speed - (this.frame.sprinting ? 0.13F : 0.1F)) > 1.0E-6)
                                && !(Math.abs(player.getAttributeValue(EntityAttributes.MOVEMENT_SPEED) - speed) > 1.0E-6)
                                && player.getAttributeValue(EntityAttributes.SCALE) == 1.0
                                && !(Math.abs(player.getAttributeValue(EntityAttributes.GRAVITY) - 0.08) > 1.0E-9)) {
                                Vec3d velocity = player.getVelocity();
                                float friction = MeteorClient.mc.world.getBlockState(player.getVelocityAffectingPos()).getBlock().getSlipperiness();
                                float radians = this.frame.yaw * (float) (Math.PI / 180.0);
                                this.frame.pair = NoSlowConfigHolder.BedModel.pair(
                                    this.frame.input,
                                    speed,
                                    friction,
                                    MathHelper.sin(radians),
                                    MathHelper.cos(radians),
                                    velocity.x,
                                    velocity.y,
                                    velocity.z
                                );
                                if (this.frame.pair == null) {
                                    return "physics-budget";
                                } else {
                                    Box box = player.getBoundingBox();
                                    if (Math.abs(box.getLengthX() - 0.6F) > 1.0E-7
                                        || Math.abs(box.getLengthZ() - 0.6F) > 1.0E-7
                                        || Math.abs(box.getLengthY() - 1.8F) > 1.0E-7
                                        || Math.abs(box.minY - player.getY()) > 1.0E-9) {
                                        return "dimensions";
                                    } else if (!this.frame.terrain) {
                                        return "bed-start";
                                    } else if (!NoSlowConfigHolder.BedWire.samePosition(this.lastSent, this.frame.start)) {
                                        return "start-not-sent";
                                    } else {
                                        Box sweep = box.stretch(this.frame.pair.fastMove.x, 0.0, this.frame.pair.fastMove.z)
                                            .union(box.stretch(this.frame.pair.slowMove.x, 0.0, this.frame.pair.slowMove.z))
                                            .expand(0.02, 0.0, 0.02);
                                        return !this.clearBedSurface(player, sweep) ? "surface-collision" : "ready";
                                    }
                                }
                            } else {
                                return "attributes";
                            }
                        } else {
                            return "movement-state";
                        }
                    } else {
                        return "keys";
                    }
                } else {
                    return "input-rotation";
                }
            } else {
                return "other-noslow";
            }
        }

        void endInput(Vec2f output) {
            if (this.inputScope && this.frame != null) {
                this.frame.output = new NoSlowConfigHolder.BedInput(output.x, output.y);
                this.frame.slowed = this.frame.using && NoSlowConfigHolder.BedModel.finite(this.frame.output) && this.frame.output.equals(this.frame.slowInput);
                this.frame.completed = true;
                if (this.frame.pair != null) {
                    if (this.frame.output.equals(this.frame.pair.slow)) {
                        this.frame.expected = this.frame.pair.slowMove;
                    } else if (this.frame.output.equals(this.frame.pair.fast)) {
                        this.frame.expected = this.frame.pair.fastMove;
                    } else {
                        this.frame.ordinary = false;
                        this.frame.reason = "changed-input";
                        this.state.invalidate();
                    }

                    this.frame.applied = this.frame.decision > 0 && this.frame.output.equals(this.frame.pair.fast);
                }
            }
        }

        @EventHandler(
            priority = -200
        )
        private void onSend(Send event) {
            if (MeteorClient.mc.isOnThread() && event.connection == this.connection && this.frame != null && event.packet instanceof PlayerMoveC2SPacket) {
                this.frame.attempts++;
            }
        }

        @EventHandler
        private void onSent(Sent event) {
            if (event.connection == this.connection) {
                if (!MeteorClient.mc.isOnThread()) {
                    if (event.packet instanceof PlayerMoveC2SPacket || event.packet instanceof PlayerInputC2SPacket) {
                        this.revision.incrementAndGet();
                    }
                } else {
                    if (event.packet instanceof PlayerInputC2SPacket packet) {
                        this.wireInput = packet.input();
                    } else if (event.packet instanceof ClientCommandC2SPacket packet) {
                        if (packet.getMode() == ClientCommandC2SPacket.Mode.START_SPRINTING) {
                            this.wireSprint = true;
                        } else if (packet.getMode() == ClientCommandC2SPacket.Mode.STOP_SPRINTING) {
                            this.wireSprint = false;
                        }
                    } else if (event.packet instanceof PlayerMoveC2SPacket packetx) {
                        if (packetx.changesLook()) {
                            this.wireYaw = packetx.getYaw(0.0F);
                            this.wirePitch = packetx.getPitch(0.0F);
                        }

                        if (!packetx.changesPosition()) {
                            this.state.invalidate();
                            if (this.frame != null) {
                                this.frame.phase = "no-position";
                            }

                            return;
                        }

                        Vec3d sent = new Vec3d(packetx.getX(0.0), packetx.getY(0.0), packetx.getZ(0.0));
                        if (this.frame == null) {
                            this.state.invalidate();
                        } else {
                            this.frame.reports++;
                            this.frame.phase = this.sending && this.frame.completed ? "input>sent" : "unexpected-sent";
                            this.frame.dx = sent.x - this.frame.start.x;
                            this.frame.dy = sent.y - this.frame.start.y;
                            this.frame.dz = sent.z - this.frame.start.z;
                            boolean undisturbed = this.frame.revision == this.revision.get();
                            NoSlowConfigHolder.BedWire evidence = new NoSlowConfigHolder.BedWire(
                                NoSlowConfigHolder.BedWire.physicalReport(
                                    this.sending && this.frame.completed && this.frame.reports == 1,
                                    this.frame.player == MeteorClient.mc.player && this.frame.world == MeteorClient.mc.world,
                                    packetx,
                                    this.frame.player.getEntityPos(),
                                    this.frame.player.isOnGround(),
                                    this.frame.player.horizontalCollision
                                ),
                                NoSlowConfigHolder.BedWire.samePosition(this.frame.start, this.lastSent),
                                this.frame.keys.equals(this.wireInput),
                                this.wireSprint == this.frame.sprinting && this.frame.sprinting == this.frame.player.isSprinting(),
                                this.frame.using == this.frame.player.isUsingItem()
                                    && (!this.frame.using || this.frame.player.getActiveHand().ordinal() == this.use.hand)
                                    && ItemStack.areEqual(this.main, this.frame.player.getMainHandStack())
                                    && ItemStack.areEqual(this.off, this.frame.player.getOffHandStack())
                                    && ((PlayerInventoryAccessor)this.frame.player.getInventory()).getSelectedSlot() == this.use.slot,
                                this.frame.config.equals(this.config()),
                                this.frame.yaw,
                                this.wireYaw,
                                this.frame.pitch,
                                this.wirePitch
                            );
                            boolean matched = evidence.matchesExperiment();
                            boolean predicted = this.frame.expected != null
                                && Math.abs(this.frame.dx - this.frame.expected.x) < 1.0E-6
                                && Math.abs(this.frame.dz - this.frame.expected.z) < 1.0E-6
                                && Math.abs(this.frame.dy) < 1.0E-7
                                && packetx.isOnGround()
                                && !packetx.horizontalCollision();
                            this.state
                                .report(
                                    matched,
                                    this.frame.slowed && (undisturbed || !this.state.enabled),
                                    this.frame.terrain && undisturbed,
                                    this.frame.ordinary && predicted && undisturbed
                                );
                            if (!matched || !undisturbed || this.frame.ordinary && !predicted) {
                                this.state.invalidate();
                                this.frame.phase = "sent-mismatch";
                                if (this.frame.ordinary) {
                                    this.frame.reason = "wire-or-motion";
                                }
                            }

                            if ((!this.state.enabled || !this.frame.ordinary)
                                && this.frame.using
                                && this.frame.decision < 0
                                && evidence.permitsHandBack(this.frame.forcedSlow || this.frame.slowed, this.frame.output)) {
                                this.state.handBack(this.frame.ordinary, true);
                                this.frame.phase = this.frame.phase + ">handback";
                            }
                        }

                        this.lastSent = sent;
                    } else if (event.packet instanceof UpdateSelectedSlotC2SPacket
                        || event.packet instanceof PlayerInteractItemC2SPacket
                        || event.packet instanceof PlayerActionC2SPacket
                        || event.packet instanceof ClickSlotC2SPacket) {
                        this.revision.incrementAndGet();
                        this.state.invalidate();
                    }
                }
            }
        }

        @EventHandler
        private void onReceive(Receive event) {
            if (event.connection == this.connection) {
                if (event.packet instanceof PlayerPositionLookS2CPacket) {
                    this.corrections.incrementAndGet();
                    this.impulses.incrementAndGet();
                    this.revision.incrementAndGet();
                } else if (event.packet instanceof EntityVelocityUpdateS2CPacket motion && motion.getEntityId() == this.entityId
                    || event.packet instanceof ExplosionS2CPacket explosion && explosion.playerKnockback().isPresent()) {
                    this.velocities.incrementAndGet();
                    this.impulses.incrementAndGet();
                    this.revision.incrementAndGet();
                } else if (event.packet instanceof BlockEventS2CPacket) {
                    this.impulses.incrementAndGet();
                    this.revision.incrementAndGet();
                } else if (event.packet instanceof BlockUpdateS2CPacket
                    || event.packet instanceof ChunkDeltaUpdateS2CPacket
                    || event.packet instanceof ChunkDataS2CPacket
                    || event.packet instanceof UnloadChunkS2CPacket
                    || event.packet instanceof ScreenHandlerSlotUpdateS2CPacket
                    || event.packet instanceof InventoryS2CPacket
                    || event.packet instanceof EntityTrackerUpdateS2CPacket packet && packet.id() == this.entityId
                    || event.packet instanceof EntityAttributesS2CPacket) {
                    this.revision.incrementAndGet();
                }
            }
        }

        void finishSend() {
            this.sending = false;
            this.state.finishWindow(this.frame == null ? 0 : this.frame.reports, this.frame != null && this.frame.completed);
            if (this.frame != null && (this.frame.reports != 1 || !this.frame.completed)) {
                this.frame.phase = this.frame.attempts > 0 ? "cancelled-or-no-position" : "idle";
            }
        }

        @EventHandler
        private void onPost(Post event) {
            this.state.tick();
            this.finishSend();
            if (this.debug != null) {
                this.budget.enable((Boolean)this.debug.get());
            }

            if (this.frame != null && this.budget.take(System.nanoTime())) {
                LogUtil.info(
                    String.format(
                        Locale.ROOT,
                        "bed-noslow input=%.3f,%.3f output=%.3f,%.3f move=%.5f,%.5f,%.5f sprint=%s item=%s/%s terrain=%s/%s/%s stable=%d eligible=%s applied=%s reason=%s phase=%s wire=%d/%d corrections=%d velocity=%d",
                        this.frame.input.x,
                        this.frame.input.z,
                        this.frame.output == null ? 0.0F : this.frame.output.x,
                        this.frame.output == null ? 0.0F : this.frame.output.z,
                        this.frame.dx,
                        this.frame.dy,
                        this.frame.dz,
                        this.frame.sprinting,
                        this.frame.using,
                        this.use.hand == 1 ? "off" : "main",
                        this.frame.terrain,
                        this.state.currentBed,
                        this.state.previousBed,
                        this.state.stableReports,
                        this.frame.eligible,
                        this.frame.applied,
                        this.frame.reason,
                        this.frame.phase,
                        this.frame.attempts,
                        this.frame.reports,
                        this.corrections.get(),
                        this.velocities.get()
                    )
                );
            }

            this.frame = null;
            this.inputScope = false;
        }

        private boolean bedContact(Box box) {
            NoSlowConfigHolder.BedBox playerBox = bounds(box);
            int y = MathHelper.floor(box.minY);

            for (int x = MathHelper.floor(box.minX - 2.0E-4); x <= MathHelper.floor(box.maxX + 2.0E-4); x++) {
                for (int z = MathHelper.floor(box.minZ - 2.0E-4); z <= MathHelper.floor(box.maxZ + 2.0E-4); z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!MeteorClient.mc.world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) {
                        return false;
                    }

                    BlockState block = MeteorClient.mc.world.getBlockState(pos);
                    if (block.getBlock() instanceof BedBlock) {
                        for (Box shape : block.getCollisionShape(MeteorClient.mc.world, pos, ShapeContext.of(this.frame.player)).getBoundingBoxes()) {
                            if (playerBox.bedContact(y, bounds(shape.offset(pos)))) {
                                return true;
                            }
                        }
                    }
                }
            }

            return false;
        }

        private boolean clearBedSurface(ClientPlayerEntity player, Box sweep) {
            int bedY = MathHelper.floor(sweep.minY);
            if (Math.abs(sweep.minY - (bedY + 0.5625)) > 1.0E-7) {
                return false;
            } else {
                for (int x = MathHelper.floor(sweep.minX); x <= MathHelper.floor(sweep.maxX); x++) {
                    for (int z = MathHelper.floor(sweep.minZ); z <= MathHelper.floor(sweep.maxZ); z++) {
                        for (int y = bedY; y <= MathHelper.floor(sweep.maxY); y++) {
                            BlockPos pos = new BlockPos(x, y, z);
                            if (!MeteorClient.mc.world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) {
                                return false;
                            }

                            BlockState block = MeteorClient.mc.world.getBlockState(pos);
                            if (!block.getFluidState().isEmpty()) {
                                return false;
                            }

                            if (y != bedY) {
                                if (!block.isAir()) {
                                    return false;
                                }
                            } else {
                                if (!(block.getBlock() instanceof BedBlock)) {
                                    return false;
                                }

                                if (!NoSlowConfigHolder.BedGeometry.coversBedTop(
                                    block.getCollisionShape(MeteorClient.mc.world, pos, ShapeContext.of(player))
                                )) {
                                    return false;
                                }
                            }
                        }
                    }
                }

                Box above = new Box(
                    sweep.minX, sweep.minY + 1.0E-6, sweep.minZ, sweep.maxX, sweep.maxY, sweep.maxZ
                );
                return MeteorClient.mc.world.isSpaceEmpty(player, above)
                    && MeteorClient.mc.world.getOtherEntities(player, sweep.expand(1.0)).isEmpty();
            }
        }

        private static NoSlowConfigHolder.BedBox bounds(Box box) {
            return new NoSlowConfigHolder.BedBox(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
        }
    }

    private static final class BedFrame {
        ClientPlayerEntity player;
        Object world;
        NoSlowConfigHolder.BedConfig config;
        Vec3d start;
        PlayerInput keys;
        NoSlowConfigHolder.BedInput input;
        NoSlowConfigHolder.BedInput output;
        NoSlowConfigHolder.BedInput slowInput;
        NoSlowConfigHolder.BedPair pair;
        NoSlowConfigHolder.BedMotion expected;
        float yaw;
        float pitch;
        long revision;
        boolean using;
        boolean sprinting;
        boolean terrain;
        boolean eligible;
        boolean ordinary;
        boolean slowed;
        boolean completed;
        boolean applied;
        boolean forcedSlow;
        int decision;
        int attempts;
        int reports;
        String reason = "baseline";
        String phase = "input";
        double dx;
        double dy;
        double dz;

        private BedFrame() {
        }
    }

    static final class BedGeometry {
        BedGeometry() {
        }

        static boolean coversBedTop(VoxelShape shape) {
            return !shape.isEmpty()
                && shape.getMax(Axis.Y) == 0.5625
                && !VoxelShapes.matchesAnywhere(VoxelShapes.cuboid(0.0, 0.5, 0.0, 1.0, 0.5625, 1.0), shape, BooleanBiFunction.ONLY_FIRST);
        }
    }

    record BedInput(float x, float z) {
        NoSlowConfigHolder.BedInput scale(float scale) {
            return new NoSlowConfigHolder.BedInput(this.x * scale, this.z * scale);
        }

        float lengthSquared() {
            return this.x * this.x + this.z * this.z;
        }

        float length() {
            return (float)Math.sqrt(this.lengthSquared());
        }
    }

    static final class BedModel {
        static final double RESIDUAL_LIMIT = 0.015;

        BedModel() {
        }

        static NoSlowConfigHolder.BedInput keyboard(int sideways, int forward) {
            NoSlowConfigHolder.BedInput input = new NoSlowConfigHolder.BedInput(sideways, forward);
            float length = input.length();
            return length < 1.0E-4F ? new NoSlowConfigHolder.BedInput(0.0F, 0.0F) : input.scale(1.0F / length);
        }

        static NoSlowConfigHolder.BedInput transform(NoSlowConfigHolder.BedInput input, float multiplier) {
            return transform(input, multiplier, 1.0F);
        }

        static NoSlowConfigHolder.BedInput transform(NoSlowConfigHolder.BedInput input, float multiplier, float sneakMultiplier) {
            if (input.lengthSquared() == 0.0F) {
                return input;
            } else {
                NoSlowConfigHolder.BedInput scaled = input.scale(0.98F).scale(multiplier).scale(sneakMultiplier);
                float length = scaled.length();
                if (length <= 0.0F) {
                    return scaled;
                } else {
                    NoSlowConfigHolder.BedInput direction = scaled.scale(1.0F / length);
                    float x = Math.abs(direction.x);
                    float z = Math.abs(direction.z);
                    float ratio = z > x ? x / z : z / x;
                    float squareDistance = (float)Math.sqrt(1.0F + ratio * ratio);
                    return direction.scale(Math.min(length * squareDistance, 1.0F));
                }
            }
        }

        static NoSlowConfigHolder.BedMotion move(NoSlowConfigHolder.BedInput input, float speed, float sin, float cos, double vx, double vz) {
            double x = input.x;
            double z = input.z;
            double lengthSquared = x * x + z * z;
            if (lengthSquared < 1.0E-7) {
                return new NoSlowConfigHolder.BedMotion(vx, vz);
            } else {
                if (lengthSquared > 1.0) {
                    double length = Math.sqrt(lengthSquared);
                    x /= length;
                    z /= length;
                }

                x *= speed;
                z *= speed;
                return new NoSlowConfigHolder.BedMotion(vx + x * cos - z * sin, vz + z * cos + x * sin);
            }
        }

        static NoSlowConfigHolder.BedPair pair(
            NoSlowConfigHolder.BedInput input, float speed, float friction, float sin, float cos, double vx, double vy, double vz
        ) {
            if (Float.isFinite(input.x)
                && Float.isFinite(input.z)
                && input.lengthSquared() != 0.0F
                && !(input.lengthSquared() > 1.000001F)
                && Float.isFinite(speed)
                && !(speed <= 0.0F)
                && !(speed > 0.130001F)
                && friction == 0.6F
                && Float.isFinite(sin)
                && Float.isFinite(cos)
                && !(Math.abs(sin * sin + cos * cos - 1.0F) > 1.0E-6)
                && Double.isFinite(vx)
                && Double.isFinite(vz)
                && Double.isFinite(vy)
                && !(Math.abs(vy + 0.0784000015258789) > 1.0E-6)
                && !(vx * vx + vz * vz > 0.04)) {
                float acceleration = friction > 0.6 ? speed * (0.21600002F / (friction * friction * friction)) : speed;
                NoSlowConfigHolder.BedInput slow = transform(input, 0.2F);
                NoSlowConfigHolder.BedInput fast = transform(input, 1.0F);
                NoSlowConfigHolder.BedMotion slowMove = move(slow, acceleration, sin, cos, vx, vz);
                NoSlowConfigHolder.BedMotion fastMove = move(fast, acceleration, sin, cos, vx, vz);
                double dx = fastMove.x - slowMove.x;
                double dz = fastMove.z - slowMove.z;
                double residual = dx * dx + dz * dz;
                return withinBudget(residual) && !(fastMove.x * fastMove.x + fastMove.z * fastMove.z > 0.1)
                    ? new NoSlowConfigHolder.BedPair(slow, fast, slowMove, fastMove, residual)
                    : null;
            } else {
                return null;
            }
        }

        static boolean withinBudget(double squared) {
            return Double.isFinite(squared) && squared > 0.0 && squared < 0.015;
        }

        static boolean finite(NoSlowConfigHolder.BedInput input) {
            return input != null && Float.isFinite(input.x) && Float.isFinite(input.z);
        }
    }

    record BedMotion(double x, double z) {
    }

    record BedPair(
        NoSlowConfigHolder.BedInput slow,
        NoSlowConfigHolder.BedInput fast,
        NoSlowConfigHolder.BedMotion slowMove,
        NoSlowConfigHolder.BedMotion fastMove,
        double residualSquared
    ) {
    }

    static final class BedState {
        private Object player;
        private Object world;
        private Object connection;
        private NoSlowConfigHolder.BedConfig config;
        private long revision;
        private long session;
        private boolean using;
        private boolean applied;
        private boolean qualifying;
        boolean enabled;
        boolean recovery;
        boolean currentBed;
        boolean previousBed;
        int stableReports;
        int quarantine;

        BedState() {
        }

        boolean context(Object player, Object world, Object connection, NoSlowConfigHolder.BedConfig config, long revision) {
            boolean replaced = this.player != player || this.world != world || this.connection != connection;
            if (!replaced && config.equals(this.config)) {
                if (revision != this.revision) {
                    this.invalidate();
                }
            } else {
                this.recovery = this.recovery | (this.enabled || this.applied || config.enabled());
                this.qualifying = false;
                this.clearHistory();
            }

            this.player = player;
            this.world = world;
            this.connection = connection;
            this.config = config;
            this.revision = revision;
            this.enabled = config.enabled();
            return replaced;
        }

        void session(boolean using, long session) {
            if (this.using != using || this.session != session) {
                this.recovery = this.recovery | (this.enabled || this.applied);
                this.qualifying = false;
                this.clearHistory();
            }

            this.using = using;
            this.session = session;
        }

        void assess(boolean ordinary) {
            boolean next = this.enabled && this.using && ordinary;
            if (next && !this.qualifying) {
                this.recovery = true;
                this.clearHistory();
            }

            this.qualifying = next;
        }

        boolean ready(boolean current) {
            return this.quarantine == 0 && current && this.currentBed && this.previousBed && this.stableReports >= 2;
        }

        int decide(boolean eligible) {
            if (this.using && this.recovery) {
                return -1;
            } else if (this.using && this.enabled && this.qualifying && this.config.prerequisites() && eligible && this.ready(true)) {
                this.applied = true;
                return 1;
            } else if (this.applied) {
                this.recovery = true;
                return this.using ? -1 : 0;
            } else {
                return 0;
            }
        }

        void report(boolean matched, boolean slowed, boolean terrain, boolean ordinary) {
            if (!matched) {
                this.invalidate();
            } else {
                this.previousBed = this.currentBed;
                this.currentBed = terrain;
                this.stableReports = terrain && ordinary && this.quarantine == 0 ? Math.min(2, this.stableReports + 1) : 0;
                if (this.using && slowed) {
                    this.recovery = false;
                    this.applied = false;
                }
            }
        }

        void invalidate() {
            this.recovery = this.recovery | (this.qualifying || this.applied);
            this.clearHistory();
        }

        void finishWindow(int reports, boolean completed) {
            if (reports != 1 || !completed) {
                this.invalidate();
            }
        }

        void handBack(boolean ordinary, boolean sentSlowInput) {
            if ((!this.enabled || !ordinary) && this.using && sentSlowInput) {
                this.recovery = this.applied = this.qualifying = false;
                this.clearHistory();
            }
        }

        void impulse() {
            this.invalidate();
            this.quarantine = 20;
        }

        void tick() {
            if (this.quarantine > 0) {
                this.quarantine--;
            }
        }

        private void clearHistory() {
            this.currentBed = this.previousBed = false;
            this.stableReports = 0;
        }
    }

    record BedUse(int slot, int hand, int ticks) {
        boolean changed(NoSlowConfigHolder.BedUse next, boolean sameMain, boolean sameOff) {
            return this.slot != next.slot || this.hand != next.hand || next.ticks < this.ticks || !sameMain || !sameOff;
        }
    }

    record BedWire(
        boolean physicalReport,
        boolean sameStart,
        boolean sameInput,
        boolean sameSprint,
        boolean sameUse,
        boolean sameConfig,
        float yaw,
        float wireYaw,
        float pitch,
        float wirePitch
    ) {
        static boolean physicalReport(boolean ordered, boolean sameContext, PlayerMoveC2SPacket packet, Vec3d actual, boolean grounded, boolean horizontalCollision) {
            return ordered
                && sameContext
                && packet.changesPosition()
                && samePosition(new Vec3d(packet.getX(0.0), packet.getY(0.0), packet.getZ(0.0)), actual)
                && packet.isOnGround() == grounded
                && packet.horizontalCollision() == horizontalCollision;
        }

        boolean matchesExperiment() {
            return this.physicalReport
                && this.sameStart
                && this.sameInput
                && this.sameSprint
                && this.sameUse
                && this.sameConfig
                && this.yaw == this.wireYaw
                && this.pitch == this.wirePitch;
        }

        boolean matchesRecovery() {
            return this.physicalReport;
        }

        boolean permitsHandBack(boolean itemSlowApplied, NoSlowConfigHolder.BedInput output) {
            return this.matchesRecovery() && itemSlowApplied && NoSlowConfigHolder.BedModel.finite(output);
        }

        static boolean samePosition(Vec3d a, Vec3d b) {
            return a != null && b != null && a.squaredDistanceTo(b) < 1.0E-16;
        }
    }

    public static enum Mode {
        None,
        HandSwap,
        V3,
        DutyCycle;

        private Mode() {
        }
    }
}
