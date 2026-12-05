package bep.hax.util;

import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.screen.sync.ItemStackHash;
import net.minecraft.util.Hand;
import net.minecraft.util.ActionResult;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.item.ItemStack;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.s2c.play.PlayerActionResponseS2CPacket;
import net.minecraft.client.network.PendingUpdateManager;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.EnchantmentEffectComponentTypes;
import net.minecraft.network.packet.s2c.play.SetCursorItemS2CPacket;
import net.minecraft.network.packet.s2c.play.SetPlayerInventoryS2CPacket;
import net.minecraft.util.ActionResult.Success;

public final class ChestSwapReconciler {
    private static ChestSwapReconciler instance;
    private static final int CHEST = 38;
    private static final int RESYNC_COOLDOWN = 40;
    static final int ACK_TIMEOUT = 40;
    private final ChestSwapReconciler.Ledger<ItemStack> ledger = new ChestSwapReconciler.Ledger<>();
    private final ArrayDeque<Packet<?>> replies = new ArrayDeque<>();
    private final ArrayDeque<Runnable> refusals = new ArrayDeque<>();
    private Object player;
    private Object world;
    private Object connection;
    private Consumer<String> warning = LogUtil::warn;
    private boolean warned;
    private int ambiguousSince = -1;
    private boolean respawning;
    private int resyncTick = -40;
    private volatile Packet<?> awaitedDispatch;
    private boolean dispatched;

    private ChestSwapReconciler() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static ChestSwapReconciler get() {
        if (instance == null) {
            instance = new ChestSwapReconciler();
        }

        return instance;
    }

    public synchronized boolean ready() {
        return !this.respawning && !this.stale() && this.ledger.canPredict(TickPacer.clientTick());
    }

    public static boolean handUsable(Hand hand) {
        if (MeteorClient.mc.player == null) {
            return false;
        } else if (hand == Hand.OFF_HAND) {
            return true;
        } else {
            int server = SwapManager.getInstance().getServerSlot();
            return server < 0 || server == ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot();
        }
    }

    public static boolean binding(ItemStack stack) {
        return MeteorClient.mc.player != null && !MeteorClient.mc.player.isCreative() && EnchantmentHelper.hasAnyEnchantmentsWith(stack, EnchantmentEffectComponentTypes.PREVENT_ARMOR_CHANGE);
    }

    public static boolean canSwap(Hand hand) {
        return handUsable(hand) && canEquip(MeteorClient.mc.player.getStackInHand(hand));
    }

    public static boolean canEquip(ItemStack held) {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.world != null
            && MeteorClient.mc.getNetworkHandler() != null
            && MeteorClient.mc.player.isAlive()
            && !MeteorClient.mc.player.isSpectator()
            && !MeteorClient.mc.player.isUsingItem()) {
            ItemStack chest = MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST);
            EquippableComponent equipment = (EquippableComponent)held.get(DataComponentTypes.EQUIPPABLE);
            return equipment != null
                && equipment.swappable()
                && equipment.slot() == EquipmentSlot.CHEST
                && MeteorClient.mc.player.canUseSlot(EquipmentSlot.CHEST)
                && equipment.allows(MeteorClient.mc.player.getType())
                && !held.isEmpty()
                && held.getCount() == 1
                && !held.contains(DataComponentTypes.CONSUMABLE)
                && !MeteorClient.mc.player.getItemCooldownManager().isCoolingDown(held)
                && !binding(chest)
                && !binding(held)
                && !ItemStack.areItemsAndComponentsEqual(held, chest);
        } else {
            return false;
        }
    }

    public synchronized int swap(Hand hand, Consumer<String> warning) {
        return this.swap(hand, warning, () -> {});
    }

    public synchronized int swap(Hand hand, Consumer<String> warning, Runnable refused) {
        if (this.ready() && canSwap(hand)) {
            int slot = hand == Hand.OFF_HAND ? 40 : ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot();
            ItemStack beforeChest = MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST).copy();
            ItemStack beforeHand = MeteorClient.mc.player.getInventory().getStack(slot).copy();
            if (!this.ledger.matchesPrediction(slot, beforeChest, beforeHand, ItemStack::areEqual)) {
                return -1;
            } else {
                ItemStack stack = MeteorClient.mc.player.getStackInHand(hand);
                RotationUtils rotation = RotationUtils.getInstance();
                if (!rotation.prepareItemUse()) {
                    return -1;
                } else {
                    try {
                        PendingUpdateManager prediction = MeteorClient.mc.world.getPendingUpdateManager().incrementSequence();

                        byte var22;
                        label184: {
                            int var24;
                            int var14;
                            label185: {
                                try {
                                    int sequence = prediction.getSequence();
                                    if (!this.dispatch(new PlayerInteractItemC2SPacket(hand, sequence, rotation.getSentYaw(), rotation.getSentPitch()))) {
                                        var22 = -1;
                                        break label184;
                                    }

                                    this.warning = warning;
                                    this.player = MeteorClient.mc.player;
                                    this.world = MeteorClient.mc.world;
                                    this.connection = MeteorClient.mc.getNetworkHandler().getConnection();
                                    ActionResult result = stack.use(MeteorClient.mc.world, MeteorClient.mc.player, hand);
                                    if (result instanceof Success success && success.getNewHandStack() != null) {
                                        MeteorClient.mc.player.setStackInHand(hand, success.getNewHandStack());
                                    }

                                    ItemStack afterChest = MeteorClient.mc.player.getEquippedStack(EquipmentSlot.CHEST).copy();
                                    ItemStack afterHand = MeteorClient.mc.player.getInventory().getStack(slot).copy();
                                    this.ledger.predict(sequence, TickPacer.clientTick(), slot, beforeChest, beforeHand, afterChest, afterHand);
                                    if (ItemStack.areEqual(beforeHand, afterHand) && !ItemStack.areEqual(beforeChest, afterChest)) {
                                        this.ledger.noEchoExpected();
                                    }

                                    this.refusals.addLast(refused);
                                    if (result.isAccepted() && ItemStack.areEqual(beforeHand, afterChest)) {
                                        var24 = sequence;
                                        break label185;
                                    }

                                    warning.accept("Chest swap: the item did not equip locally; waiting for the server inventory before retrying.");
                                    var14 = -1;
                                } catch (Throwable var20) {
                                    if (prediction != null) {
                                        try {
                                            prediction.close();
                                        } catch (Throwable var19) {
                                            var20.addSuppressed(var19);
                                        }
                                    }

                                    throw var20;
                                }

                                if (prediction != null) {
                                    prediction.close();
                                }

                                return var14;
                            }

                            if (prediction != null) {
                                prediction.close();
                            }

                            return var24;
                        }

                        if (prediction != null) {
                            prediction.close();
                        }

                        return var22;
                    } finally {
                        rotation.finishItemUse();
                    }
                }
            }
        } else {
            return -1;
        }
    }

    private boolean dispatch(Packet<?> packet) {
        this.awaitedDispatch = packet;
        this.dispatched = false;

        try {
            MeteorClient.mc.getNetworkHandler().sendPacket(packet);
        } finally {
            this.awaitedDispatch = null;
        }

        return this.dispatched;
    }

    @EventHandler(
        priority = 200
    )
    private void onSent(Sent event) {
        if (event.packet == this.awaitedDispatch) {
            this.dispatched = true;
        }
    }

    @EventHandler(
        priority = -200
    )
    private synchronized void onReceive(Receive event) {
        if (!event.isCancelled() && this.ledger.pending() && event.connection == this.connection) {
            if (event.packet instanceof PlayerRespawnS2CPacket) {
                this.respawning = true;
            } else if (!this.respawning) {
                if (event.packet instanceof PlayerActionResponseS2CPacket) {
                    this.replies.addLast(event.packet);
                } else if (playerInventory(event.packet)) {
                    this.replies.addLast(event.packet);
                    event.cancel();
                } else if (event.packet instanceof InventoryS2CPacket || event.packet instanceof ScreenHandlerSlotUpdateS2CPacket) {
                    this.ledger.changed();
                }
            }
        }
    }

    static boolean playerInventory(Packet<?> packet) {
        return packet instanceof InventoryS2CPacket sync && sync.syncId() == 0
            || packet instanceof ScreenHandlerSlotUpdateS2CPacket slot && slot.getSyncId() == 0
            || packet instanceof SetPlayerInventoryS2CPacket
            || packet instanceof SetCursorItemS2CPacket;
    }

    static int inventorySlot(int menuSlot) {
        if (menuSlot >= 5 && menuSlot < 9) {
            return 39 - (menuSlot - 5);
        } else if (menuSlot >= 9 && menuSlot < 36) {
            return menuSlot;
        } else if (menuSlot >= 36 && menuSlot < 45) {
            return menuSlot - 36;
        } else {
            return menuSlot == 45 ? 40 : -1;
        }
    }

    @EventHandler(
        priority = 200
    )
    private void onTick(Pre event) {
        this.settle();
    }

    private synchronized void settle() {
        if (this.stale()) {
            this.clear();
        } else if (!this.respawning && this.ledger.pending()) {
            while (!this.replies.isEmpty()) {
                Packet<?> packet = this.replies.removeFirst();
                if (packet instanceof PlayerActionResponseS2CPacket ack) {
                    this.ledger.acknowledge(ack.sequence());
                } else if (packet instanceof InventoryS2CPacket sync) {
                    sync.apply(MeteorClient.mc.getNetworkHandler());
                    this.ledger.fullSync();
                } else if (packet instanceof ScreenHandlerSlotUpdateS2CPacket slot) {
                    slot.apply(MeteorClient.mc.getNetworkHandler());
                    this.ledger.authoritative(inventorySlot(slot.getSlot()));
                } else if (packet instanceof SetPlayerInventoryS2CPacket slot) {
                    slot.apply(MeteorClient.mc.getNetworkHandler());
                    this.ledger.authoritative(slot.slot());
                } else if (packet instanceof SetCursorItemS2CPacket cursor) {
                    cursor.apply(MeteorClient.mc.getNetworkHandler());
                }
            }

            this.ledger.expire(TickPacer.clientTick(), 40);
            Map<Integer, ItemStack> restore = this.ledger.settle(MeteorClient.mc.player.getInventory()::getStack, ItemStack::areEqual);
            if (restore != null) {
                restore.forEach((slotx, stack) -> MeteorClient.mc.player.getInventory().setStack(slotx, stack.copy()));
                if (this.ledger.refused()) {
                    this.refusals.forEach(Runnable::run);
                }

                this.refusals.clear();
                this.warned = false;
                this.ambiguousSince = -1;
            } else if (this.ledger.needsSync()) {
                int now = TickPacer.clientTick();
                if (this.ambiguousSince < 0) {
                    this.ambiguousSince = now;
                }

                if (!this.warned && (BepSettings.debug() || ambiguityStuck(now, this.ambiguousSince, this.resyncTick))) {
                    this.warned = true;
                    this.warning.accept("Chest swap: the equipment view is ambiguous; asking the server for the inventory before automatic swaps resume.");
                }

                this.requestSync();
            }
        }
    }

    static boolean ambiguityStuck(int now, int since, int resyncTick) {
        return now - since >= 80 || resyncTick >= since && now - resyncTick >= 40;
    }

    private void requestSync() {
        int now = TickPacer.clientTick();
        if (now - this.resyncTick >= 40 && MeteorClient.mc.getNetworkHandler() != null) {
            ScreenHandler menu = MeteorClient.mc.player.playerScreenHandler;
            if (MeteorClient.mc.player.currentScreenHandler == menu && menu.getCursorStack().isEmpty() && DeepSwapManager.getInstance().reserveInventoryClick(true)
                )
             {
                this.resyncTick = now;
                MeteorClient.mc
                    .getNetworkHandler()
                    .sendPacket(
                        new ClickSlotC2SPacket(
                            menu.syncId,
                            menu.getRevision() - 1,
                            (short)-999,
                            (byte)0,
                            SlotActionType.PICKUP,
                            Int2ObjectMaps.emptyMap(),
                            ItemStackHash.EMPTY
                        )
                    );
            }
        }
    }

    private boolean stale() {
        return this.player != null
            && (
                this.player != MeteorClient.mc.player
                    || this.world != MeteorClient.mc.world
                    || MeteorClient.mc.player == null
                    || !MeteorClient.mc.player.isAlive()
                    || MeteorClient.mc.getNetworkHandler() == null
                    || this.connection != MeteorClient.mc.getNetworkHandler().getConnection()
            );
    }

    @EventHandler
    private synchronized void onGameLeft(GameLeftEvent event) {
        this.clear();
    }

    private void clear() {
        if (!this.respawning
            && MeteorClient.mc.player == this.player
            && MeteorClient.mc.world == this.world
            && MeteorClient.mc.getNetworkHandler() != null
            && MeteorClient.mc.getNetworkHandler().getConnection() == this.connection) {
            for (Packet<?> packet : this.replies) {
                if (packet instanceof InventoryS2CPacket sync) {
                    sync.apply(MeteorClient.mc.getNetworkHandler());
                } else if (packet instanceof ScreenHandlerSlotUpdateS2CPacket slot) {
                    slot.apply(MeteorClient.mc.getNetworkHandler());
                } else if (packet instanceof SetPlayerInventoryS2CPacket slot) {
                    slot.apply(MeteorClient.mc.getNetworkHandler());
                } else if (packet instanceof SetCursorItemS2CPacket cursor) {
                    cursor.apply(MeteorClient.mc.getNetworkHandler());
                }
            }
        }

        this.ledger.clear();
        this.replies.clear();
        this.refusals.clear();
        this.player = this.world = this.connection = null;
        this.warned = false;
        this.ambiguousSince = -1;
        this.respawning = false;
        this.resyncTick = -40;
        this.warning = LogUtil::warn;
    }

    static final class Ledger<T> {
        private final Map<Integer, T> before = new LinkedHashMap<>();
        private final Map<Integer, T> predicted = new LinkedHashMap<>();
        private final Set<Integer> authoritative = new HashSet<>();
        private int tick;
        private int sequence;
        private int acknowledged = -1;
        private boolean fullSync;
        private boolean changed;
        private boolean needsSync;
        private boolean expired;
        private boolean syncedSinceExpiry;
        private boolean echoExpected = true;
        private boolean refused;

        Ledger() {
        }

        boolean pending() {
            return !this.before.isEmpty();
        }

        boolean needsSync() {
            return this.needsSync;
        }

        boolean refused() {
            return this.refused;
        }

        boolean canPredict(int tick) {
            return !this.pending() || this.tick == tick && !this.fullSync && !this.changed && !this.needsSync;
        }

        boolean matchesPrediction(int slot, T chest, T hand, BiPredicate<T, T> same) {
            if ((!this.predicted.containsKey(38) || same.test(this.predicted.get(38), chest))
                && (!this.predicted.containsKey(slot) || same.test(this.predicted.get(slot), hand))) {
                return true;
            } else {
                this.changed = true;
                this.needsSync = true;
                return false;
            }
        }

        void predict(int sequence, int tick, int slot, T beforeChest, T beforeHand, T afterChest, T afterHand) {
            if (!this.canPredict(tick)) {
                throw new IllegalStateException("Unresolved equipment batch");
            } else {
                this.tick = tick;
                this.sequence = sequence;
                this.before.putIfAbsent(38, beforeChest);
                this.before.putIfAbsent(slot, beforeHand);
                this.predicted.put(38, afterChest);
                this.predicted.put(slot, afterHand);
            }
        }

        void acknowledge(int sequence) {
            this.acknowledged = Math.max(this.acknowledged, sequence);
        }

        void fullSync() {
            this.fullSync = this.echoExpected || this.acknowledged >= this.sequence || this.expired;
            if (this.expired) {
                this.syncedSinceExpiry = true;
            }
        }

        void expire(int now, int timeout) {
            if (this.pending() && this.acknowledged < this.sequence && now - this.tick >= timeout) {
                this.expired = true;
                this.needsSync = true;
            }
        }

        void changed() {
            this.changed = true;
        }

        void authoritative(int slot) {
            if (this.before.containsKey(slot)) {
                this.authoritative.add(slot);
            }
        }

        void noEchoExpected() {
            this.echoExpected = false;
        }

        Map<Integer, T> settle(IntFunction<T> current, BiPredicate<T, T> same) {
            if (!this.pending()) {
                return null;
            } else if (this.acknowledged < this.sequence) {
                if (!this.syncedSinceExpiry) {
                    return null;
                } else {
                    boolean applied = this.predicted
                        .entrySet()
                        .stream()
                        .allMatch(slotx -> same.test(current.apply((Integer)slotx.getKey()), (T)slotx.getValue()));
                    this.clear();
                    this.refused = !applied;
                    return Map.of();
                }
            } else if (!this.fullSync && (this.echoExpected || this.changed)) {
                if (this.changed) {
                    this.needsSync = true;
                    return null;
                } else {
                    Map<Integer, T> restore = new LinkedHashMap<>();

                    for (Entry<Integer, T> slot : this.predicted.entrySet()) {
                        if (!this.authoritative.contains(slot.getKey())) {
                            if (!same.test(current.apply(slot.getKey()), slot.getValue())) {
                                this.needsSync = true;
                                return null;
                            }

                            restore.put(slot.getKey(), this.before.get(slot.getKey()));
                        }
                    }

                    this.clear();
                    this.refused = true;
                    return restore;
                }
            } else {
                this.clear();
                this.refused = false;
                return Map.of();
            }
        }

        void clear() {
            this.before.clear();
            this.predicted.clear();
            this.authoritative.clear();
            this.acknowledged = -1;
            this.fullSync = this.changed = this.needsSync = this.expired = this.syncedSinceExpiry = false;
            this.echoExpected = true;
        }
    }
}
