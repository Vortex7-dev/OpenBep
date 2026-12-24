package bep.hax.modules;

import baritone.api.BaritoneAPI;
import bep.hax.config.BepSettings;
import bep.hax.util.BepCompat;
import bep.hax.util.GrimUtils;
import bep.hax.util.InventoryManager;
import bep.hax.util.PingTracker;
import bep.hax.util.ViaProtocolUtil;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;

final class MinerInventoryActions {
    static final int STRIKE_LIMIT = 3;
    static final int STRIKE_WINDOW_TICKS = 1200;
    private final MinerInventoryActions.FailureListener failure;
    private final ArrayDeque<Integer> strikes = new ArrayDeque<>();
    private final InventoryAutomation automation = InventoryAutomation.get();
    private MinerInventoryActions.Request pending;
    private ScreenHandler menu;
    private ScreenHandler closeMenu;
    private Object player;
    private Object level;
    private ItemStack source;
    private ItemStack destination;
    private ItemStack cursor;
    private final List<MinerInventoryActions.ExpectedSlot> expected = new ArrayList<>();
    private int ticks;
    private int requestedAt;
    private int pausedAt;
    private int wait;
    private int step;
    private int placed;
    private int sentClicks;
    private int sentMenu = -1;
    private int sentSlot = -1;
    private int cursorHome = -1;
    private String recovery;
    private Runnable afterIdle;
    private boolean restoreOwed;

    MinerInventoryActions(MinerInventoryActions.FailureListener failure) {
        this.failure = failure;
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    boolean busy() {
        return this.pending != null || this.closeMenu != null;
    }

    boolean click(int menuId, int slot, int button, SlotActionType type) {
        return this.request(new MinerInventoryActions.Request(MinerInventoryActions.Kind.CLICK, menuId, slot, -1, button, type, 0, null));
    }

    boolean move(int menuId, int from, int to) {
        return from == to
            ? true
            : this.request(new MinerInventoryActions.Request(MinerInventoryActions.Kind.MOVE, menuId, from, to, 0, SlotActionType.PICKUP, 0, null));
    }

    boolean disperse(int menuId, int home, int drops) {
        return this.request(new MinerInventoryActions.Request(MinerInventoryActions.Kind.DISPERSE, menuId, home, -1, 0, SlotActionType.PICKUP, drops, null));
    }

    boolean restore(int menuId, int slot, int hotbar, Runnable done) {
        if (!this.request(new MinerInventoryActions.Request(MinerInventoryActions.Kind.CLICK, menuId, slot, -1, hotbar, SlotActionType.SWAP, 0, done))) {
            return false;
        } else {
            this.restoreOwed = true;
            return true;
        }
    }

    private boolean request(MinerInventoryActions.Request request) {
        if (this.busy()) {
            return false;
        } else if (MeteorClient.mc.player != null && MeteorClient.mc.interactionManager != null) {
            ScreenHandler current = MeteorClient.mc.player.currentScreenHandler;
            if (current.syncId == request.menuId && validSlot(current, request.from) && (request.to < 0 || validSlot(current, request.to))) {
                if (!this.automation.acquire(this)) {
                    return false;
                } else if (!current.getCursorStack().isEmpty()) {
                    this.automation.release(this);
                    this.report("Clear the inventory cursor before moving stacks.", true);
                    return false;
                } else {
                    this.menu = current;
                    this.player = MeteorClient.mc.player;
                    this.level = MeteorClient.mc.world;
                    this.pending = request;
                    this.source = this.menu.getSlot(request.from).getStack().copy();
                    this.destination = request.to < 0 ? ItemStack.EMPTY : this.menu.getSlot(request.to).getStack().copy();
                    this.cursor = ItemStack.EMPTY;
                    this.expected.clear();
                    if (request.to >= 0) {
                        this.expected.add(new MinerInventoryActions.ExpectedSlot(request.to, this.destination));
                    }

                    this.requestedAt = this.ticks;
                    this.pausedAt = -1;
                    this.wait = this.step = this.placed = 0;
                    this.cursorHome = -1;
                    this.recovery = null;
                    return true;
                }
            } else {
                this.report("The inventory menu changed before the move; retry mining.", true);
                return false;
            }
        } else {
            return false;
        }
    }

    void close() {
        if (MeteorClient.mc.player != null
            && (MeteorClient.mc.player.currentScreenHandler != MeteorClient.mc.player.playerScreenHandler || MeteorClient.mc.currentScreen != null)) {
            this.closeMenu = MeteorClient.mc.player.currentScreenHandler;
            if (this.pending == null) {
                this.player = MeteorClient.mc.player;
                this.level = MeteorClient.mc.world;
                this.requestedAt = this.ticks;
                this.pausedAt = -1;
            }
        }
    }

    void whenIdle(Runnable action) {
        if (this.busy()) {
            this.afterIdle = action;
        } else {
            action.run();
        }
    }

    private static boolean validSlot(ScreenHandler menu, int slot) {
        return slot >= 0 && slot < menu.slots.size();
    }

    static boolean settled(int elapsed, boolean clean, boolean usingItem) {
        return elapsed > 0 && clean && !usingItem;
    }

    static int nextMoveSlot(int step, boolean carrying, int from, int to) {
        if (step == 0) {
            return carrying ? -1 : from;
        } else if (!carrying) {
            return -1;
        } else {
            return step == 1 ? to : from;
        }
    }

    static int depositSlot(ItemStack carried, int home, IntFunction<ItemStack> itemAt, int[] slots) {
        return home >= 0 && accepts(itemAt.apply(home), carried) ? home : emptySlot(home, itemAt, slots);
    }

    static int emptySlot(int except, IntFunction<ItemStack> itemAt, int[] slots) {
        for (int slot : slots) {
            if (slot != except && itemAt.apply(slot).isEmpty()) {
                return slot;
            }
        }

        return -1;
    }

    private static boolean accepts(ItemStack slot, ItemStack carried) {
        return slot.isEmpty() || ItemStack.areItemsAndComponentsEqual(slot, carried) && slot.getCount() < slot.getMaxCount();
    }

    private int[] playerSlots(boolean mainOnly) {
        return IntStream.range(0, this.menu.slots.size()).filter(i -> {
            Slot slot = this.menu.getSlot(i);
            return slot.inventory == MeteorClient.mc.player.getInventory() && slot.getIndex() < 36 && (!mainOnly || slot.getIndex() >= 9);
        }).toArray();
    }

    private ItemStack itemAt(int slot) {
        return this.menu.getSlot(slot).getStack();
    }

    private boolean pause() {
        if (!BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything()) {
            return false;
        } else {
            if (this.pausedAt == -1) {
                this.pausedAt = this.ticks;
            }

            BaritoneAPI.getProvider().getPrimaryBaritone().getInputOverrideHandler().clearAllKeys();
            MeteorClient.mc.options.forwardKey.setPressed(false);
            MeteorClient.mc.options.backKey.setPressed(false);
            MeteorClient.mc.options.leftKey.setPressed(false);
            MeteorClient.mc.options.rightKey.setPressed(false);
            MeteorClient.mc.options.jumpKey.setPressed(false);
            MeteorClient.mc.options.sneakKey.setPressed(false);
            MeteorClient.mc.options.sprintKey.setPressed(false);
            MeteorClient.mc.player.setSprinting(false);
            return true;
        }
    }

    @EventHandler(
        priority = 100
    )
    private void onTick(Pre event) {
        this.ticks++;
        if (!this.busy()) {
            this.finishIdle();
        } else if (MeteorClient.mc.player == null
            || MeteorClient.mc.world == null
            || MeteorClient.mc.interactionManager == null
            || MeteorClient.mc.player != this.player
            || MeteorClient.mc.world != this.level
            || !MeteorClient.mc.player.isAlive()) {
            this.clear();
        } else if (this.pending == null) {
            if (MeteorClient.mc.player.currentScreenHandler != this.closeMenu) {
                this.clear();
            } else if (this.ticks - this.requestedAt > 200) {
                this.fail("Container close could not settle; close it after stopping movement.", false);
            } else if (this.automation.acquire(this) && this.pause()) {
                if (settled(this.ticks - this.pausedAt, GrimUtils.inventoryClickClean(), MeteorClient.mc.player.isUsingItem())) {
                    if (!this.closeMenu.getCursorStack().isEmpty()) {
                        this.fail("Put down the inventory cursor stack before closing the container.", false);
                    } else if (!ContainerSession.closeExact(this.closeMenu)) {
                        this.fail(
                            "The container close was cancelled locally (GhostContainer intercept or PacketCanceller); turn it off before resuming.", false
                        );
                    } else {
                        this.clear();
                    }
                }
            }
        } else if (MeteorClient.mc.player.currentScreenHandler != this.menu) {
            this.fail("The inventory changed while a move was pending; check the cursor before resuming.", true);
        } else if (this.ticks - this.requestedAt > 200) {
            this.abort("Inventory movement could not settle; check the cursor before resuming.");
        } else if (this.pause()) {
            if (this.wait > 0) {
                this.wait--;
                this.requestedAt = this.ticks;
            } else if (this.recovery == null && !this.matchesExpected()) {
                if (this.menu.getCursorStack().isEmpty()) {
                    this.complete();
                } else {
                    this.recovery = "";
                    this.requestedAt = this.ticks;
                }
            } else if (!this.finished()) {
                if (settled(this.ticks - this.pausedAt, GrimUtils.inventoryClickClean(), MeteorClient.mc.player.isUsingItem())) {
                    if (this.recovery != null
                        || this.step != 0
                        || ItemStack.areEqual(this.source, this.itemAt(this.pending.from))
                            && ItemStack.areEqual(this.cursor, this.menu.getCursorStack())
                            && (this.pending.to < 0 || ItemStack.areEqual(this.destination, this.itemAt(this.pending.to)))) {
                        int button = 0;
                        SlotActionType type = SlotActionType.PICKUP;
                        boolean drop = false;
                        int slot;
                        if (this.recovery != null) {
                            slot = depositSlot(this.menu.getCursorStack(), this.cursorHome, this::itemAt, this.playerSlots(false));
                            if (slot < 0) {
                                this.fail("No inventory slot can take the cursor stack; put it down before resuming.", false);
                                return;
                            }
                        } else if (this.pending.kind == MinerInventoryActions.Kind.CLICK) {
                            slot = this.pending.from;
                            button = this.pending.button;
                            type = this.pending.type;
                        } else if (this.pending.kind == MinerInventoryActions.Kind.MOVE) {
                            slot = nextMoveSlot(this.step, !this.menu.getCursorStack().isEmpty(), this.pending.from, this.pending.to);
                            if (slot < 0 || this.step >= 3) {
                                this.abort("Could not finish the inventory move; put down the cursor stack before resuming.");
                                return;
                            }
                        } else if (this.step == 0) {
                            slot = this.pending.from;
                        } else {
                            int empty = this.placed < this.pending.count && this.menu.getCursorStack().getCount() > 1
                                ? emptySlot(this.pending.from, this::itemAt, this.playerSlots(true))
                                : -1;
                            drop = empty >= 0;
                            if (drop) {
                                slot = empty;
                                button = 1;
                            } else {
                                slot = depositSlot(this.menu.getCursorStack(), this.pending.from, this::itemAt, this.playerSlots(false));
                                if (slot < 0) {
                                    this.fail("No inventory slot can take the cursor stack; put it down before resuming.", false);
                                    return;
                                }
                            }
                        }

                        if (InventoryManager.getInstance().slotPending(this.menu, slot)) {
                            this.wait = 1;
                            this.requestedAt = this.ticks;
                        } else if (this.automation.reserve(this)) {
                            int revision = this.menu.getRevision();
                            ItemStack[] before = ContainerSession.capture(this.menu);
                            boolean emptyCursor = this.menu.getCursorStack().isEmpty();
                            int sentBefore = this.sentClicks;
                            this.sentMenu = this.sentSlot = -1;
                            MeteorClient.mc.interactionManager.clickSlot(this.menu.syncId, slot, button, type, MeteorClient.mc.player);
                            boolean viaSent = this.sentClicks == sentBefore
                                && ViaProtocolUtil.hidesClickPackets()
                                && MeteorClient.mc.player != null
                                && MeteorClient.mc.player.currentScreenHandler == this.menu;
                            if ((this.sentClicks != sentBefore && this.sentMenu == this.menu.syncId && this.sentSlot == slot) || viaSent) {
                                InventoryManager.getInstance().armClickGuard(this.menu, slot, revision, before);
                                for (int i = 0; i < this.menu.slots.size(); i++) {
                                    ItemStack now = this.itemAt(i);
                                    if (!ItemStack.areEqual(before[i], now)) {
                                        int index = i;
                                        this.expected.removeIf(expectedSlot -> expectedSlot.slot == index);
                                        this.expected.add(new MinerInventoryActions.ExpectedSlot(i, now.copy()));
                                    }
                                }

                                this.cursor = this.menu.getCursorStack().copy();
                                if (this.cursor.isEmpty()) {
                                    this.cursorHome = -1;
                                } else if (emptyCursor) {
                                    this.cursorHome = slot;
                                }

                                if (drop) {
                                    this.placed++;
                                }

                                this.step++;
                                this.requestedAt = this.ticks;
                                int latency = PingTracker.get().latencyMs();
                                this.wait = Math.max(BepSettings.containerClickDelay(), latency / 50 + 2);
                            } else {
                                this.fail("The inventory click was not sent; reopen the inventory before resuming.", false);
                            }
                        }
                    } else {
                        this.complete();
                    }
                }
            }
        }
    }

    private boolean finished() {
        boolean carrying = !this.menu.getCursorStack().isEmpty();
        if (this.recovery != null) {
            if (carrying) {
                return false;
            } else {
                String message = this.recovery;
                this.complete();
                if (!message.isEmpty()) {
                    this.report(message, true);
                }

                return true;
            }
        } else if (this.step != 0 && (this.pending.kind == MinerInventoryActions.Kind.CLICK || !carrying)) {
            if (this.pending.kind == MinerInventoryActions.Kind.MOVE
                && ItemStack.areEqual(this.source, this.itemAt(this.pending.from))
                && ItemStack.areEqual(this.destination, this.itemAt(this.pending.to))) {
                this.fail("The stack move made no progress; check the destination before resuming.", true);
                return true;
            } else if (carrying) {
                this.abort("An inventory click left a stack on the cursor; it was put back.");
                return true;
            } else {
                Runnable done = this.pending.done;
                this.complete();
                this.strikes.clear();
                if (done != null) {
                    done.run();
                }

                return true;
            }
        } else {
            return false;
        }
    }

    private void complete() {
        this.pending = null;
        this.restoreOwed = false;
        this.recovery = null;
        this.expected.clear();
        this.requestedAt = this.ticks;
        if (this.closeMenu == null) {
            this.clear();
        }
    }

    private boolean matchesExpected() {
        if (!ItemStack.areEqual(this.cursor, this.menu.getCursorStack())) {
            return false;
        } else {
            for (MinerInventoryActions.ExpectedSlot slot : this.expected) {
                if (!ItemStack.areEqual(slot.stack, this.itemAt(slot.slot))) {
                    return false;
                }
            }

            return true;
        }
    }

    private void abort(String message) {
        if (this.recovery == null && !this.menu.getCursorStack().isEmpty()) {
            this.recovery = message;
            this.requestedAt = this.ticks;
        } else {
            this.fail(this.recovery != null && !this.recovery.isEmpty() ? this.recovery : message, this.menu.getCursorStack().isEmpty());
        }
    }

    void cancel() {
        if (this.pending == null || !this.restoreOwed && this.recovery == null) {
            if (this.pending != null
                && MeteorClient.mc.player != null
                && MeteorClient.mc.player.currentScreenHandler == this.menu
                && !this.menu.getCursorStack().isEmpty()) {
                this.recovery = "";
                this.requestedAt = this.ticks;
                this.closeMenu = null;
            } else {
                this.clear();
            }
        }
    }

    private void fail(String message, boolean recoverable) {
        this.clear();
        this.report(message, recoverable);
    }

    private void report(String message, boolean recoverable) {
        boolean resumable = recoverable && strike(this.strikes, this.ticks);
        if (!resumable) {
            this.strikes.clear();
        }

        this.failure.failed(message, resumable);
    }

    static boolean strike(ArrayDeque<Integer> strikes, int now) {
        while (!strikes.isEmpty() && now - strikes.peekFirst() >= 1200) {
            strikes.pollFirst();
        }

        strikes.addLast(now);
        return strikes.size() < 3;
    }

    private void clear() {
        this.pending = null;
        this.closeMenu = null;
        this.menu = null;
        this.player = this.level = null;
        this.expected.clear();
        this.cursorHome = -1;
        this.recovery = null;
        this.restoreOwed = false;
        this.automation.release(this);
        this.finishIdle();
    }

    private void finishIdle() {
        if (this.afterIdle != null && !this.busy()) {
            Runnable action = this.afterIdle;
            this.afterIdle = null;
            action.run();
        }
    }

    @EventHandler
    private void onSent(Sent event) {
        if (MeteorClient.mc.isOnThread() && MeteorClient.mc.getNetworkHandler() != null && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
            if (event.packet instanceof ClickSlotC2SPacket click) {
                this.sentClicks++;
                this.sentMenu = BepCompat.clickSyncId(click);
                this.sentSlot = BepCompat.clickSlot(click);
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (!MeteorClient.mc.isOnThread()) {
            MeteorClient.mc.execute(() -> this.onGameLeft(event));
        } else {
            this.clear();
            this.strikes.clear();
        }
    }

    private record ExpectedSlot(int slot, ItemStack stack) {
    }

    interface FailureListener {
        void failed(String message, boolean resumable);
    }

    private static enum Kind {
        CLICK,
        MOVE,
        DISPERSE;

        private Kind() {
        }
    }

    private record Request(MinerInventoryActions.Kind kind, int menuId, int from, int to, int button, SlotActionType type, int count, Runnable done) {
    }
}
