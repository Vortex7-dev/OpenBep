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
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetCursorItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResult.Success;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.equipment.Equippable;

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

    public static boolean handUsable(InteractionHand hand) {
        if (MeteorClient.mc.player == null) {
            return false;
        } else if (hand == InteractionHand.OFF_HAND) {
            return true;
        } else {
            int server = SwapManager.getInstance().getServerSlot();
            return server < 0 || server == ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot();
        }
    }

    public static boolean binding(ItemStack stack) {
        return MeteorClient.mc.player != null && !MeteorClient.mc.player.isCreative() && EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE);
    }

    public static boolean canSwap(InteractionHand hand) {
        return handUsable(hand) && canEquip(MeteorClient.mc.player.getItemInHand(hand));
    }

    public static boolean canEquip(ItemStack held) {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.level != null
            && MeteorClient.mc.getConnection() != null
            && MeteorClient.mc.player.isAlive()
            && !MeteorClient.mc.player.isSpectator()
            && !MeteorClient.mc.player.isUsingItem()) {
            ItemStack chest = MeteorClient.mc.player.getItemBySlot(EquipmentSlot.CHEST);
            Equippable equipment = (Equippable)held.get(DataComponents.EQUIPPABLE);
            return equipment != null
                && equipment.swappable()
                && equipment.slot() == EquipmentSlot.CHEST
                && MeteorClient.mc.player.canUseSlot(EquipmentSlot.CHEST)
                && equipment.canBeEquippedBy(MeteorClient.mc.player.getType().builtInRegistryHolder())
                && !held.isEmpty()
                && held.getCount() == 1
                && !held.has(DataComponents.CONSUMABLE)
                && !MeteorClient.mc.player.getCooldowns().isOnCooldown(held)
                && !binding(chest)
                && !binding(held)
                && !ItemStack.isSameItemSameComponents(held, chest);
        } else {
            return false;
        }
    }

    public synchronized int swap(InteractionHand hand, Consumer<String> warning) {
        return this.swap(hand, warning, () -> {});
    }

    public synchronized int swap(InteractionHand hand, Consumer<String> warning, Runnable refused) {
        if (this.ready() && canSwap(hand)) {
            int slot = hand == InteractionHand.OFF_HAND ? 40 : ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot();
            ItemStack beforeChest = MeteorClient.mc.player.getItemBySlot(EquipmentSlot.CHEST).copy();
            ItemStack beforeHand = MeteorClient.mc.player.getInventory().getItem(slot).copy();
            if (!this.ledger.matchesPrediction(slot, beforeChest, beforeHand, ItemStack::matches)) {
                return -1;
            } else {
                ItemStack stack = MeteorClient.mc.player.getItemInHand(hand);
                RotationUtils rotation = RotationUtils.getInstance();
                if (!rotation.prepareItemUse()) {
                    return -1;
                } else {
                    try {
                        BlockStatePredictionHandler prediction = MeteorClient.mc.level.getBlockStatePredictionHandler().startPredicting();

                        byte var22;
                        label184: {
                            int var24;
                            int var14;
                            label185: {
                                try {
                                    int sequence = prediction.currentSequence();
                                    if (!this.dispatch(new ServerboundUseItemPacket(hand, sequence, rotation.getSentYaw(), rotation.getSentPitch()))) {
                                        var22 = -1;
                                        break label184;
                                    }

                                    this.warning = warning;
                                    this.player = MeteorClient.mc.player;
                                    this.world = MeteorClient.mc.level;
                                    this.connection = MeteorClient.mc.getConnection().getConnection();
                                    InteractionResult result = stack.use(MeteorClient.mc.level, MeteorClient.mc.player, hand);
                                    if (result instanceof Success success && success.heldItemTransformedTo() != null) {
                                        MeteorClient.mc.player.setItemInHand(hand, success.heldItemTransformedTo());
                                    }

                                    ItemStack afterChest = MeteorClient.mc.player.getItemBySlot(EquipmentSlot.CHEST).copy();
                                    ItemStack afterHand = MeteorClient.mc.player.getInventory().getItem(slot).copy();
                                    this.ledger.predict(sequence, TickPacer.clientTick(), slot, beforeChest, beforeHand, afterChest, afterHand);
                                    if (ItemStack.matches(beforeHand, afterHand) && !ItemStack.matches(beforeChest, afterChest)) {
                                        this.ledger.noEchoExpected();
                                    }

                                    this.refusals.addLast(refused);
                                    if (result.consumesAction() && ItemStack.matches(beforeHand, afterChest)) {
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
            MeteorClient.mc.getConnection().send(packet);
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
            if (event.packet instanceof ClientboundRespawnPacket) {
                this.respawning = true;
            } else if (!this.respawning) {
                if (event.packet instanceof ClientboundBlockChangedAckPacket) {
                    this.replies.addLast(event.packet);
                } else if (playerInventory(event.packet)) {
                    this.replies.addLast(event.packet);
                    event.cancel();
                } else if (event.packet instanceof ClientboundContainerSetContentPacket || event.packet instanceof ClientboundContainerSetSlotPacket) {
                    this.ledger.changed();
                }
            }
        }
    }

    static boolean playerInventory(Packet<?> packet) {
        return packet instanceof ClientboundContainerSetContentPacket sync && sync.containerId() == 0
            || packet instanceof ClientboundContainerSetSlotPacket slot && slot.getContainerId() == 0
            || packet instanceof ClientboundSetPlayerInventoryPacket
            || packet instanceof ClientboundSetCursorItemPacket;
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
                if (packet instanceof ClientboundBlockChangedAckPacket ack) {
                    this.ledger.acknowledge(ack.sequence());
                } else if (packet instanceof ClientboundContainerSetContentPacket sync) {
                    sync.handle(MeteorClient.mc.getConnection());
                    this.ledger.fullSync();
                } else if (packet instanceof ClientboundContainerSetSlotPacket slot) {
                    slot.handle(MeteorClient.mc.getConnection());
                    this.ledger.authoritative(inventorySlot(slot.getSlot()));
                } else if (packet instanceof ClientboundSetPlayerInventoryPacket slot) {
                    slot.handle(MeteorClient.mc.getConnection());
                    this.ledger.authoritative(slot.slot());
                } else if (packet instanceof ClientboundSetCursorItemPacket cursor) {
                    cursor.handle(MeteorClient.mc.getConnection());
                }
            }

            this.ledger.expire(TickPacer.clientTick(), 40);
            Map<Integer, ItemStack> restore = this.ledger.settle(MeteorClient.mc.player.getInventory()::getItem, ItemStack::matches);
            if (restore != null) {
                restore.forEach((slotx, stack) -> MeteorClient.mc.player.getInventory().setItem(slotx, stack.copy()));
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
        if (now - this.resyncTick >= 40 && MeteorClient.mc.getConnection() != null) {
            AbstractContainerMenu menu = MeteorClient.mc.player.inventoryMenu;
            if (MeteorClient.mc.player.containerMenu == menu && menu.getCarried().isEmpty() && DeepSwapManager.getInstance().reserveInventoryClick(true)
                )
             {
                this.resyncTick = now;
                MeteorClient.mc
                    .getConnection()
                    .send(
                        new ServerboundContainerClickPacket(
                            menu.containerId,
                            menu.getStateId() - 1,
                            (short)-999,
                            (byte)0,
                            ContainerInput.PICKUP,
                            Int2ObjectMaps.emptyMap(),
                            HashedStack.EMPTY
                        )
                    );
            }
        }
    }

    private boolean stale() {
        return this.player != null
            && (
                this.player != MeteorClient.mc.player
                    || this.world != MeteorClient.mc.level
                    || MeteorClient.mc.player == null
                    || !MeteorClient.mc.player.isAlive()
                    || MeteorClient.mc.getConnection() == null
                    || this.connection != MeteorClient.mc.getConnection().getConnection()
            );
    }

    @EventHandler
    private synchronized void onGameLeft(GameLeftEvent event) {
        this.clear();
    }

    private void clear() {
        if (!this.respawning
            && MeteorClient.mc.player == this.player
            && MeteorClient.mc.level == this.world
            && MeteorClient.mc.getConnection() != null
            && MeteorClient.mc.getConnection().getConnection() == this.connection) {
            for (Packet<?> packet : this.replies) {
                if (packet instanceof ClientboundContainerSetContentPacket sync) {
                    sync.handle(MeteorClient.mc.getConnection());
                } else if (packet instanceof ClientboundContainerSetSlotPacket slot) {
                    slot.handle(MeteorClient.mc.getConnection());
                } else if (packet instanceof ClientboundSetPlayerInventoryPacket slot) {
                    slot.handle(MeteorClient.mc.getConnection());
                } else if (packet instanceof ClientboundSetCursorItemPacket cursor) {
                    cursor.handle(MeteorClient.mc.getConnection());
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
