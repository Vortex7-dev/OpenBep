package bep.hax.util;

import bep.hax.managers.SwapManager;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.s2c.play.PlayerRotationS2CPacket;
import net.minecraft.util.Hand;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.ExplosionS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import net.minecraft.network.packet.s2c.play.UpdateSelectedSlotS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityTrackerUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.network.packet.c2s.play.ClientTickEndC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action;
import net.minecraft.entity.data.DataTracker.SerializedEntry;

public final class SprintAnimationReset {
    private static SprintAnimationReset instance;
    private static final int CORRECTION = 1;
    private static final int VELOCITY = 2;
    private static final int USE = 4;
    private static final int LIFECYCLE = 8;
    private static final int SLOT = 16;
    private final Module module;
    private final Setting<Boolean> keepSprint;
    private final Setting<Boolean> enabled;
    private final Setting<Boolean> diagnostics;
    private final SprintAnimationReset.State state = new SprintAnimationReset.State();
    private final SprintAnimationReset.Trace trace = new SprintAnimationReset.Trace();
    private final AtomicInteger notices = new AtomicInteger();
    private final AtomicInteger forcedSlot = new AtomicInteger(-1);
    private volatile ClientConnection connection;
    private volatile ClientPlayerEntity player;
    private ClientWorld level;
    private volatile boolean serverUsing;
    private boolean selected;
    private int teleportMoves;
    private int wireSlot = -1;
    private SprintAnimationReset.State.Attempt sending;
    private Object localAttack;
    private boolean report;
    private SprintAnimationReset.Phase reportPhase = SprintAnimationReset.Phase.BETWEEN;
    private SprintAnimationReset.Reason reportReason = SprintAnimationReset.Reason.BASELINE;

    private SprintAnimationReset(Module module, Setting<Boolean> keepSprint, Setting<Boolean> enabled, Setting<Boolean> diagnostics) {
        this.module = module;
        this.keepSprint = keepSprint;
        this.enabled = enabled;
        this.diagnostics = diagnostics;
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static void configure(Module module, Setting<Boolean> keepSprint, Setting<Boolean> enabled, Setting<Boolean> diagnostics) {
        instance = new SprintAnimationReset(module, keepSprint, enabled, diagnostics);
    }

    public static void invalidate() {
        if (instance != null) {
            instance.notices.getAndUpdate(value -> value | 8);
        }
    }

    public static boolean applied() {
        return instance != null && MeteorClient.mc.isOnThread() && instance.sync() && instance.selected && instance.state.applied();
    }

    public static boolean beforeSend(ClientConnection connection, Packet<?> packet) {
        if (isAttack(packet) && VanillaCrystalAttack.isActive()) {
            return true;
        } else if (instance == null) {
            return true;
        } else if (!MeteorClient.mc.isOnThread()) {
            if (isAttack(packet)) {
                invalidate();
            }

            return true;
        } else {
            SprintAnimationReset.State.Attempt sending = instance.sending;
            if (sending != null && packet == sending.extra) {
                instance.sync();
                return instance.state.allowExtra(sending, instance.conditions(connection, (PlayerInteractEntityC2SPacket)sending.attack));
            } else {
                return isAttack(packet) ? instance.attack(connection, (PlayerInteractEntityC2SPacket)packet) : true;
            }
        }
    }

    public static void withLocalAttack(Packet<?> packet, Runnable send) {
        SprintAnimationReset current = instance;
        if (current != null && MeteorClient.mc.isOnThread()) {
            Object previous = current.localAttack;
            current.localAttack = packet;

            try {
                send.run();
            } finally {
                current.localAttack = previous;
            }
        } else {
            send.run();
        }
    }

    public static void forwarded(ClientConnection connection, Packet<?> packet) {
        if (instance != null && MeteorClient.mc.isOnThread()) {
            SprintAnimationReset.State.forwarded(instance.sending, connection, packet);
        }
    }

    private boolean sync() {
        ClientConnection live = MeteorClient.mc.getNetworkHandler() == null ? null : MeteorClient.mc.getNetworkHandler().getConnection();
        if (live != this.connection || MeteorClient.mc.player != this.player || MeteorClient.mc.world != this.level) {
            this.connection = live;
            this.player = MeteorClient.mc.player;
            this.level = MeteorClient.mc.world;
            this.serverUsing = false;
            this.teleportMoves = 0;
            this.wireSlot = live == null ? -1 : InventoryManager.getInstance().getServerSlot();
            this.forcedSlot.set(-1);
            this.notices.set(0);
            this.state.reset();
            this.trace.tokens.clear();
        }

        boolean nowSelected = this.module.isActive() && (Boolean)this.keepSprint.get() && (Boolean)this.enabled.get();
        if (this.selected != nowSelected) {
            this.selected = nowSelected;
            this.state.reset();
        }

        this.trace.enable(this.module.isActive() && (Boolean)this.diagnostics.get());
        int pending = this.notices.getAndSet(0);
        if (pending != 0) {
            this.state.quiet(SprintAnimationReset.Reason.UNCERTAIN);
            if ((pending & 1) != 0) {
                this.teleportMoves++;
                this.trace.add(SprintAnimationReset.Token.TP);
            }

            if ((pending & 2) != 0) {
                this.trace.add(SprintAnimationReset.Token.V);
            }

            if ((pending & 4) != 0) {
                this.trace.add(SprintAnimationReset.Token.U);
            }

            if ((pending & 16) != 0) {
                this.wireSlot = this.forcedSlot.getAndSet(-1);
                this.trace.add(SprintAnimationReset.Token.S);
            }

            if ((pending & 8) != 0) {
                this.state.reset();
            }

            this.report = true;
            this.reportReason = SprintAnimationReset.Reason.UNCERTAIN;
        }

        return this.connection != null && this.player != null && this.level != null;
    }

    private boolean attack(ClientConnection outbound, PlayerInteractEntityC2SPacket attack) {
        this.sync();
        if (!this.selected && !this.trace.enabled) {
            return true;
        } else {
            this.report = true;
            this.reportPhase = this.state.phase;
            if (!this.selected) {
                this.state.wireReached = true;
                this.reportReason = SprintAnimationReset.Reason.BASELINE;
                return true;
            } else {
                SprintAnimationReset.Conditions conditions = this.conditions(outbound, attack);
                if (this.sending != null) {
                    this.state.quiet(SprintAnimationReset.Reason.REENTRANT);
                    this.state.wireReached = true;
                    this.reportReason = SprintAnimationReset.Reason.REENTRANT;
                    return SprintAnimationReset.State.forwardAttack(this.reportReason, this.localAttack == attack, conditions);
                } else {
                    HandSwingC2SPacket extra = new HandSwingC2SPacket(Hand.MAIN_HAND);
                    this.reportReason = this.state.begin(outbound, attack, extra, conditions);
                    if (this.reportReason != SprintAnimationReset.Reason.READY) {
                        return SprintAnimationReset.State.forwardAttack(this.reportReason, this.localAttack == attack, conditions);
                    } else {
                        SprintAnimationReset.State.Attempt attempt = this.state.attempt();
                        ClientPlayerEntity attackingPlayer = this.player;
                        ClientWorld attackingLevel = this.level;
                        this.sending = attempt;

                        boolean var9;
                        try {
                            outbound.send(extra);
                            this.sync();
                            boolean sameContext = MeteorClient.mc.player == attackingPlayer
                                && MeteorClient.mc.world == attackingLevel
                                && MeteorClient.mc.getNetworkHandler() != null
                                && MeteorClient.mc.getNetworkHandler().getConnection() == outbound;
                            this.reportReason = this.state.finishExtra(attempt, sameContext, attackingPlayer::resetTicksSinceLastAttack);
                            var9 = SprintAnimationReset.State.forwardAttack(this.reportReason, this.localAttack == attack, conditions);
                        } finally {
                            this.sending = null;
                        }

                        return var9;
                    }
                }
            }
        }
    }

    private SprintAnimationReset.Conditions conditions(ClientConnection outbound, PlayerInteractEntityC2SPacket attack) {
        boolean context = this.connection != null && this.player != null && this.level != null;
        Entity target = context ? this.level.getEntityById(((InventoryManager.IPlayerInteractEntityC2SPacket)attack).getTargetEntityId()) : null;
        boolean eligible = target != null
            && target != this.player
            && !target.isRemoved()
            && target.isAttackable()
            && !(target instanceof ItemEntity)
            && !(target instanceof ExperienceOrbEntity)
            && (!(target instanceof LivingEntity) || target instanceof PlayerEntity);
        boolean protocol = !ViaProtocolUtil.isPresent() || ViaProtocolUtil.targetProtocol() >= 768;
        double speed = context ? this.player.getAttributeValue(EntityAttributes.ATTACK_SPEED) : 0.0;
        boolean ready = context
            && outbound == this.connection
            && outbound.isOpen()
            && MeteorClient.mc.getNetworkHandler().isLoaded()
            && this.player.isAlive()
            && !this.player.isSpectator()
            && !this.player.hasVehicle();
        return new SprintAnimationReset.Conditions(
            this.selected,
            ready,
            protocol && speed > 0.0 && speed <= 16.0,
            eligible && !this.playerItemPierces(),
            context && this.player.isSprinting() && InventoryManager.getInstance().isServerSprinting(),
            context && (this.player.isUsingItem() || this.serverUsing),
            context && this.wireSlot == SwapManager.getInstance().getServerSlot() && SwapManager.getInstance().isAttackResetReady()
        );
    }

    private boolean playerItemPierces() {
        if (this.player == null) {
            return true;
        } else {
            int slot = SwapManager.getInstance().getServerSlot();
            return slot < 0 || slot > 8 || this.player.getInventory().getStack(slot).contains(DataComponentTypes.PIERCING_WEAPON);
        }
    }

    @EventHandler(
        priority = 201
    )
    private void onSend(Send event) {
        if (MeteorClient.mc.isOnThread()) {
            if (this.sync() && event.connection == this.connection) {
                if (this.selected || this.trace.enabled) {
                    SprintAnimationReset.Token token = token(event.packet);
                    if (token == SprintAnimationReset.Token.S) {
                        this.state.quiet(SprintAnimationReset.Reason.RECENT_SLOT);
                    } else if (token == SprintAnimationReset.Token.U || token == SprintAnimationReset.Token.R) {
                        this.state.quiet(SprintAnimationReset.Reason.RECENT_USE);
                    }

                    if (isAttack(event.packet)) {
                        this.state.request(event.packet);
                        this.report = true;
                        this.reportPhase = this.state.phase;
                    }
                }
            }
        }
    }

    @EventHandler(
        priority = 201
    )
    private void onSent(Sent event) {
        if (!MeteorClient.mc.isOnThread()) {
            if (event.connection == this.connection) {
                invalidate();
            }
        } else {
            SprintAnimationReset.State.observe(this.sending, event.connection, event.packet);
            if (this.sending == null || event.packet != this.sending.extra || this.sending.forwarded) {
                if (this.sync() && event.connection == this.connection) {
                    if (event.packet instanceof UpdateSelectedSlotC2SPacket slot) {
                        this.wireSlot = slot.getSelectedSlot();
                    }

                    if (event.packet instanceof PlayerActionC2SPacket action && action.getAction() == Action.RELEASE_USE_ITEM) {
                        this.serverUsing = false;
                    }

                    if (this.selected || this.trace.enabled) {
                        SprintAnimationReset.Token token = token(event.packet);
                        if (token != null) {
                            if (this.sending != null && event.packet == this.sending.extra) {
                                token = SprintAnimationReset.Token.X;
                            }

                            this.trace.add(token);
                            if (token == SprintAnimationReset.Token.F && this.teleportMoves > 0) {
                                this.teleportMoves--;
                            } else {
                                this.state.sent(token, event.packet);
                                if (token == SprintAnimationReset.Token.A && this.state.applied()) {
                                    this.reportReason = SprintAnimationReset.Reason.APPLIED;
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @EventHandler(
        priority = 201
    )
    private void onPre(Pre event) {
        this.sync();
        this.state.beginTick();
        if (this.selected) {
            SwapManager.getInstance();
            if (this.player != null && (this.player.isUsingItem() || this.serverUsing)) {
                this.state.quiet(SprintAnimationReset.Reason.RECENT_USE);
            }
        }

        this.trace.add(SprintAnimationReset.Token.H);
    }

    @EventHandler(
        priority = -201
    )
    private void onPost(Post event) {
        this.trace.add(SprintAnimationReset.Token.POST);
        if (this.report) {
            SprintAnimationReset.Reason reason = this.state.cancelledBeforeWire() ? SprintAnimationReset.Reason.SEND_CANCELLED : this.reportReason;
            String line = this.trace.line(this.selected, this.reportPhase, reason, System.nanoTime());
            if (line != null) {
                LogUtil.info(line);
            }

            this.report = false;
        }

        this.state.endTick();
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        this.state.reset();
        this.connection = null;
        this.player = null;
        this.level = null;
        this.serverUsing = false;
        this.wireSlot = -1;
        this.forcedSlot.set(-1);
        this.notices.set(0);
        this.trace.tokens.clear();
        this.report = false;
    }

    @EventHandler(
        priority = 200
    )
    private void onReceive(Receive event) {
        ClientPlayerEntity currentPlayer = this.player;
        if (event.connection == this.connection && currentPlayer != null) {
            int signal = 0;
            if (event.packet instanceof PlayerPositionLookS2CPacket) {
                signal = 1;
            } else if (event.packet instanceof PlayerRotationS2CPacket) {
                signal = 8;
            } else if (event.packet instanceof PlayerRespawnS2CPacket) {
                signal = 8;
            } else if (event.packet instanceof UpdateSelectedSlotS2CPacket slot) {
                this.forcedSlot.set(slot.slot());
                signal = 16;
            } else if (event.packet instanceof ExplosionS2CPacket || event.packet instanceof EntityVelocityUpdateS2CPacket motion && motion.getEntityId() == currentPlayer.getId()) {
                signal = 2;
            } else if (event.packet instanceof EntityTrackerUpdateS2CPacket metadata && metadata.id() == currentPlayer.getId()) {
                for (SerializedEntry<?> value : metadata.trackedValues()) {
                    if (value.id() == 8 && value.value() instanceof Byte flags) {
                        this.serverUsing = (flags & 1) != 0;
                        signal = 4;
                    }
                }
            }

            if (signal != 0) {
                int bits = signal;
                this.notices.getAndUpdate(valuex -> valuex | bits);
            }
        }
    }

    private static boolean isAttack(Packet<?> packet) {
        return packet instanceof PlayerInteractEntityC2SPacket && ((InventoryManager.IPlayerInteractEntityC2SPacket)packet).isAttackPacket();
    }

    private static SprintAnimationReset.Token token(Packet<?> packet) {
        if (isAttack(packet)) {
            return SprintAnimationReset.Token.A;
        } else if (packet instanceof HandSwingC2SPacket swing) {
            return swing.getHand() == Hand.MAIN_HAND ? SprintAnimationReset.Token.M : SprintAnimationReset.Token.O;
        } else if (packet instanceof PlayerMoveC2SPacket) {
            return SprintAnimationReset.Token.F;
        } else if (packet instanceof ClientTickEndC2SPacket) {
            return SprintAnimationReset.Token.E;
        } else if (packet instanceof PlayerInteractItemC2SPacket || packet instanceof PlayerInteractBlockC2SPacket) {
            return SprintAnimationReset.Token.U;
        } else if (packet instanceof UpdateSelectedSlotC2SPacket) {
            return SprintAnimationReset.Token.S;
        } else if (packet instanceof PlayerInteractEntityC2SPacket) {
            return SprintAnimationReset.Token.I;
        } else if (packet instanceof ClientCommandC2SPacket) {
            return SprintAnimationReset.Token.C;
        } else if (packet instanceof PlayerActionC2SPacket action) {
            return action.getAction() == Action.RELEASE_USE_ITEM ? SprintAnimationReset.Token.R : SprintAnimationReset.Token.D;
        } else {
            return !(packet instanceof ClickSlotC2SPacket) && !(packet instanceof CloseHandledScreenC2SPacket) ? null : SprintAnimationReset.Token.INV;
        }
    }

    record Conditions(boolean enabled, boolean connected, boolean protocol, boolean target, boolean sprinting, boolean usingItem, boolean swapReady) {
    }

    static enum Phase {
        BETWEEN,
        HEAD,
        AFTER_TICK;

        private Phase() {
        }
    }

    static enum Reason {
        BASELINE,
        READY,
        CONNECTION,
        PROTOCOL,
        TARGET,
        SPRINT,
        USING_ITEM,
        SWAP_BUSY,
        PHASE,
        DIRTY,
        TICK_BUDGET,
        RECENT_USE,
        RECENT_SLOT,
        UNCERTAIN,
        REENTRANT,
        SEND_CANCELLED,
        ANIMATION_CANCELLED,
        STALE,
        APPLIED;

        private Reason() {
        }
    }

    static final class State {
        private SprintAnimationReset.Phase phase = SprintAnimationReset.Phase.BETWEEN;
        private boolean dirty;
        private boolean moved;
        private boolean boundary;
        private boolean attempted;
        private boolean applied;
        private boolean wireReached;
        private int quietTicks = 2;
        private SprintAnimationReset.Reason quietReason = SprintAnimationReset.Reason.UNCERTAIN;
        private Object requested;
        private SprintAnimationReset.State.Attempt attempt;

        State() {
        }

        void reset() {
            this.phase = SprintAnimationReset.Phase.BETWEEN;
            this.dirty = this.moved = this.boundary = this.attempted = this.applied = this.wireReached = false;
            this.requested = null;
            this.quiet(SprintAnimationReset.Reason.UNCERTAIN);
        }

        void quiet(SprintAnimationReset.Reason reason) {
            this.quietTicks = 2;
            this.quietReason = reason;
            this.attempt = null;
            this.applied = false;
        }

        void beginTick() {
            if (this.boundary && this.quietTicks > 0) {
                this.quietTicks--;
            }

            this.boundary = false;
            this.phase = SprintAnimationReset.Phase.HEAD;
            this.attempted = this.applied = this.wireReached = false;
            this.requested = null;
            this.attempt = null;
        }

        void endTick() {
            this.phase = SprintAnimationReset.Phase.BETWEEN;
            this.applied = false;
            this.attempt = null;
        }

        void request(Object packet) {
            if (this.attempt != null) {
                this.quiet(SprintAnimationReset.Reason.REENTRANT);
            }

            this.requested = packet;
            this.applied = this.wireReached = false;
        }

        SprintAnimationReset.Reason begin(Object connection, Object attack, Object extra, SprintAnimationReset.Conditions conditions) {
            this.wireReached = true;
            this.applied = false;
            if (this.attempt != null) {
                return SprintAnimationReset.Reason.REENTRANT;
            } else {
                SprintAnimationReset.Reason gate = this.gate(conditions);
                if (gate != SprintAnimationReset.Reason.READY) {
                    return gate;
                } else if (this.attempted) {
                    return SprintAnimationReset.Reason.TICK_BUDGET;
                } else {
                    this.attempted = true;
                    this.attempt = new SprintAnimationReset.State.Attempt(connection, attack, extra);
                    return SprintAnimationReset.Reason.READY;
                }
            }
        }

        static boolean forwardAttack(SprintAnimationReset.Reason result, boolean locallyPredicted, SprintAnimationReset.Conditions conditions) {
            return result == SprintAnimationReset.Reason.READY
                || locallyPredicted
                || !conditions.enabled
                || !conditions.connected
                || !conditions.protocol
                || !conditions.target
                || !conditions.sprinting;
        }

        private SprintAnimationReset.Reason gate(SprintAnimationReset.Conditions conditions) {
            if (!conditions.enabled) {
                return SprintAnimationReset.Reason.BASELINE;
            } else if (!conditions.connected) {
                return SprintAnimationReset.Reason.CONNECTION;
            } else if (!conditions.protocol) {
                return SprintAnimationReset.Reason.PROTOCOL;
            } else if (!conditions.target) {
                return SprintAnimationReset.Reason.TARGET;
            } else if (!conditions.sprinting) {
                return SprintAnimationReset.Reason.SPRINT;
            } else if (conditions.usingItem) {
                return SprintAnimationReset.Reason.USING_ITEM;
            } else if (this.phase != SprintAnimationReset.Phase.HEAD) {
                return SprintAnimationReset.Reason.PHASE;
            } else if (this.quietTicks > 0) {
                return this.quietReason;
            } else if (this.dirty) {
                return SprintAnimationReset.Reason.DIRTY;
            } else {
                return !conditions.swapReady ? SprintAnimationReset.Reason.SWAP_BUSY : SprintAnimationReset.Reason.READY;
            }
        }

        boolean allowExtra(SprintAnimationReset.State.Attempt sending, SprintAnimationReset.Conditions conditions) {
            return sending == this.attempt && !sending.forwarded && this.gate(conditions) == SprintAnimationReset.Reason.READY;
        }

        static void forwarded(SprintAnimationReset.State.Attempt attempt, Object connection, Object packet) {
            if (attempt != null && attempt.connection == connection && attempt.extra == packet) {
                attempt.forwarded = true;
            }
        }

        static void observe(SprintAnimationReset.State.Attempt attempt, Object connection, Object packet) {
            if (attempt != null && attempt.forwarded && attempt.connection == connection && attempt.extra == packet) {
                attempt.observed = true;
            }
        }

        SprintAnimationReset.Reason finishExtra(SprintAnimationReset.State.Attempt completed, boolean sameContext, Runnable resetLocalCharge) {
            if (completed.observed && sameContext) {
                resetLocalCharge.run();
            }

            if (completed != this.attempt) {
                return SprintAnimationReset.Reason.STALE;
            } else if (!sameContext) {
                this.quiet(SprintAnimationReset.Reason.UNCERTAIN);
                return SprintAnimationReset.Reason.STALE;
            } else if (!completed.observed) {
                this.quiet(SprintAnimationReset.Reason.UNCERTAIN);
                return SprintAnimationReset.Reason.ANIMATION_CANCELLED;
            } else {
                return SprintAnimationReset.Reason.READY;
            }
        }

        SprintAnimationReset.State.Attempt attempt() {
            return this.attempt;
        }

        boolean applied() {
            return this.applied;
        }

        boolean cancelledBeforeWire() {
            return this.requested != null && !this.wireReached;
        }

        void sent(SprintAnimationReset.Token token, Object packet) {
            switch (token) {
                case A:
                    this.applied = this.attempt != null && this.attempt.attack == packet && this.attempt.observed;
                    this.attempt = null;
                    this.dirty = true;
                case M:
                case O:
                case X:
                default:
                    break;
                case F:
                    this.dirty = false;
                    this.moved = this.boundary = true;
                    this.phase = SprintAnimationReset.Phase.AFTER_TICK;
                    this.attempt = null;
                    this.applied = false;
                    break;
                case E:
                    if (!this.moved) {
                        this.dirty = false;
                    }

                    this.moved = false;
                    this.boundary = true;
                    this.phase = SprintAnimationReset.Phase.AFTER_TICK;
                    this.attempt = null;
                    this.applied = false;
                    break;
                case U:
                case R:
                    this.dirty = true;
                    this.quiet(SprintAnimationReset.Reason.RECENT_USE);
                    break;
                case S:
                    this.quiet(SprintAnimationReset.Reason.RECENT_SLOT);
                    break;
                case I:
                case C:
                case D:
                case INV:
                    this.dirty = true;
                    this.attempt = null;
                    this.applied = false;
            }
        }

        static final class Attempt {
            private final Object connection;
            private final Object attack;
            private final Object extra;
            private boolean forwarded;
            private boolean observed;

            private Attempt(Object connection, Object attack, Object extra) {
                this.connection = connection;
                this.attack = attack;
                this.extra = extra;
            }
        }
    }

    static enum Token {
        H,
        POST,
        A,
        M,
        O,
        X,
        F,
        E,
        U,
        R,
        S,
        I,
        C,
        D,
        INV,
        TP,
        V;

        private Token() {
        }
    }

    static final class Trace {
        static final int MAX_TOKENS = 16;
        static final int MAX_LINES = 40;
        private final ArrayDeque<SprintAnimationReset.Token> tokens = new ArrayDeque<>();
        private boolean enabled;
        private boolean emitted;
        private int lines;
        private long lastLine;

        Trace() {
        }

        void enable(boolean value) {
            if (this.enabled != value) {
                this.enabled = value;
                this.lines = 0;
                this.tokens.clear();
            }
        }

        void add(SprintAnimationReset.Token token) {
            if (this.enabled) {
                if (this.tokens.size() == 16) {
                    this.tokens.removeFirst();
                }

                this.tokens.addLast(token);
            }
        }

        String line(boolean experimental, SprintAnimationReset.Phase phase, SprintAnimationReset.Reason reason, long now) {
            if (this.enabled && this.lines < 40 && (!this.emitted || now - this.lastLine >= 1000000000L)) {
                this.lines++;
                this.emitted = true;
                this.lastLine = now;
                return "[sprint-animation] mode="
                    + (experimental ? "reduced-charge" : "baseline")
                    + " phase="
                    + phase
                    + " reason="
                    + reason
                    + " seq="
                    + this.tokens;
            } else {
                return null;
            }
        }
    }
}
