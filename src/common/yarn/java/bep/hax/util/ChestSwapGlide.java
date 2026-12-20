package bep.hax.util;

import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.EntitySyncedDataAccessor;
import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.entity.player.InteractItemEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.util.ActionResult;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Vec3d;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.network.packet.s2c.play.EntityTrackerUpdateS2CPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.s2c.play.PlayerActionResponseS2CPacket;
import net.minecraft.util.TypeFilter;
import net.minecraft.network.packet.s2c.common.CommonPingS2CPacket;
import net.minecraft.network.packet.c2s.common.CommonPongC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket.Mode;
import net.minecraft.entity.data.DataTracker.SerializedEntry;

public class ChestSwapGlide {
    private static final TypeFilter<Entity, FireworkRocketEntity> FIREWORK_TYPE = TypeFilter.instanceOf(FireworkRocketEntity.class);
    private static final int HOLD_GRACE_TICKS = 8;
    private static final int CLEAR_WAIT_TICKS = 24;
    private static final int CONFLICT_DEFER_MAX = 2;
    private static final int NO_PING = Integer.MIN_VALUE;
    private static final double GHOST_REACH = 4.0;
    private static final double GHOST_MARGIN = 2.0;
    private static final double ARM_HYSTERESIS = 2.0;
    private static final int RESTORE_RETRY_TICKS = 80;
    private static final int ARM_SETTLE_TICKS = 10;
    private static final int CLEAR_RTT_DEFAULT = 6;
    private static final int CLEAR_RTT_MAX = 12;
    private static volatile ChestSwapGlide instance;
    private static final List<ChestSwapGlide> watchers = new CopyOnWriteArrayList<>();
    private static boolean startAwaitsMove;
    private static final ChestSwapGlide.JumpPulse jumpPulse = new ChestSwapGlide.JumpPulse();
    private static Packet<?> awaitedDispatch;
    private static boolean dispatched;
    static final int HELD_USE_TICKS = 6;
    private static final int NO_HELD_USE = -1073741824;
    private static int heldUseTick = -1073741824;
    private static final AtomicReference<Object> clearHolder = new AtomicReference<>();
    private static final ArrayDeque<Integer> heldPongs = new ArrayDeque<>();
    private static final ChestSwapGlide.PongHistory answeredPongs = new ChestSwapGlide.PongHistory();
    private final Module owner;
    private final IntSupplier intervalTicks;
    private final Supplier<String> flightContext;
    private volatile int preTick;
    private int lastClientTick = -1;
    private boolean doubleTickWarned;
    private boolean engaged;
    private boolean finishing;
    private int burstTick = -100;
    private int outTick = -1;
    private int lastOutTick = -2;
    private final ChestSwapGlide.SwapOutWatch swapOut = new ChestSwapGlide.SwapOutWatch();
    private boolean stallNoted;
    private boolean burstNow;
    private boolean burstWanted;
    private volatile boolean resetPending;
    private volatile boolean detached;
    private int detachedSince = -1;
    private Object detachedPlayer;
    private int conflictDefer;
    private int postDefer;
    private boolean settleYielded;
    private String lastProblem;
    private boolean pairSeen;
    private int pairSlot = -1;
    private String flightNote;
    private int restoreOwedSince = -1;
    private Object restoreOwedPlayer;
    private final HotbarFetch plateFetch;
    private final IntOpenHashSet attachedFireworks = new IntOpenHashSet();
    private final ArrayList<FireworkRocketEntity> attachedFireworkScan = new ArrayList<>();
    private boolean rocketBurstDue;
    private int clearRttTicks = 6;
    private int groundClearTicks;
    private boolean groundNoted;
    private int groundHandBacks;
    private boolean groundObserved;
    private boolean groundWasClear;
    private double groundNeeded;
    private volatile boolean holdsClears;
    private volatile boolean holdActive;
    private volatile int lastPingId = Integer.MIN_VALUE;
    private volatile int holdPingId = Integer.MIN_VALUE;
    private int keptFromPingId = Integer.MIN_VALUE;
    private boolean clearHeld;
    private boolean exposed;
    private int holdTicks;
    private int exposedTicks;
    private int bursts;
    private int refused;
    private int released;
    private int exposures;
    private int maxHold;
    private int lostDurability;
    private int lastDamage = -1;
    private static final int SAMPLES = 12;
    private final long[] sampleGapMs = new long[12];
    private final int[] sampleMoves = new int[12];
    private final boolean[] sampleBurst = new boolean[12];
    private int sampleHead;
    private long lastTickNanos;
    private int movesThisTick;
    private long maxTickGapMs;
    private int bunchedTicks;
    private volatile long lastPingNanos;
    private volatile long maxPingGapMs;
    private int teleports;
    private int grimSetbacks;
    private static volatile long genericHoldUntil = 0L;
    private static boolean readingRawJump;

    public ChestSwapGlide(Module owner, IntSupplier intervalTicks) {
        this(owner, intervalTicks, () -> "");
    }

    public ChestSwapGlide(Module owner, IntSupplier intervalTicks, Supplier<String> flightContext) {
        this.owner = owner;
        this.intervalTicks = intervalTicks;
        this.flightContext = flightContext;
        this.plateFetch = new HotbarFetch(this, this::plateFetched);
        if (watchers.isEmpty()) {
            MeteorClient.EVENT_BUS.subscribe(new ChestSwapGlide.TickHooks());
        }

        watchers.add(this);
    }

    public boolean isEngaged() {
        return this.engaged;
    }

    public static ChestSwapGlide engaged() {
        return instance;
    }

    public Module owner() {
        return this.owner;
    }

    public boolean isServerGliding() {
        return MeteorClient.mc.player != null
            && MeteorClient.mc.player.isGliding()
            && (!this.engaged || this.burstNow || !this.clearHeld && ChestPieces.isGlider(MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST)));
    }

    public int bursts() {
        return this.bursts;
    }

    public static boolean gliderWorn() {
        return MeteorClient.mc.player != null && ChestPieces.isGlider(MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST));
    }

    public static ItemStack gliderStack() {
        if (MeteorClient.mc.player == null) {
            return ItemStack.EMPTY;
        } else {
            ItemStack chest = MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST);
            if (ChestPieces.isGlider(chest)) {
                return chest;
            } else {
                ChestSwapGlide swap = instance;
                if (swap != null && PlayerInventory.isValidHotbarIndex(swap.pairSlot) && ChestPieces.isGlider(pairStack(swap.pairSlot))) {
                    return pairStack(swap.pairSlot);
                } else if (ChestPieces.isGlider(MeteorClient.mc.player.getOffHandStack())) {
                    return MeteorClient.mc.player.getOffHandStack();
                } else {
                    return ChestPieces.isGlider(MeteorClient.mc.player.getMainHandStack()) ? MeteorClient.mc.player.getMainHandStack() : ItemStack.EMPTY;
                }
            }
        }
    }

    public static boolean gliderAtHand() {
        return MeteorClient.mc.player != null && (gliderWorn() || gliderHand() != null || gliderHotbarSlot() >= 0);
    }

    private static Hand gliderHand() {
        for (Hand hand : new Hand[]{Hand.OFF_HAND, Hand.MAIN_HAND}) {
            if (ChestPieces.isChestGlider(MeteorClient.mc.player.getStackInHand(hand))) {
                return hand;
            }
        }

        return null;
    }

    private static int gliderHotbarSlot() {
        for (int slot = 0; slot < 9; slot++) {
            if (ChestPieces.isChestGlider(MeteorClient.mc.player.getInventory().getStack(slot))) {
                return slot;
            }
        }

        return -1;
    }

    public String stats() {
        return String.format(
            "%d bursts, %d swaps refused, %d clears let go, %d clears exposed, %d ground hand-backs, %d durability lost, hold max %d",
            this.bursts,
            this.refused,
            this.released,
            this.exposures,
            this.groundHandBacks,
            this.lostDurability,
            this.maxHold
        );
    }

    public String telemetry() {
        String line = String.format(
            "ticks: max gap %d ms, %d bunched | pings: max gap %d ms | %d teleports (%d Grim setbacks)",
            this.maxTickGapMs,
            this.bunchedTicks,
            this.maxPingGapMs,
            this.teleports,
            this.grimSetbacks
        );
        this.maxTickGapMs = 0L;
        this.bunchedTicks = 0;
        this.maxPingGapMs = 0L;
        return line;
    }

    public void tick(boolean armed) {
        this.tick(armed, false);
    }

    public void tick(boolean armed, boolean wantBurst) {
        if (this.owner.isActive()) {
            this.resetPending = false;
            boolean tookOver = this.detached;
            this.detached = false;
            int clientTick = TickPacer.clientTick();
            if (clientTick == this.lastClientTick && !tookOver) {
                if (!this.doubleTickWarned) {
                    this.doubleTickWarned = true;
                    this.owner
                        .warning(
                            "Chest swap: %s ticks twice per client tick (its handlers are subscribed twice) - ignoring the second call.",
                            new Object[]{this.owner.name}
                        );
                }
            } else {
                boolean wireIdle = this.movesThisTick == 0;
                if (clientTick != this.lastClientTick) {
                    this.lastClientTick = clientTick;
                    this.preTick++;
                    this.sampleTick();
                }

                this.burstNow = false;
                this.burstWanted = wantBurst;
                if (MeteorClient.mc.player != null && MeteorClient.mc.world != null && MeteorClient.mc.player.isAlive()) {
                    boolean rocketGone = this.trackFireworks();
                    if (armed && heldUse(MeteorClient.mc.player.isUsingItem(), clientTick, heldUseTick)) {
                        armed = false;
                    }

                    if (armed) {
                        armed = this.groundClear();
                    } else {
                        this.groundClearTicks = 0;
                        this.groundNoted = false;
                    }

                    if (armed && !this.engaged && (instance != null || clearHolder.get() != null)) {
                        armed = false;
                    }

                    if (!armed) {
                        if (!this.engaged) {
                            return;
                        }

                        this.finishing = true;
                    } else if (!this.engaged) {
                        if (!this.engage()) {
                            return;
                        }
                    } else {
                        this.finishing = false;
                    }

                    if (rocketGone && !this.rocketBurstDue) {
                        this.rocketBurstDue = true;
                        if (BepSettings.debug()) {
                            this.owner
                                .info(
                                    "Chest swap: a rocket burnt out with %s - bursting at the first legal tick so Grim gets its pong.",
                                    new Object[]{this.holdActive ? "a clear held" : "its clear still on the way"}
                                );
                        }
                    }

                    this.watchDurability();
                    if (wireIdle) {
                        RotationUtils.getInstance().keepWireFresh();
                    }

                    ItemStack chest = MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST);
                    int pair = this.findPair(chest);
                    if (pair >= 0) {
                        this.pairSeen = true;
                        this.flightNote = null;
                        if (PlayerInventory.isValidHotbarIndex(pair)) {
                            this.pairSlot = pair;
                        }
                    }

                    if (this.finishing) {
                        this.finish(chest, pair);
                    } else if (this.holdActive || this.exposed) {
                        this.serviceHold(chest, pair);
                    } else if (ChestPieces.isGlider(chest)) {
                        if (ChestSwapReconciler.binding(chest)) {
                            this.problem("Chest swap: the worn elytra has Curse of Binding and cannot be swapped - gliding on durability.");
                        } else if (pair < 0) {
                            this.supplyChestplate();
                        } else if (this.preTick - this.lastOutTick >= 2 && this.bracketedUse(pair, true)) {
                            this.outTick = this.preTick;
                            this.lastProblem = null;
                        }
                    } else if (pair < 0) {
                        this.problem("Chest swap: chest armour worn with no elytra in the hotbar or the off hand - nothing to glide with.");
                    } else if (this.outTick >= 0) {
                        if (this.preTick - this.outTick >= this.intervalTicks.getAsInt() + 24) {
                            this.restartUnansweredClear(chest, pair);
                        }
                    } else if (this.due()) {
                        this.burst(chest, pair, true);
                    }

                    this.holdsClears = this.engaged;
                } else {
                    if (this.engaged) {
                        this.disengage();
                    }

                    this.attachedFireworks.clear();
                }
            }
        }
    }

    private void supplyChestplate() {
        DeepSwapManager deep = DeepSwapManager.getInstance();
        int carried = ChestPieces.bestPiece(false, 9, 36, slot -> deep.isReservedByOther(null, slot));
        if (carried >= 0) {
            if (HotbarFetch.room() < 0) {
                this.noteOnce(
                    "Chest swap: no hotbar slot to move the chestplate into - free one, or set the inventory swap slot in the BepHax tab. Gliding on elytra durability until then."
                );
            } else {
                this.plateFetch.fetch(carried);
            }
        } else if (!ChestPieces.carriedAnywhere(ChestPieces::isChestArmor)) {
            this.noteOnce("Chest swap: no chestplate anywhere in the inventory - gliding on elytra durability.");
        } else if (!ChestPieces.carriedAnywhere(stack -> ChestPieces.isChestArmor(stack) && !ChestSwapReconciler.binding(stack))) {
            this.noteOnce("Chest swap: the only chestplate carried has Curse of Binding and would never come off again - gliding on elytra durability.");
        }
    }

    private void plateFetched(int slot) {
        this.pairSlot = slot;
        if (BepSettings.debug()) {
            this.owner.info("Chest swap: chestplate moved into hotbar slot %d.", new Object[]{slot + 1});
        }
    }

    private void noteOnce(String message) {
        if (!message.equals(this.flightNote)) {
            this.flightNote = message;
            this.owner.warning(message, new Object[0]);
        }
    }

    public void reset() {
        if (this.engaged && MeteorClient.mc.player != null && MeteorClient.mc.getNetworkHandler() != null && !jumpPulse.beforeInput) {
            this.resetPending = true;
        } else if (this.engaged
            && MeteorClient.mc.player != null
            && MeteorClient.mc.getNetworkHandler() != null
            && !MeteorClient.mc.player.isOnGround()
            && MeteorClient.mc.player.isGliding()) {
            if (!this.detached) {
                this.detached = true;
                this.detachedSince = TickPacer.clientTick();
                this.detachedPlayer = MeteorClient.mc.player;
            }

            this.resetPending = false;
            this.finishing = true;
            this.handBackDetached();
        } else {
            this.resetPending = false;
            if (this.engaged && MeteorClient.mc.player != null) {
                if (this.holdActive || this.clearHeld) {
                    this.release("the chest swap stopped");
                }

                this.restoreOrOwe();
            }

            this.disengage();
            this.forget();
        }
    }

    private void handBackDetached() {
        if (!this.engaged) {
            this.detached = false;
        } else if (MeteorClient.mc.player != null
            && MeteorClient.mc.world != null
            && MeteorClient.mc.player.isAlive()
            && MeteorClient.mc.player == this.detachedPlayer
            && MeteorClient.mc.getNetworkHandler() != null) {
            int clientTick = TickPacer.clientTick();
            if (clientTick != this.lastClientTick) {
                this.lastClientTick = clientTick;
                this.preTick++;
                this.sampleTick();
                this.burstNow = false;
                this.burstWanted = false;
                this.trackFireworks();
            }

            ItemStack chest = MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST);
            if (!this.holdActive && clientTick - this.detachedSince > 2 * (this.intervalTicks.getAsInt() + 24) + 8 + 12) {
                if (this.clearHeld) {
                    this.release("the hand-back ran out of time");
                }

                this.handBackGlider();
            } else {
                this.finish(chest, this.findPair(chest));
            }

            this.holdsClears = this.engaged;
            if (!this.engaged) {
                this.forget();
            }
        } else {
            this.disengage();
            this.forget();
        }
    }

    private void forget() {
        this.lastOutTick = -2;
        this.bursts = 0;
        this.refused = 0;
        this.released = 0;
        this.exposures = 0;
        this.maxHold = 0;
        this.lostDurability = 0;
        this.lastDamage = -1;
        this.lastProblem = null;
        this.teleports = 0;
        this.grimSetbacks = 0;
        this.maxTickGapMs = 0L;
        this.bunchedTicks = 0;
        this.maxPingGapMs = 0L;
        this.lastTickNanos = 0L;
    }

    private void sampleTick() {
        long now = System.nanoTime();
        long gapMs = this.lastTickNanos == 0L ? 50L : (now - this.lastTickNanos) / 1000000L;
        this.lastTickNanos = now;
        this.sampleGapMs[this.sampleHead] = gapMs;
        this.sampleMoves[this.sampleHead] = this.movesThisTick;
        this.sampleBurst[this.sampleHead] = this.burstNow;
        this.sampleHead = (this.sampleHead + 1) % 12;
        this.movesThisTick = 0;
        if (gapMs > this.maxTickGapMs) {
            this.maxTickGapMs = gapMs;
        }

        if (gapMs < 15L) {
            this.bunchedTicks++;
        }
    }

    public void onPacketSend(Send event) {
        if (!event.isCancelled() && event.packet instanceof PlayerMoveC2SPacket packet) {
            if (packet.changesPosition()) {
                this.movesThisTick++;
            }
        }
    }

    public static void afterSendPosition() {
        try {
            if (startAwaitsMove && MeteorClient.mc.player != null && MeteorClient.mc.getNetworkHandler() != null) {
                startAwaitsMove = false;
                RotationUtils rot = RotationUtils.getInstance();
                MeteorClient.mc
                    .getNetworkHandler()
                    .sendPacket(
                        new LookAndOnGround(rot.getSentYaw(), rot.getSentPitch(), MeteorClient.mc.player.isOnGround(), MeteorClient.mc.player.horizontalCollision)
                    );
                return;
            }
        } finally {
            jumpPulse.endTick();
        }
    }

    private boolean trackFireworks() {
        if (MeteorClient.mc.world == null) {
            this.attachedFireworks.clear();
            return false;
        } else {
            boolean var10;
            try {
                MeteorClient.mc
                    .world
                    .collectEntitiesByType(
                        FIREWORK_TYPE,
                        MeteorClient.mc.player.getBoundingBox().expand(2.0),
                        rocketx -> ((FireworkRocketEntityAccessor)rocketx).getAttachedToEntity() == MeteorClient.mc.player,
                        this.attachedFireworkScan
                    );

                for (FireworkRocketEntity rocket : this.attachedFireworkScan) {
                    this.attachedFireworks.remove(rocket.getId());
                }

                boolean gone = !this.attachedFireworks.isEmpty();
                this.attachedFireworks.clear();

                for (FireworkRocketEntity rocket : this.attachedFireworkScan) {
                    this.attachedFireworks.add(rocket.getId());
                }

                var10 = gone;
            } finally {
                boolean oversized = this.attachedFireworkScan.size() > 64;
                this.attachedFireworkScan.clear();
                if (oversized) {
                    this.attachedFireworkScan.trimToSize();
                }
            }

            return var10;
        }
    }

    private String recentTicks() {
        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < 12; i++) {
            int idx = (this.sampleHead + i) % 12;
            if (i > 0) {
                sb.append(' ');
            }

            sb.append(this.sampleGapMs[idx]).append('/').append(this.sampleMoves[idx]);
            if (this.sampleBurst[idx]) {
                sb.append('*');
            }
        }

        return sb.toString();
    }

    private String swapState() {
        if (MeteorClient.mc.player == null) {
            return "no player";
        } else {
            String groundState = this.groundObserved
                ? String.format("%s (%.1f needed)", this.groundWasClear ? "clear" : "within reach", this.groundNeeded)
                : "unknown";
            String worn = ChestPieces.isGlider(MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST)) ? "elytra worn" : "chest armour worn";
            if (!this.engaged) {
                return "off, " + worn + ", ground " + groundState;
            } else {
                String hold = this.holdActive
                    ? "clear held " + this.holdTicks + " ticks"
                    : (
                        this.clearHeld
                            ? "clear in hand"
                            : (
                                this.outTick >= 0
                                    ? "swap-out unanswered " + (this.preTick - this.outTick) + " ticks" + this.swapOut.describe()
                                    : "no clear in flight"
                            )
                    );
                return String.format(
                    "engaged, %s, last burst %d ticks ago, %s, %d pongs held, ground %s%s%s",
                    worn,
                    this.preTick - this.burstTick,
                    hold,
                    heldPongs.size(),
                    groundState,
                    this.exposed ? ", exposed" : "",
                    this.finishing ? ", handing back" : ""
                );
            }
        }
    }

    private void logTeleport(PlayerPositionLookS2CPacket packet) {
        this.teleports++;
        boolean grim = packet.teleportId() < 0;
        if (grim) {
            this.grimSetbacks++;
        }

        if (BepSettings.debug() && MeteorClient.mc.player != null) {
            String context = this.flightContext.get();
            if (context != null) {
                Set<PositionFlag> relatives = packet.relatives();
                Vec3d target = packet.change().position();
                double tx = relatives.contains(PositionFlag.X) ? MeteorClient.mc.player.getX() + target.x : target.x;
                double ty = relatives.contains(PositionFlag.Y) ? MeteorClient.mc.player.getY() + target.y : target.y;
                double tz = relatives.contains(PositionFlag.Z) ? MeteorClient.mc.player.getZ() + target.z : target.z;
                Vec3d back = MeteorClient.mc.player.getEntityPos().subtract(tx, ty, tz);
                Vec3d delta = packet.change().deltaMovement();
                String velocity = !relatives.contains(PositionFlag.DELTA_X)
                        && !relatives.contains(PositionFlag.DELTA_Y)
                        && !relatives.contains(PositionFlag.DELTA_Z)
                    ? (delta.lengthSquared() == 0.0 ? "zeroed" : String.format("set to %.2f b/t", delta.length()))
                    : "kept";
                this.owner
                    .warning(
                        "Server teleport #%d (%s): %.1f blocks behind the client (dx %.1f, dy %.1f, dz %.1f), velocity %s | %s | swap: %s | last ticks (gap ms/moves): %s | ping gap max %d ms",
                        new Object[]{
                            packet.teleportId(),
                            grim ? "Grim setback" : "vanilla: moved too quickly or wrongly",
                            back.length(),
                            back.x,
                            back.y,
                            back.z,
                            velocity,
                            context,
                            this.swapState(),
                            this.recentTicks(),
                            this.maxPingGapMs
                        }
                    );
            }
        }
    }

    private boolean engage() {
        if (!claimClearHold(this)) {
            return false;
        } else {
            this.engaged = true;
            instance = this;
            this.finishing = false;
            this.burstTick = this.preTick;
            this.outTick = -1;
            this.conflictDefer = this.postDefer = 0;
            this.settleYielded = false;
            this.lastProblem = null;
            this.lastDamage = -1;
            this.pairSeen = false;
            this.restoreOwedSince = -1;
            this.restoreOwedPlayer = null;
            return true;
        }
    }

    private boolean due() {
        return this.burstWanted || this.rocketBurstDue || this.preTick - this.burstTick >= this.intervalTicks.getAsInt();
    }

    private void serviceHold(ItemStack chest, int pair) {
        this.holdTicks++;
        if (this.holdTicks > this.maxHold) {
            this.maxHold = this.holdTicks;
        }

        if (this.outTick >= 0) {
            this.clearRttTicks = Math.min(this.preTick - this.outTick, 12);
        }

        this.outTick = -1;
        if (!this.clearHeld || !this.exposed && !this.due() || !this.burst(chest, pair, true)) {
            if (this.exposed) {
                if (++this.exposedTicks > 8) {
                    this.release("no legal burst while the server already had the clear");
                }
            } else if (this.holdTicks > this.intervalTicks.getAsInt() + 8) {
                this.release(this.clearHeld ? "no legal burst inside " + this.holdTicks + " ticks" : "the clear never reached the main thread");
            }
        }
    }

    private void finish(ItemStack chest, int pair) {
        if (!MeteorClient.mc.player.isOnGround() && MeteorClient.mc.player.isGliding()) {
            if (this.holdActive || this.exposed) {
                this.holdTicks++;
                if (this.clearHeld && this.burst(chest, pair, false)) {
                    this.disengage();
                } else {
                    if (this.exposed ? ++this.exposedTicks > 8 : this.holdTicks > this.intervalTicks.getAsInt() + 8) {
                        this.release("no legal burst to hand the glide back");
                        this.handBackGlider();
                    }
                }
            } else if (!ChestPieces.isGlider(chest) && (pair >= 0 || this.outTick >= 0 && this.pairSeen)) {
                if (this.outTick >= 0) {
                    if (this.preTick - this.outTick >= this.intervalTicks.getAsInt() + 24) {
                        this.restartUnansweredClear(chest, pair);
                    }
                } else {
                    if (this.burst(chest, pair, false)) {
                        this.disengage();
                    }
                }
            } else {
                this.disengage();
            }
        } else {
            if (this.holdActive || this.clearHeld) {
                this.release("the glide ended");
            }

            this.handBackGlider();
        }
    }

    private void restartUnansweredClear(ItemStack chest, int pair) {
        int waited = this.preTick - this.outTick;
        String why = this.swapOut.restartReason();
        if (why == null) {
            if (!this.stallNoted && BepSettings.debug()) {
                this.owner.info("Chest swap: no clear back %d ticks after a swap-out the server has not acknowledged - waiting for it.", new Object[]{waited});
            }

            this.stallNoted = true;
        } else if (this.burst(chest, pair, true)) {
            this.burstNow = false;
            if (BepSettings.debug()) {
                this.owner.warning("Chest swap: no clear back %d ticks after a swap-out (%s), restarting the glide anyway.", new Object[]{waited, why});
            }
        }
    }

    private boolean restoreGlider() {
        if (MeteorClient.mc.player != null && !gliderWorn()) {
            int pair = this.findPair(MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST));
            return pair < 0 || this.bracketedUse(pair, false);
        } else {
            return true;
        }
    }

    private void handBackGlider() {
        if (MeteorClient.mc.player != null && MeteorClient.mc.player.isOnGround()) {
            this.restoreOrOwe();
            this.disengage();
        } else {
            this.restoreGlider();
            if (MeteorClient.mc.player == null || gliderWorn() || !this.gliderRestorable()) {
                this.disengage();
            }
        }
    }

    private void restoreOrOwe() {
        if (!this.restoreGlider()) {
            this.restoreOwedSince = TickPacer.clientTick();
            this.restoreOwedPlayer = MeteorClient.mc.player;
        }
    }

    private void retryRestore() {
        if (this.engaged
            || MeteorClient.mc.player == null
            || MeteorClient.mc.player != this.restoreOwedPlayer
            || !MeteorClient.mc.player.isAlive()
            || TickPacer.clientTick() - this.restoreOwedSince > 80
            || this.restoreGlider()) {
            this.restoreOwedSince = -1;
            this.restoreOwedPlayer = null;
        }
    }

    private boolean gliderRestorable() {
        ItemStack chest = MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST);
        int pair = this.findPair(chest);
        return pair >= 0 && !ChestSwapReconciler.binding(chest) && !ChestSwapReconciler.binding(pairStack(pair));
    }

    private void disengage() {
        this.resetPending = false;
        this.detached = false;
        this.detachedSince = -1;
        this.detachedPlayer = null;
        this.engaged = false;
        if (instance == this) {
            instance = null;
        }

        this.finishing = false;
        this.holdsClears = false;
        this.holdActive = false;
        this.clearHeld = false;
        this.exposed = false;
        this.exposedTicks = 0;
        this.holdTicks = 0;
        this.outTick = -1;
        this.rocketBurstDue = false;
        this.groundClearTicks = 0;
        releaseClearHold(this);
    }

    private boolean burst(ItemStack chest, int pair, boolean swapOut) {
        if (MeteorClient.mc.getNetworkHandler() != null && !MeteorClient.mc.player.isOnGround() && this.preTick - this.burstTick >= 2) {
            boolean gliderOn = ChestPieces.isGlider(chest);
            if (!gliderOn && !ChestSwapReconciler.get().ready()) {
                return false;
            } else if (gliderOn || pair >= 0 && ChestSwapReconciler.canEquip(pairStack(pair))) {
                ItemStack glider = gliderOn ? chest : pairStack(pair);
                SwapManager swaps = SwapManager.getInstance();
                boolean conflictWait = swaps.isActionConflictTick() && this.conflictDefer < 2;
                boolean postWait = !this.finishing && !swaps.isActionConflictTick() && pongsHeld() && swaps.isPostPending() && this.postDefer < 2;
                boolean settleWait = !this.exposed && !this.finishing && !this.settleYielded && DeepSwapManager.getInstance().yieldSettle();
                if (!conflictWait && !postWait && !settleWait) {
                    if (!ChestPieces.usableGlider(glider)) {
                        this.problem("Chest swap: the elytra is one hit from breaking and the server will refuse the glide start - swap it out.");
                        this.release("the elytra cannot start a glide");
                        if (MeteorClient.mc.player.isGliding()) {
                            MeteorClient.mc.player.stopGliding();
                        }

                        this.restoreGlider();
                        if (gliderWorn() || !this.gliderRestorable()) {
                            this.disengage();
                        }

                        return false;
                    } else {
                        int used = gliderOn && (!swapOut || pair < 0 || !ChestSwapReconciler.get().ready() || !ChestSwapReconciler.canEquip(pairStack(pair)))
                            ? -1
                            : pair;
                        boolean borrowed = used >= 0 && used != 40 && !pairInHand(used);
                        if (borrowed && !swaps.canBorrow(this, used)) {
                            if (!gliderOn) {
                                return false;
                            }

                            used = -1;
                            borrowed = false;
                        }

                        this.conflictDefer = this.postDefer = 0;
                        this.settleYielded = false;
                        int held = this.holdTicks;
                        int batchPair = used;
                        swaps.glideBurst(true);

                        boolean var15;
                        try {
                            flushHeldPongs();
                            swaps.syncSelection();
                            if (!borrowed) {
                                return this.sendBatch(gliderOn, batchPair, swapOut, held);
                            }

                            boolean[] batched = new boolean[1];
                            if (!swaps.borrow(this, batchPair, () -> {
                                batched[0] = true;
                                return this.sendBatch(gliderOn, batchPair, swapOut, held);
                            })) {
                                if (!batched[0]) {
                                    this.problem("Chest swap: the pair's hotbar slot could not be lent to the server; the glide restart waits for it.");
                                    this.exposeHeldClear();
                                }

                                return false;
                            }

                            var15 = true;
                        } finally {
                            swaps.glideBurst(false);
                        }

                        return var15;
                    }
                } else {
                    if (conflictWait) {
                        this.conflictDefer++;
                    }

                    if (postWait) {
                        this.postDefer++;
                    }

                    if (settleWait) {
                        this.settleYielded = true;
                    }

                    return false;
                }
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    private boolean sendBatch(boolean gliderOn, int pair, boolean swapOut, int held) {
        if (!gliderOn && !this.usePair(pair, false)) {
            this.problem("Chest swap: the elytra could not be equipped; the glide restart waits for it.");
            this.exposeHeldClear();
            return false;
        } else if (!sendConfirmed(new ClientCommandC2SPacket(MeteorClient.mc.player, Mode.START_FALL_FLYING))) {
            this.problem("Chest swap: another module cancelled the glide start; the elytra stays on and the restart is retried.");
            this.exposeHeldClear();
            return false;
        } else {
            this.holdActive = false;
            this.clearHeld = false;
            this.exposed = false;
            this.exposedTicks = 0;
            this.holdTicks = 0;
            startAwaitsMove = true;
            jumpPulse.press(MeteorClient.mc.player);
            this.burstNow = true;
            this.burstTick = this.preTick;
            this.bursts++;
            this.rocketBurstDue = false;
            if (BepSettings.debug() && held > this.intervalTicks.getAsInt()) {
                this.owner.info("Chest swap: held the clear %d ticks before the burst.", new Object[]{held});
            }

            this.outTick = -1;
            if (swapOut && pair >= 0 && ChestPieces.isChestArmor(pairStack(pair)) && this.usePair(pair, true)) {
                this.outTick = this.preTick;
            }

            return true;
        }
    }

    private void release(String why) {
        this.released++;
        if (BepSettings.debug()) {
            this.owner.warning("Chest swap: let a glide clear go - %s.", new Object[]{why});
        }

        this.holdActive = false;
        this.holdTicks = 0;
        this.exposed = false;
        this.exposedTicks = 0;
        this.rocketBurstDue = false;
        flushHeldPongs();
        if (this.clearHeld) {
            this.clearHeld = false;
            if (MeteorClient.mc.player != null && MeteorClient.mc.player.isGliding()) {
                MeteorClient.mc.player.stopGliding();
            }
        }

        this.outTick = -1;
    }

    private void watchDurability() {
        ItemStack elytra = gliderStack();
        if (elytra.isEmpty()) {
            this.lastDamage = -1;
        } else {
            int damage = elytra.getDamage();
            if (this.lastDamage >= 0 && damage > this.lastDamage) {
                this.lostDurability = this.lostDurability + (damage - this.lastDamage);
                if (BepSettings.debug()) {
                    this.owner
                        .warning(
                            "Chest swap: the elytra lost %d durability (%d/%d left) - %d ticks after the last burst, %s.",
                            new Object[]{
                                damage - this.lastDamage,
                                elytra.getMaxDamage() - damage,
                                elytra.getMaxDamage(),
                                this.preTick - this.burstTick,
                                this.outTick >= 0
                                    ? "a swap-out unanswered for " + (this.preTick - this.outTick) + " ticks"
                                    : (this.holdActive ? "a clear held " + this.holdTicks + " ticks" : "no swap in flight")
                            }
                        );
                }
            }

            this.lastDamage = damage;
        }
    }

    private boolean groundClear() {
        double vy = MeteorClient.mc.player.getVelocity().y;
        double travel = vy < 0.0 ? -vy * (this.clearRttTicks + 4) : vy * (this.clearRttTicks / 2 + 2);
        double need = 6.0 + travel;
        boolean arming = !this.engaged || this.finishing;
        if (arming) {
            need += 2.0;
        }

        boolean clear = airBelow(need);
        this.groundObserved = true;
        this.groundWasClear = clear;
        this.groundNeeded = need;
        if (this.engaged) {
            if (!clear && !this.finishing) {
                this.groundHandBacks++;
                if (BepSettings.debug()) {
                    this.owner.info("Chest swap: ground within the server's reach (%.1f blocks of air needed) - handing the glide back.", new Object[]{need});
                }
            }

            return clear;
        } else {
            this.groundClearTicks = clear ? this.groundClearTicks + 1 : 0;
            if (this.groundClearTicks >= 10) {
                this.groundNoted = false;
                return true;
            } else {
                if (!clear && !this.groundNoted) {
                    this.groundNoted = true;
                    if (BepSettings.debug()) {
                        this.owner
                            .info("Chest swap: %.1f blocks of air below needed before the first swap - gliding on the elytra until then.", new Object[]{need});
                    }
                }

                return false;
            }
        }
    }

    private static boolean airBelow(double depth) {
        return MeteorClient.mc.world != null
            && MeteorClient.mc.world.isBlockSpaceEmpty(MeteorClient.mc.player, MeteorClient.mc.player.getBoundingBox().stretch(0.0, -depth, 0.0));
    }

    private void problem(String message) {
        if (!message.equals(this.lastProblem)) {
            this.lastProblem = message;
            this.owner.warning(message, new Object[0]);
        }
    }

    public static boolean claimClearHold(Object holder) {
        return clearHolder.compareAndSet(null, holder) || clearHolder.get() == holder;
    }

    public static void releaseClearHold(Object holder) {
        if (clearHolder.get() == holder) {
            flushHeldPongs();
            clearHolder.compareAndSet(holder, null);
        }
    }

    public static boolean ownsClearHold(Object holder) {
        return clearHolder.get() == holder;
    }

    public static boolean holdPongsFor(Object owner, long ms) {
        if (!claimClearHold(owner)) {
            return false;
        } else {
            genericHoldUntil = System.currentTimeMillis() + ms;
            return true;
        }
    }

    public static void releasePongs(Object owner) {
        if (clearHolder.get() == owner) {
            genericHoldUntil = 0L;
            releaseClearHold(owner);
        }
    }

    public static boolean genericHoldPong(int id) {
        if (genericHoldUntil == 0L) {
            return false;
        } else {
            Object h = clearHolder.get();
            if (h == null) {
                genericHoldUntil = 0L;
                return false;
            } else if (System.currentTimeMillis() < genericHoldUntil) {
                return keepPong(h, id);
            } else {
                genericHoldUntil = 0L;
                flushHeldPongs();
                clearHolder.compareAndSet(h, null);
                return false;
            }
        }
    }

    public static boolean keepPong(Object holder, int id) {
        if (clearHolder.get() != holder) {
            return false;
        } else {
            heldPongs.addLast(id);
            return true;
        }
    }

    public static void flushHeldPongs() {
        if (!heldPongs.isEmpty()) {
            if (MeteorClient.mc.getNetworkHandler() == null) {
                heldPongs.clear();
            } else {
                while (!heldPongs.isEmpty()) {
                    int id = heldPongs.pollFirst();
                    MeteorClient.mc.getNetworkHandler().sendPacket(new CommonPongC2SPacket(id));
                    answeredPongs.record(id);
                }
            }
        }
    }

    public static void onPongSent(int id) {
        flushHeldPongs();
        answeredPongs.record(id);
    }

    public static boolean wasPongSent(int id) {
        return answeredPongs.contains(id);
    }

    public static boolean onPingMainThread(int id) {
        ChestSwapGlide swap = instance;
        return swap != null && swap.holdPong(id);
    }

    private boolean holdPong(int id) {
        if (!this.holdActive) {
            return false;
        } else {
            int from = this.holdPingId;
            if (from != Integer.MIN_VALUE && this.keptFromPingId != from) {
                if (id != from) {
                    return false;
                }

                this.keptFromPingId = from;
            }

            return keepPong(this, id);
        }
    }

    public static void beforeTeleportApplied(PlayerPositionLookS2CPacket packet) {
        for (ChestSwapGlide watcher : watchers) {
            if (watcher.owner.isActive()) {
                watcher.logTeleport(packet);
            }
        }

        ChestSwapGlide swap = instance;
        if (swap != null) {
            swap.onTeleport(packet.teleportId() < 0);
        }
    }

    private void onTeleport(boolean grimSetback) {
        if (grimSetback) {
            this.swapOut.setback();
        }

        flushHeldPongs();
        if (this.exposeHeldClear() && BepSettings.debug()) {
            this.owner.info("Chest swap: a teleport let the held clear through - restarting the glide.", new Object[0]);
        }
    }

    private boolean exposeHeldClear() {
        if (this.clearHeld && !this.exposed) {
            this.exposures++;
            this.holdActive = false;
            this.outTick = -1;
            this.exposed = true;
            this.exposedTicks = 0;
            return true;
        } else {
            return false;
        }
    }

    public static boolean onGlideClearApplied() {
        ChestSwapGlide swap = instance;
        if (swap != null && swap.holdActive) {
            swap.clearHeld = true;
            if (!swap.exposed && swap.holdPingId != Integer.MIN_VALUE && wasPongSent(swap.holdPingId)) {
                swap.exposures++;
                swap.exposed = true;
                swap.exposedTicks = 0;
                if (BepSettings.debug()) {
                    swap.owner.info("Chest swap: the server's clear arrived behind its own pong - restarting the glide.", new Object[0]);
                }
            }

            return true;
        } else {
            return false;
        }
    }

    public static boolean pongsHeld() {
        return !heldPongs.isEmpty();
    }

    private static void onUseItem(InteractItemEvent event) {
        ChestSwapGlide swap = instance;
        if (swap != null && swap.engaged && MeteorClient.mc.player != null) {
            if (MeteorClient.mc.player.getStackInHand(event.hand).getMaxUseTime(MeteorClient.mc.player) > 0) {
                heldUseTick = TickPacer.clientTick();
                event.toReturn = ActionResult.CONSUME;
            }
        }
    }

    static boolean heldUse(boolean usingItem, int clientTick, int refusedTick) {
        int since = clientTick - refusedTick;
        return usingItem || since >= 0 && since <= 6;
    }

    public static boolean holdsGlideClear() {
        ChestSwapGlide swap = instance;
        return swap != null && swap.holdActive;
    }

    public static boolean ownsChestSlot() {
        ChestSwapGlide swap = instance;
        return swap != null && swap.engaged;
    }

    public static boolean ownsSwapPair() {
        ChestSwapGlide swap = instance;
        return swap != null && swap.engaged && MeteorClient.mc.player != null
            ? swap.pairSeen || swap.findPair(MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST)) >= 0
            : false;
    }

    public static int reservedPairSlot() {
        ChestSwapGlide engaged = instance;
        if (engaged != null) {
            return engaged.heldPairSlot();
        } else {
            for (ChestSwapGlide swap : watchers) {
                int slot = swap.heldPairSlot();
                if (slot >= 0) {
                    return slot;
                }
            }

            return -1;
        }
    }

    private int heldPairSlot() {
        if (MeteorClient.mc.player != null && (this.engaged || this.owner.isActive()) && PlayerInventory.isValidHotbarIndex(this.pairSlot)) {
            ItemStack stack = pairStack(this.pairSlot);
            return !ChestPieces.isGlider(stack) && !ChestPieces.isChestArmor(stack) ? -1 : this.pairSlot;
        } else {
            return -1;
        }
    }

    private static boolean sendConfirmed(Packet<?> packet) {
        awaitedDispatch = packet;
        dispatched = false;

        try {
            MeteorClient.mc.getNetworkHandler().sendPacket(packet);
        } finally {
            awaitedDispatch = null;
        }

        return dispatched;
    }

    public static Boolean jumpKeyOverride() {
        if (readingRawJump) {
            return null;
        } else if (jumpPulse.isDown(MeteorClient.mc.player)) {
            return Boolean.TRUE;
        } else {
            ChestSwapGlide swap = instance;
            if (swap == null) {
                return null;
            } else {
                return swap.engaged ? Boolean.FALSE : null;
            }
        }
    }

    public static boolean startOwesJump() {
        return startAwaitsMove || jumpPulse.isDown(MeteorClient.mc.player);
    }

    public static boolean rawJumpDown() {
        readingRawJump = true;

        boolean var0;
        try {
            var0 = MeteorClient.mc.options.jumpKey.isPressed();
        } finally {
            readingRawJump = false;
        }

        return var0;
    }

    public void onPacketReceive(Receive event) {
        if (event.packet instanceof CommonPingS2CPacket ping) {
            this.lastPingId = ping.getParameter();
            long now = System.nanoTime();
            if (this.lastPingNanos != 0L) {
                long gapMs = (now - this.lastPingNanos) / 1000000L;
                if (gapMs > this.maxPingGapMs) {
                    this.maxPingGapMs = gapMs;
                }
            }

            this.lastPingNanos = now;
        } else if (!(event.packet instanceof EntityTrackerUpdateS2CPacket data)) {
            if (event.packet instanceof PlayerActionResponseS2CPacket ack) {
                this.swapOut.ack(ack.sequence());
            }
        } else if (this.holdsClears
            && MeteorClient.mc.player != null
            && data.id() == MeteorClient.mc.player.getId()
            && MeteorClient.mc.player.isGliding()) {
            int flagsId = EntitySyncedDataAccessor.bephax$sharedFlags().id();

            for (SerializedEntry<?> value : data.trackedValues()) {
                if (value.id() == flagsId && value.value() instanceof Byte flags && (flags & 128) == 0) {
                    if (!this.holdActive) {
                        this.holdPingId = this.lastPingId;
                    }

                    this.holdActive = true;
                    if (!this.holdsClears) {
                        this.holdActive = false;
                    }
                    break;
                }
            }
        }
    }

    private boolean sendSwap(Hand hand, boolean out) {
        int sequence = ChestSwapReconciler.get().swap(hand, message -> this.owner.warning(message, new Object[0]), () -> {
            this.refused++;
            if (out) {
                this.outTick = -1;
            }
        });
        if (sequence < 0) {
            return false;
        } else {
            if (out) {
                this.lastOutTick = this.preTick;
                this.swapOut.open(sequence);
                this.stallNoted = false;
            }

            return true;
        }
    }

    private boolean usePair(int pair, boolean out) {
        if (pair == 40) {
            return this.sendSwap(Hand.OFF_HAND, out);
        } else {
            return pairInHand(pair)
                ? this.sendSwap(Hand.MAIN_HAND, out)
                : PlayerInventory.isValidHotbarIndex(pair)
                    && ChestSwapReconciler.get().ready()
                    && ChestSwapReconciler.canEquip(pairStack(pair))
                    && SwapManager.getInstance().borrow(this, pair, () -> this.sendSwap(Hand.MAIN_HAND, out));
        }
    }

    private boolean bracketedUse(int pair, boolean out) {
        SwapManager swaps = SwapManager.getInstance();
        swaps.glideBurst(true);

        boolean var4;
        try {
            swaps.syncSelection();
            var4 = this.usePair(pair, out);
        } finally {
            swaps.glideBurst(false);
        }

        return var4;
    }

    private static boolean pairInHand(int pair) {
        return pair == ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot()
            && ChestSwapReconciler.handUsable(Hand.MAIN_HAND);
    }

    private static ItemStack pairStack(int pair) {
        return MeteorClient.mc.player.getInventory().getStack(pair);
    }

    private int findPair(ItemStack chest) {
        boolean gliderOn = ChestPieces.isGlider(chest);
        if (!gliderOn && !ChestPieces.isChestArmor(chest)) {
            return -1;
        } else {
            Predicate<ItemStack> other = gliderOn ? stack -> ChestPieces.isChestArmor(stack) && ChestPieces.wearable(stack) : ChestPieces::isChestGlider;
            PlayerInventory inventory = MeteorClient.mc.player.getInventory();
            if (other.test(MeteorClient.mc.player.getOffHandStack())) {
                return 40;
            } else {
                int selected = inventory.getSelectedSlot();
                if (other.test(inventory.getStack(selected))) {
                    return selected;
                } else if (PlayerInventory.isValidHotbarIndex(this.pairSlot) && other.test(inventory.getStack(this.pairSlot))) {
                    return this.pairSlot;
                } else {
                    DeepSwapManager deep = DeepSwapManager.getInstance();
                    return ChestPieces.bestPiece(!gliderOn, 0, 9, slot -> deep.isReservedByOther(null, slot));
                }
            }
        }
    }

    static final class JumpPulse {
        private boolean beforeInput;
        private Object player;

        JumpPulse() {
        }

        void beginTick() {
            this.beforeInput = true;
            this.player = null;
        }

        void press(Object player) {
            this.player = player;
        }

        boolean isDown(Object player) {
            return this.beforeInput && player != null && this.player == player;
        }

        void endTick() {
            this.beforeInput = false;
            this.player = null;
        }
    }

    static final class PongHistory {
        private final int[] ids = new int[256];
        private int size;
        private int next;

        PongHistory() {
        }

        void record(int id) {
            this.ids[this.next] = id;
            this.next = (this.next + 1) % this.ids.length;
            this.size = Math.min(this.size + 1, this.ids.length);
        }

        boolean contains(int id) {
            for (int i = 0; i < this.size; i++) {
                if (this.ids[i] == id) {
                    return true;
                }
            }

            return false;
        }

        void clear() {
            this.size = this.next = 0;
        }
    }

    static final class SwapOutWatch {
        static final int STORM_SETBACKS = 3;
        private int sequence = -1;
        private boolean acked;
        private int setbacks;

        SwapOutWatch() {
        }

        synchronized void open(int sequence) {
            this.sequence = sequence;
            this.acked = false;
            this.setbacks = 0;
        }

        synchronized void ack(int ackSequence) {
            if (this.sequence >= 0 && ackSequence >= this.sequence) {
                this.acked = true;
            }
        }

        synchronized void setback() {
            if (this.sequence >= 0) {
                this.setbacks++;
            }
        }

        synchronized String restartReason() {
            if (this.acked) {
                return "the server acknowledged it";
            } else {
                return this.setbacks >= 3 ? this.setbacks + " Grim setbacks since" : null;
            }
        }

        synchronized String describe() {
            return this.sequence < 0
                ? ""
                : (this.acked ? ", acknowledged" : ", not acknowledged") + (this.setbacks > 0 ? ", " + this.setbacks + " Grim setbacks" : "");
        }
    }

    private static final class TickHooks {
        private TickHooks() {
        }

        @EventHandler(
            priority = 200
        )
        private void onPre(Pre event) {
            ChestSwapGlide.jumpPulse.beginTick();
        }

        @EventHandler(
            priority = -200
        )
        private void onPreLate(Pre event) {
            for (ChestSwapGlide swap : ChestSwapGlide.watchers) {
                if (!swap.owner.isActive() && !swap.engaged) {
                    swap.pairSlot = -1;
                    swap.flightNote = null;
                }

                if (swap.resetPending) {
                    swap.reset();
                } else if (swap.detached) {
                    swap.handBackDetached();
                } else if (swap.restoreOwedSince >= 0) {
                    swap.retryRestore();
                }
            }
        }

        @EventHandler(
            priority = -200
        )
        private void onPost(Post event) {
            ChestSwapGlide.jumpPulse.endTick();
            ChestSwapGlide.startAwaitsMove = false;
        }

        @EventHandler
        private void onInteractItem(InteractItemEvent event) {
            ChestSwapGlide.onUseItem(event);
        }

        @EventHandler(
            priority = -200
        )
        private void onSend(Sent event) {
            if (MeteorClient.mc.getNetworkHandler() != null && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
                if (event.packet == ChestSwapGlide.awaitedDispatch) {
                    ChestSwapGlide.dispatched = true;
                }

                if (event.packet instanceof PlayerMoveC2SPacket) {
                    ChestSwapGlide.startAwaitsMove = false;
                }

                if (event.packet instanceof CommonPongC2SPacket pong) {
                    ChestSwapGlide.answeredPongs.record(pong.getParameter());
                }
            }
        }

        @EventHandler
        private void onReceive(Receive event) {
            for (ChestSwapGlide swap : ChestSwapGlide.watchers) {
                if (!swap.owner.isActive() && (swap.resetPending || swap.detached)) {
                    swap.onPacketReceive(event);
                }
            }
        }

        @EventHandler(
            priority = 200
        )
        private void onGameLeft(GameLeftEvent event) {
            ChestSwapGlide.jumpPulse.endTick();
            ChestSwapGlide.startAwaitsMove = false;
            ChestSwapGlide.heldUseTick = -1073741824;

            for (ChestSwapGlide swap : ChestSwapGlide.watchers) {
                swap.disengage();
                swap.pairSlot = -1;
                swap.flightNote = null;
                swap.restoreOwedSince = -1;
                swap.restoreOwedPlayer = null;
            }

            ChestSwapGlide.answeredPongs.clear();
        }
    }
}
