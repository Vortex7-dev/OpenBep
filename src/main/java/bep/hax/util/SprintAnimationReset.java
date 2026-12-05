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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;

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
    private volatile Connection connection;
    private volatile LocalPlayer player;
    private ClientLevel level;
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
        return instance != null && MeteorClient.mc.isSameThread() && instance.sync() && instance.selected && instance.state.applied();
    }

    public static boolean beforeSend(Connection connection, Packet<?> packet) {
        if (isAttack(packet) && VanillaCrystalAttack.isActive()) {
            return true;
        } else if (instance == null) {
            return true;
        } else if (!MeteorClient.mc.isSameThread()) {
            if (isAttack(packet)) {
                invalidate();
            }

            return true;
        } else {
            SprintAnimationReset.State.Attempt sending = instance.sending;
            if (sending != null && packet == sending.extra) {
                instance.sync();
                return instance.state.allowExtra(sending, instance.conditions(connection, (ServerboundInteractPacket)sending.attack));
            } else {
                return isAttack(packet) ? instance.attack(connection, (ServerboundInteractPacket)packet) : true;
            }
        }
    }

    public static void withLocalAttack(Packet<?> packet, Runnable send) {
        SprintAnimationReset current = instance;
        if (current != null && MeteorClient.mc.isSameThread()) {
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

    public static void forwarded(Connection connection, Packet<?> packet) {
        if (instance != null && MeteorClient.mc.isSameThread()) {
            SprintAnimationReset.State.forwarded(instance.sending, connection, packet);
        }
    }

    private boolean sync() {
        Connection live = MeteorClient.mc.getConnection() == null ? null : MeteorClient.mc.getConnection().getConnection();
        if (live != this.connection || MeteorClient.mc.player != this.player || MeteorClient.mc.level != this.level) {
            this.connection = live;
            this.player = MeteorClient.mc.player;
            this.level = MeteorClient.mc.level;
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

    private boolean attack(Connection outbound, ServerboundInteractPacket attack) {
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
                    ServerboundSwingPacket extra = new ServerboundSwingPacket(InteractionHand.MAIN_HAND);
                    this.reportReason = this.state.begin(outbound, attack, extra, conditions);
                    if (this.reportReason != SprintAnimationReset.Reason.READY) {
                        return SprintAnimationReset.State.forwardAttack(this.reportReason, this.localAttack == attack, conditions);
                    } else {
                        SprintAnimationReset.State.Attempt attempt = this.state.attempt();
                        LocalPlayer attackingPlayer = this.player;
                        ClientLevel attackingLevel = this.level;
                        this.sending = attempt;

                        boolean var9;
                        try {
                            outbound.send(extra);
                            this.sync();
                            boolean sameContext = MeteorClient.mc.player == attackingPlayer
                                && MeteorClient.mc.level == attackingLevel
                                && MeteorClient.mc.getConnection() != null
                                && MeteorClient.mc.getConnection().getConnection() == outbound;
                            this.reportReason = this.state.finishExtra(attempt, sameContext, attackingPlayer::resetOnlyAttackStrengthTicker);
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

    private SprintAnimationReset.Conditions conditions(Connection outbound, ServerboundInteractPacket attack) {
        boolean context = this.connection != null && this.player != null && this.level != null;
        Entity target = context ? this.level.getEntity(((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)attack).getTargetEntityId()) : null;
        boolean eligible = target != null
            && target != this.player
            && !target.isRemoved()
            && target.isAttackable()
            && !(target instanceof ItemEntity)
            && !(target instanceof ExperienceOrb)
            && (!(target instanceof LivingEntity) || target instanceof Player);
        boolean protocol = !ViaProtocolUtil.isPresent() || ViaProtocolUtil.targetProtocol() >= 768;
        double speed = context ? this.player.getAttributeValue(Attributes.ATTACK_SPEED) : 0.0;
        boolean ready = context
            && outbound == this.connection
            && outbound.isConnected()
            && MeteorClient.mc.getConnection().hasClientLoaded()
            && this.player.isAlive()
            && !this.player.isSpectator()
            && !this.player.isPassenger();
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
            return slot < 0 || slot > 8 || this.player.getInventory().getItem(slot).has(DataComponents.PIERCING_WEAPON);
        }
    }

    @EventHandler(
        priority = 201
    )
    private void onSend(Send event) {
        if (MeteorClient.mc.isSameThread()) {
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
        if (!MeteorClient.mc.isSameThread()) {
            if (event.connection == this.connection) {
                invalidate();
            }
        } else {
            SprintAnimationReset.State.observe(this.sending, event.connection, event.packet);
            if (this.sending == null || event.packet != this.sending.extra || this.sending.forwarded) {
                if (this.sync() && event.connection == this.connection) {
                    if (event.packet instanceof ServerboundSetCarriedItemPacket slot) {
                        this.wireSlot = slot.getSlot();
                    }

                    if (event.packet instanceof ServerboundPlayerActionPacket action && action.getAction() == Action.RELEASE_USE_ITEM) {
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
        LocalPlayer currentPlayer = this.player;
        if (event.connection == this.connection && currentPlayer != null) {
            int signal = 0;
            if (event.packet instanceof ClientboundPlayerPositionPacket) {
                signal = 1;
            } else if (event.packet instanceof ClientboundPlayerRotationPacket) {
                signal = 8;
            } else if (event.packet instanceof ClientboundRespawnPacket) {
                signal = 8;
            } else if (event.packet instanceof ClientboundSetHeldSlotPacket slot) {
                this.forcedSlot.set(slot.slot());
                signal = 16;
            } else if (event.packet instanceof ClientboundExplodePacket || event.packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == currentPlayer.getId()) {
                signal = 2;
            } else if (event.packet instanceof ClientboundSetEntityDataPacket metadata && metadata.id() == currentPlayer.getId()) {
                for (DataValue<?> value : metadata.packedItems()) {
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
        return packet instanceof ServerboundInteractPacket && ((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)packet).isAttackPacket();
    }

    private static SprintAnimationReset.Token token(Packet<?> packet) {
        if (isAttack(packet)) {
            return SprintAnimationReset.Token.A;
        } else if (packet instanceof ServerboundSwingPacket swing) {
            return swing.getHand() == InteractionHand.MAIN_HAND ? SprintAnimationReset.Token.M : SprintAnimationReset.Token.O;
        } else if (packet instanceof ServerboundMovePlayerPacket) {
            return SprintAnimationReset.Token.F;
        } else if (packet instanceof ServerboundClientTickEndPacket) {
            return SprintAnimationReset.Token.E;
        } else if (packet instanceof ServerboundUseItemPacket || packet instanceof ServerboundUseItemOnPacket) {
            return SprintAnimationReset.Token.U;
        } else if (packet instanceof ServerboundSetCarriedItemPacket) {
            return SprintAnimationReset.Token.S;
        } else if (packet instanceof ServerboundInteractPacket) {
            return SprintAnimationReset.Token.I;
        } else if (packet instanceof ServerboundPlayerCommandPacket) {
            return SprintAnimationReset.Token.C;
        } else if (packet instanceof ServerboundPlayerActionPacket action) {
            return action.getAction() == Action.RELEASE_USE_ITEM ? SprintAnimationReset.Token.R : SprintAnimationReset.Token.D;
        } else {
            return !(packet instanceof ServerboundContainerClickPacket) && !(packet instanceof ServerboundContainerClosePacket) ? null : SprintAnimationReset.Token.INV;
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
