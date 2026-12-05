package bep.hax.util;

import bep.hax.config.BepSettings;
import bep.hax.modules.ContainerSession;
import bep.hax.modules.InventoryAutomation;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Map.Entry;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.systems.System;
import meteordevelopment.meteorclient.systems.Systems;
import meteordevelopment.meteorclient.utils.player.SlotUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.Generic3x3ContainerScreenHandler;
import net.minecraft.screen.HopperScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.item.ItemConvertible;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.Identifier;
import net.minecraft.registry.Registries;
import net.minecraft.component.type.FireworksComponent;
import net.minecraft.component.DataComponentTypes;

public class InventoryLayout extends System<InventoryLayout> {
    public static final int SLOTS = 41;
    private static final int MAX_MOVES = 300;
    private static final int MAX_ATTEMPTS = 4;
    private static final int MAX_PASSES = 4;
    private static final int MAX_STEPS = 3;
    private static final int MAX_SETTLE_WAIT = 100;
    private static final int NEED_NOTHING = 0;
    private static final int NEED_CURSOR = 1;
    private static final int NEED_SCRATCH = 2;
    private static final int IF_CARRYING = 3;
    private static final int KEY_REARRANGE = 0;
    private static final int KEY_PULL = 100;
    private static final int KEY_ARMOR_PULL = 200;
    private static final int KEY_TOPUP = 300;
    private static final int KEY_ARMOR_EQUIP = 400;
    private static final int KEY_MAKE_ROOM = 500;
    private final InventoryLayout.SavedSlot[] layout = new InventoryLayout.SavedSlot[41];
    private InventoryLayout.Phase phase = InventoryLayout.Phase.IDLE;
    private ScreenHandler menu;
    private Object restockPlayer;
    private Object restockWorld;
    private Object restockConnection;
    private ItemStack expectedCursor = ItemStack.EMPTY;
    private boolean dispatchBlocked;
    private int timer;
    private int moves;
    private int pass;
    private boolean looked;
    private int waited;
    private final Map<Integer, Integer> attempts = new HashMap<>();
    private int jobKey = -1;
    private final int[] stepButton = new int[3];
    private final int[] stepSlot = new int[3];
    private final int[] stepNeed = new int[3];
    private int stepCount;
    private int stepAt;
    private Item jobItem;

    public InventoryLayout() {
        super("inventory-layout");
    }

    public static InventoryLayout get() {
        return (InventoryLayout)Systems.get(InventoryLayout.class);
    }

    public static boolean supportsMenu(ScreenHandler handler) {
        return handler instanceof GenericContainerScreenHandler || handler instanceof ShulkerBoxScreenHandler || handler instanceof Generic3x3ContainerScreenHandler || handler instanceof HopperScreenHandler;
    }

    public boolean hasLayout() {
        for (InventoryLayout.SavedSlot slot : this.layout) {
            if (slot != null) {
                return true;
            }
        }

        return false;
    }

    public void saveLayout() {
        if (MeteorClient.mc.player != null) {
            int saved = 0;

            for (int i = 0; i < 41; i++) {
                this.layout[i] = InventoryLayout.SavedSlot.of(inv(i));
                if (this.layout[i] != null) {
                    saved++;
                }
            }

            this.save();
            msg(Lang.f("Layout saved (%s slots, armor and offhand included).", saved));
        }
    }

    public void startRestock(ScreenHandler handler) {
        if (MeteorClient.mc.player != null && handler != null) {
            if (handler == MeteorClient.mc.player.playerScreenHandler || supportsMenu(handler)) {
                if (!this.hasLayout()) {
                    msg(Lang.tr("No layout saved. Set up your inventory how you want it, then press Save."));
                } else if (handler != MeteorClient.mc.player.currentScreenHandler) {
                    msg(Lang.tr("Restock not started - that container is no longer open."));
                } else {
                    InventoryAutomation automation = InventoryAutomation.get();
                    if (!automation.acquire(this)) {
                        msg(Lang.tr("Restock not started - another inventory automation is using the inventory."));
                    } else {
                        if (this.phase != InventoryLayout.Phase.IDLE) {
                            this.abort("replaced by a new restock");
                            automation.acquire(this);
                        }

                        this.restockPlayer = MeteorClient.mc.player;
                        this.restockWorld = MeteorClient.mc.world;
                        this.restockConnection = MeteorClient.mc.getNetworkHandler();
                        this.expectedCursor = handler.getCursorStack().copy();
                        this.menu = handler;
                        this.phase = InventoryLayout.Phase.CONTAINER;
                        this.timer = clickDelay();
                        this.moves = 0;
                        this.pass = 0;
                        this.looked = false;
                        this.waited = 0;
                        this.attempts.clear();
                        this.endJob();
                    }
                }
            }
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.phase != InventoryLayout.Phase.IDLE) {
            this.dispatchBlocked = false;
            if (MeteorClient.mc.player != null
                && MeteorClient.mc.world != null
                && MeteorClient.mc.player == this.restockPlayer
                && MeteorClient.mc.world == this.restockWorld
                && MeteorClient.mc.getNetworkHandler() == this.restockConnection
                && MeteorClient.mc.player.isAlive()) {
                if (MeteorClient.mc.player.currentScreenHandler != this.menu) {
                    if (MeteorClient.mc.player.currentScreenHandler != MeteorClient.mc.player.playerScreenHandler || !this.menu.getCursorStack().isEmpty()) {
                        this.abort("container replaced");
                        return;
                    }

                    InventoryAutomation.get().release(this);
                    if (!InventoryAutomation.get().acquire(this)) {
                        this.abort("inventory is in use");
                        return;
                    }

                    this.menu = MeteorClient.mc.player.playerScreenHandler;
                    this.expectedCursor = this.menu.getCursorStack().copy();
                    this.endJob();
                    this.enterArmorPhase(false);
                    if (this.phase == InventoryLayout.Phase.IDLE) {
                        return;
                    }
                }

                if (!ItemStack.areEqual(this.expectedCursor, this.menu.getCursorStack())) {
                    this.expectedCursor = this.menu.getCursorStack().copy();
                    this.endJob();
                    this.looked = false;
                    this.timer = Math.max(this.timer, clickDelay());
                }

                if (this.timer > 0) {
                    this.timer--;
                } else if (!GrimUtils.inventoryClickClean()) {
                    if (++this.waited == 100) {
                        ItemStack held = carried();
                        msg(
                            held.isEmpty()
                                ? Lang.tr("Restock paused - stand still (no movement, sprint or sneak) to finish it.")
                                : Lang.f("Restock paused holding %s on the cursor - stand still to put it down.", held.getName().getString())
                        );
                    }
                } else {
                    this.waited = 0;
                    if (this.phase == InventoryLayout.Phase.CONTAINER) {
                        this.tickContainer();
                    } else {
                        this.tickArmor();
                    }
                }
            } else {
                this.abort("player or world changed");
            }
        }
    }

    private void tickContainer() {
        if (MeteorClient.mc.player.currentScreenHandler != this.menu) {
            this.endJob();
            this.enterArmorPhase(false);
        } else if (mode() == InventoryLayout.RestockMode.CLICK) {
            if (!this.chainStep() && !this.dispatchBlocked) {
                if (this.phase != InventoryLayout.Phase.IDLE) {
                    if (!this.lookAgain()) {
                        this.enterArmorPhase(true);
                    }
                }
            }
        } else if (this.jobKey != -1) {
            this.advanceJob();
        } else if (this.recoverCursor()) {
            if (!this.planNextContainerMove() && !this.dispatchBlocked && this.phase != InventoryLayout.Phase.IDLE) {
                if (!this.lookAgain()) {
                    this.enterArmorPhase(true);
                }
            }
        }
    }

    private boolean lookAgain() {
        if (!this.looked && this.pass < 4) {
            this.looked = true;
            this.pass++;
            this.timer = verifyDelay();
            return true;
        } else {
            return false;
        }
    }

    private void tickArmor() {
        if (MeteorClient.mc.player.currentScreenHandler == MeteorClient.mc.player.playerScreenHandler) {
            if (mode() == InventoryLayout.RestockMode.CLICK) {
                if (!this.chainStep() && !this.dispatchBlocked) {
                    if (this.phase != InventoryLayout.Phase.IDLE) {
                        if (!this.lookAgain()) {
                            this.finish();
                        }
                    }
                }
            } else if (this.jobKey != -1) {
                this.advanceJob();
            } else if (this.recoverCursor()) {
                for (int a = 36; a <= 39; a++) {
                    InventoryLayout.SavedSlot target = this.layout[a];
                    int key = 400 + a;
                    if (target != null && !this.isSatisfied(a) && !this.blocked(key)) {
                        int s = this.findLooseInvSource(target, a);
                        if (s == -1) {
                            s = this.findAnyInvSource(target);
                        }

                        if (s != -1) {
                            int armorId = 44 - a;
                            boolean started = mode() == InventoryLayout.RestockMode.SWAP && SlotUtils.isHotbar(s)
                                ? this.oneSwap(key, s, armorId)
                                : this.moveSlotToSlot(key, SlotUtils.indexToId(s), armorId);
                            if (started) {
                                return;
                            }
                        }
                    }
                }

                if (!this.lookAgain()) {
                    this.finish();
                }
            }
        }
    }

    private boolean chainStep() {
        ItemStack held = carried();
        return held.isEmpty() ? this.startCarry() : this.placeCarried(held);
    }

    private boolean placeCarried(ItemStack held) {
        int dst = this.destinationFor(held);
        if (dst < 0) {
            dst = this.dumpSlotFor(held);
        }

        if (dst < 0) {
            this.abort(Lang.f("holding %s with nowhere to put it", held.getName().getString()));
            return false;
        } else {
            return this.click(dst);
        }
    }

    private int destinationFor(ItemStack held) {
        int occupied = -1;
        int merge = -1;
        boolean wantedOutOfReach = false;

        for (int i = 0; i < 41; i++) {
            InventoryLayout.SavedSlot target = this.layout[i];
            if (target != null && target.matches(held)) {
                int id = menuSlotFor(i);
                if (id < 0) {
                    if (!this.isSatisfied(i)) {
                        wantedOutOfReach = true;
                    }
                } else {
                    ItemStack there = inv(i);
                    if (!this.isSatisfied(i)) {
                        if (there.isEmpty()) {
                            return id;
                        }

                        if (occupied == -1) {
                            occupied = id;
                        }
                    } else if (merge == -1 && ItemStack.areItemsAndComponentsEqual(there, held) && there.getCount() < Math.min(target.count(), there.getMaxCount())) {
                        merge = id;
                    }
                }
            }
        }

        if (occupied != -1) {
            return occupied;
        } else if (merge != -1) {
            return merge;
        } else {
            return wantedOutOfReach ? this.parkSlotId() : -1;
        }
    }

    private int dumpSlotFor(ItemStack held) {
        if (!this.containerRefuses(held)) {
            int containerSlots = this.containerSlots();

            for (int c = 0; c < containerSlots; c++) {
                ItemStack there = open().getSlot(c).getStack();
                if (there.isEmpty()) {
                    return c;
                }

                if (ItemStack.areItemsAndComponentsEqual(there, held) && there.getCount() < there.getMaxCount()) {
                    return c;
                }
            }
        }

        return this.parkSlotId();
    }

    private int parkSlotId() {
        int slot = this.findEmptyPlayerSlot();
        return slot == -1 ? -1 : menuSlotFor(slot);
    }

    private boolean startCarry() {
        int containerSlots = this.containerSlots();
        if (this.tryOffhandSwap(containerSlots)) {
            return true;
        } else if (!this.dispatchBlocked && this.phase != InventoryLayout.Phase.IDLE) {
            for (int p = 0; p < 41; p++) {
                InventoryLayout.SavedSlot target = this.layout[p];
                if (target != null && p != 40 && !this.isSatisfied(p) && !this.blocked(p) && menuSlotFor(p) >= 0) {
                    int s = this.findLooseInvSource(target, p);
                    if (s == -1 && this.phase == InventoryLayout.Phase.ARMOR && p >= 36 && p <= 39) {
                        s = this.findAnyInvSource(target);
                    }

                    int src = s != -1 ? menuSlotFor(s) : this.findContainerSource(target, containerSlots);
                    if (src >= 0) {
                        return this.pickUp(p, src);
                    }
                }
            }

            for (int px = 0; px <= 35; px++) {
                InventoryLayout.SavedSlot target = this.layout[px];
                int key = 300 + px;
                if (target != null && this.isSatisfied(px) && !this.blocked(key)) {
                    ItemStack current = inv(px);
                    if (current.getCount() < target.count() && current.getCount() < current.getMaxCount()) {
                        int c = this.findMergeSource(current, target.count(), containerSlots);
                        if (c >= 0) {
                            return this.pickUp(key, c);
                        }
                    }
                }
            }

            if (InventoryTweaksConfigHolder.restockArmor() && this.phase == InventoryLayout.Phase.CONTAINER) {
                for (int a = 36; a <= 39; a++) {
                    InventoryLayout.SavedSlot target = this.layout[a];
                    int key = 200 + a;
                    if (target != null && !this.isSatisfied(a) && !this.blocked(key) && this.findLooseInvSource(target, a) == -1) {
                        int c = this.findContainerSource(target, containerSlots);
                        if (c >= 0 && this.findEmptyPlayerSlot() != -1) {
                            return this.pickUp(key, c);
                        }
                    }
                }
            }

            return false;
        } else {
            return false;
        }
    }

    private boolean tryOffhandSwap(int containerSlots) {
        InventoryLayout.SavedSlot target = this.layout[40];
        if (target == null) {
            return false;
        } else {
            ItemStack current = inv(40);
            if (target.matches(current)) {
                int key = 340;
                if (this.blocked(key)) {
                    return false;
                } else if (current.getCount() < target.count() && current.getCount() < current.getMaxCount()) {
                    int c = this.findBiggerContainerStack(current, containerSlots);
                    return c < 0 ? false : this.swapNow(key, 40, c);
                } else {
                    return false;
                }
            } else {
                int rearrangeKey = 40;
                if (!this.blocked(rearrangeKey)) {
                    int s = this.findLooseInvSource(target, 40);
                    if (s != -1) {
                        return this.swapNow(rearrangeKey, 40, SlotUtils.indexToId(s));
                    }
                }

                int key = 140;
                if (this.blocked(key)) {
                    return false;
                } else {
                    int c = this.findContainerSource(target, containerSlots);
                    if (c < 0) {
                        return false;
                    } else {
                        return this.containerRefuses(current) ? this.pickUp(key, c) : this.swapNow(key, 40, c);
                    }
                }
            }
        }
    }

    private boolean pickUp(int key, int slotId) {
        if (!this.click(slotId)) {
            return false;
        } else {
            this.attempts.merge(key, 1, Integer::sum);
            this.looked = false;
            return true;
        }
    }

    private boolean swapNow(int key, int button, int slotId) {
        if (!this.dispatch(slotId, button, SlotActionType.SWAP)) {
            return false;
        } else {
            this.attempts.merge(key, 1, Integer::sum);
            this.looked = false;
            return true;
        }
    }

    private boolean click(int slotId) {
        return this.dispatch(slotId, 0, SlotActionType.PICKUP);
    }

    private boolean dispatch(int slotId, int button, SlotActionType action) {
        if (MeteorClient.mc.player == null
            || this.menu != MeteorClient.mc.player.currentScreenHandler
            || slotId < 0
            || slotId >= this.menu.slots.size()
            || !ItemStack.areEqual(this.expectedCursor, this.menu.getCursorStack())
            || !InventoryAutomation.get().reserve(this)) {
            this.dispatchBlocked = true;
            return false;
        } else if (!InventoryManager.getInstance().click(this.menu, slotId, button, action)) {
            this.abort("click was cancelled locally; inspect the inventory");
            return false;
        } else {
            this.expectedCursor = this.menu.getCursorStack().copy();
            this.moves++;
            this.timer = clickDelay();
            if (this.moves > 300) {
                this.abort("too many item moves");
                return false;
            } else {
                return true;
            }
        }
    }

    private static int menuSlotFor(int index) {
        if (index >= 36 && index <= 39) {
            return open() == MeteorClient.mc.player.playerScreenHandler ? 44 - index : -1;
        } else {
            return SlotUtils.indexToId(index);
        }
    }

    private static ScreenHandler open() {
        return MeteorClient.mc.player.currentScreenHandler;
    }

    private int containerSlots() {
        ScreenHandler handler = open();
        return handler == MeteorClient.mc.player.playerScreenHandler ? 0 : Math.max(0, handler.slots.size() - 36);
    }

    private void advanceJob() {
        if (this.stepAt < this.stepCount) {
            switch (this.stepNeed[this.stepAt]) {
                case 1:
                    if (!carried().isOf(this.jobItem)) {
                        this.endMove();
                        return;
                    }
                    break;
                case 2:
                    if (!inv(this.stepButton[this.stepAt]).isOf(this.jobItem)) {
                        this.endMove();
                        return;
                    }
                    break;
                case 3:
                    if (carried().isEmpty()) {
                        this.stepAt = this.stepCount;
                    }
            }

            if (this.stepAt < this.stepCount) {
                int button = this.stepButton[this.stepAt];
                int slotId = this.stepSlot[this.stepAt];
                if (!this.dispatch(slotId, button < 0 ? 0 : button, button < 0 ? SlotActionType.PICKUP : SlotActionType.SWAP)) {
                    return;
                }

                if (this.stepAt == 0) {
                    this.attempts.merge(this.jobKey, 1, Integer::sum);
                }

                this.stepAt++;
                if (this.stepAt >= this.stepCount) {
                    this.endMove();
                } else {
                    this.timer = clickDelay();
                }

                return;
            }
        }

        this.endMove();
    }

    private void endMove() {
        this.endJob();
        if (this.moves > 300) {
            this.abort("too many item moves");
        } else {
            this.timer = clickDelay();
        }
    }

    private void endJob() {
        this.jobKey = -1;
        this.jobItem = null;
        this.stepCount = 0;
        this.stepAt = 0;
    }

    private boolean moveWithin(int key, int srcIndex, int dstIndex) {
        if (srcIndex == dstIndex) {
            return false;
        } else if (srcIndex == 40) {
            return this.oneSwap(key, 40, SlotUtils.indexToId(dstIndex));
        } else if (dstIndex == 40) {
            return this.oneSwap(key, 40, SlotUtils.indexToId(srcIndex));
        } else {
            if (mode() == InventoryLayout.RestockMode.SWAP) {
                if (SlotUtils.isHotbar(dstIndex)) {
                    return this.oneSwap(key, dstIndex, SlotUtils.indexToId(srcIndex));
                }

                if (SlotUtils.isHotbar(srcIndex)) {
                    return this.oneSwap(key, srcIndex, SlotUtils.indexToId(dstIndex));
                }
            }

            return this.moveSlotToSlot(key, SlotUtils.indexToId(srcIndex), SlotUtils.indexToId(dstIndex));
        }
    }

    private boolean pullInto(int key, int syncId, int dstIndex) {
        if (dstIndex == 40) {
            return this.oneSwap(key, 40, syncId);
        } else {
            return mode() == InventoryLayout.RestockMode.SWAP && SlotUtils.isHotbar(dstIndex)
                ? this.oneSwap(key, dstIndex, syncId)
                : this.moveSlotToSlot(key, syncId, SlotUtils.indexToId(dstIndex));
        }
    }

    private boolean oneSwap(int key, int button, int slotId) {
        if (button >= 0 && slotId >= 0 && !slotItem(slotId).isEmpty()) {
            this.beginJob(key, slotItem(slotId).getItem());
            this.addStep(button, slotId, 0);
            this.advanceJob();
            return true;
        } else {
            return false;
        }
    }

    private boolean moveSlotToSlot(int key, int srcId, int dstId) {
        if (srcId >= 0 && dstId >= 0) {
            ItemStack moving = slotItem(srcId);
            if (moving.isEmpty()) {
                return false;
            } else if (mode() == InventoryLayout.RestockMode.CLICK) {
                this.beginJob(key, moving.getItem());
                this.addStep(-1, srcId, 0);
                this.addStep(-1, dstId, 1);
                this.addStep(-1, srcId, 3);
                this.advanceJob();
                return true;
            } else {
                int h = this.scratchHotbar();
                if (h == -1) {
                    return false;
                } else {
                    boolean restore = !inv(h).isEmpty() || !slotItem(dstId).isEmpty();
                    this.beginJob(key, moving.getItem());
                    this.addStep(h, srcId, 0);
                    this.addStep(h, dstId, 2);
                    if (restore) {
                        this.addStep(h, srcId, 0);
                    }

                    this.advanceJob();
                    return true;
                }
            }
        } else {
            return false;
        }
    }

    private void beginJob(int key, Item item) {
        this.jobKey = key;
        this.jobItem = item;
        this.stepCount = 0;
        this.stepAt = 0;
        this.looked = false;
    }

    private void addStep(int button, int slotId, int need) {
        this.stepButton[this.stepCount] = button;
        this.stepSlot[this.stepCount] = slotId;
        this.stepNeed[this.stepCount] = need;
        this.stepCount++;
    }

    private boolean blocked(int key) {
        return this.attempts.getOrDefault(key, 0) >= 4;
    }

    private int scratchHotbar() {
        int selected = MeteorClient.mc.player.getInventory().getSelectedSlot();
        int spare = -1;
        int any = -1;

        for (int i = 0; i <= 8; i++) {
            if (i != selected) {
                ItemStack stack = inv(i);
                if (stack.isEmpty()) {
                    return i;
                }

                if (!this.containerRefuses(stack)) {
                    if (spare == -1 && this.layout[i] == null) {
                        spare = i;
                    }

                    if (any == -1) {
                        any = i;
                    }
                }
            }
        }

        return spare != -1 ? spare : any;
    }

    private boolean closeContainer() {
        if (this.menu != MeteorClient.mc.player.currentScreenHandler || !this.menu.getCursorStack().isEmpty() || !InventoryAutomation.get().clean()) {
            return false;
        } else if (ContainerSession.closeExact(this.menu)) {
            return true;
        } else {
            this.abort("container close was cancelled locally; the container stays open");
            return false;
        }
    }

    private void enterArmorPhase(boolean containerCompleted) {
        if (InventoryTweaksConfigHolder.restockArmor() && this.armorEquipPending()) {
            if (containerCompleted && MeteorClient.mc.player.currentScreenHandler == this.menu && this.menu != MeteorClient.mc.player.playerScreenHandler) {
                if (InventoryTweaksConfigHolder.restockAutoClose()) {
                    if (!this.closeContainer()) {
                        return;
                    }

                    this.timer = verifyDelay();
                } else {
                    msg(Lang.tr("Container part done - close it to equip your armor."));
                }
            }

            this.phase = InventoryLayout.Phase.ARMOR;
            this.pass = 0;
            this.looked = false;
        } else {
            this.finish();
        }
    }

    private boolean planNextContainerMove() {
        int containerSlots = this.containerSlots();
        if (this.tryOffhandSwap(containerSlots)) {
            return true;
        } else if (!this.dispatchBlocked && this.phase != InventoryLayout.Phase.IDLE) {
            for (int p = 0; p <= 35; p++) {
                InventoryLayout.SavedSlot target = this.layout[p];
                int key = 0 + p;
                if (target != null && !this.isSatisfied(p) && !this.blocked(key)) {
                    int s = this.findLooseInvSource(target, p);
                    if (s != -1 && this.moveWithin(key, s, p)) {
                        return true;
                    }
                }
            }

            for (int px = 0; px <= 35; px++) {
                InventoryLayout.SavedSlot target = this.layout[px];
                int key = 100 + px;
                if (target != null && !this.isSatisfied(px) && !this.blocked(key)) {
                    int c = this.findContainerSource(target, containerSlots);
                    if (c != -1) {
                        if (this.makeRoom(px)) {
                            return true;
                        }

                        if (this.pullInto(key, c, px)) {
                            return true;
                        }
                    }
                }
            }

            for (int pxx = 0; pxx <= 35; pxx++) {
                InventoryLayout.SavedSlot target = this.layout[pxx];
                int key = 300 + pxx;
                if (target != null && this.isSatisfied(pxx) && !this.blocked(key)) {
                    ItemStack current = inv(pxx);
                    if (current.getCount() < target.count() && current.getCount() < current.getMaxCount()) {
                        int c = mode() == InventoryLayout.RestockMode.CLICK
                            ? this.findMergeSource(current, target.count(), containerSlots)
                            : this.findBiggerContainerStack(current, containerSlots);
                        if (c != -1 && this.pullInto(key, c, pxx)) {
                            return true;
                        }
                    }
                }
            }

            if (InventoryTweaksConfigHolder.restockArmor()) {
                for (int a = 36; a <= 39; a++) {
                    InventoryLayout.SavedSlot target = this.layout[a];
                    int key = 200 + a;
                    if (target != null && !this.isSatisfied(a) && !this.blocked(key) && this.findLooseInvSource(target, a) == -1) {
                        int c = this.findContainerSource(target, containerSlots);
                        if (c != -1) {
                            int e = this.findEmptyPlayerSlot();
                            if (e != -1 && this.pullInto(key, c, e)) {
                                return true;
                            }
                        }
                    }
                }
            }

            return false;
        } else {
            return false;
        }
    }

    private boolean makeRoom(int p) {
        if (!this.containerRefuses(inv(p))) {
            return false;
        } else {
            int key = 500 + p;
            if (this.blocked(key)) {
                return false;
            } else {
                int e = this.findEmptyPlayerSlot();
                return e != -1 && e != p ? this.moveWithin(key, p, e) : false;
            }
        }
    }

    private boolean containerRefuses(ItemStack outgoing) {
        return !outgoing.isEmpty()
            && open() instanceof ShulkerBoxScreenHandler
            && outgoing.getItem() instanceof BlockItem block
            && block.getBlock() instanceof ShulkerBoxBlock;
    }

    private boolean recoverCursor() {
        ItemStack carried = MeteorClient.mc.player.currentScreenHandler.getCursorStack();
        if (carried.isEmpty()) {
            return true;
        } else {
            int empty = this.findEmptyPlayerSlot();
            if (empty == -1) {
                this.abort(Lang.f("holding %s with no free slot to put it", carried.getName().getString()));
                return false;
            } else {
                this.click(menuSlotFor(empty));
                return false;
            }
        }
    }

    private boolean armorEquipPending() {
        for (int a = 36; a <= 39; a++) {
            InventoryLayout.SavedSlot target = this.layout[a];
            if (target != null && !this.isSatisfied(a) && this.findAnyInvSource(target) != -1) {
                return true;
            }
        }

        return false;
    }

    private boolean isSatisfied(int i) {
        return this.layout[i] != null && this.layout[i].matches(inv(i));
    }

    private int findLooseInvSource(InventoryLayout.SavedSlot target, int exclude) {
        for (int s = 0; s <= 35; s++) {
            if (s != exclude && !this.isSatisfied(s) && target.matches(inv(s))) {
                return s;
            }
        }

        return -1;
    }

    private int findAnyInvSource(InventoryLayout.SavedSlot target) {
        for (int s = 0; s <= 35; s++) {
            if (target.matches(inv(s))) {
                return s;
            }
        }

        return -1;
    }

    private int findContainerSource(InventoryLayout.SavedSlot target, int containerSlots) {
        int best = -1;
        int bestCount = 0;
        boolean bestEnough = false;

        for (int c = 0; c < containerSlots; c++) {
            ItemStack stack = open().getSlot(c).getStack();
            if (target.matches(stack)) {
                int count = stack.getCount();
                boolean enough = count >= target.count();
                if (best == -1 || enough && !bestEnough || enough == bestEnough && (enough ? count < bestCount : count > bestCount)) {
                    best = c;
                    bestCount = count;
                    bestEnough = enough;
                }
            }
        }

        return best;
    }

    private int findMergeSource(ItemStack current, int want, int containerSlots) {
        int deficit = Math.min(want, current.getMaxCount()) - current.getCount();
        int best = -1;
        int bestCount = 0;
        boolean bestEnough = false;

        for (int c = 0; c < containerSlots; c++) {
            ItemStack stack = open().getSlot(c).getStack();
            if (ItemStack.areItemsAndComponentsEqual(stack, current)) {
                int count = stack.getCount();
                boolean enough = count >= deficit;
                if (best == -1 || enough && !bestEnough || enough == bestEnough && (enough ? count < bestCount : count > bestCount)) {
                    best = c;
                    bestCount = count;
                    bestEnough = enough;
                }
            }
        }

        return best;
    }

    private int findBiggerContainerStack(ItemStack current, int containerSlots) {
        int best = -1;
        int bestCount = current.getCount();

        for (int c = 0; c < containerSlots; c++) {
            ItemStack stack = open().getSlot(c).getStack();
            if (ItemStack.areItemsAndComponentsEqual(stack, current) && stack.getCount() > bestCount) {
                best = c;
                bestCount = stack.getCount();
            }
        }

        return best;
    }

    private int findEmptyPlayerSlot() {
        int borrowed = -1;

        for (int i = 0; i <= 35; i++) {
            if (inv(i).isEmpty()) {
                if (this.layout[i] == null) {
                    return i;
                }

                if (borrowed == -1) {
                    borrowed = i;
                }
            }
        }

        return borrowed;
    }

    private void finish() {
        InventoryAutomation.get().release(this);
        this.phase = InventoryLayout.Phase.IDLE;
        this.menu = null;
        this.restockPlayer = this.restockWorld = this.restockConnection = null;
        this.endJob();
        if (MeteorClient.mc.player != null) {
            Map<Item, Integer> missing = new LinkedHashMap<>();

            for (int i = 0; i < 41; i++) {
                InventoryLayout.SavedSlot target = this.layout[i];
                if (target != null) {
                    ItemStack current = inv(i);
                    int have = target.matches(current) ? current.getCount() : 0;
                    if (have < target.count()) {
                        missing.merge(target.item(), target.count() - have, Integer::sum);
                    }
                }
            }

            if (missing.isEmpty()) {
                msg(Lang.tr("Restock complete - inventory matches the layout."));
            } else {
                StringBuilder sb = new StringBuilder(Lang.tr("Restock done, still missing: "));
                boolean first = true;

                for (Entry<Item, Integer> e : missing.entrySet()) {
                    if (!first) {
                        sb.append(", ");
                    }

                    first = false;
                    sb.append(e.getValue()).append("x ").append(new ItemStack((ItemConvertible)e.getKey()).getName().getString());
                }

                msg(sb.toString());
            }
        }
    }

    private void abort(String reason) {
        InventoryAutomation.get().release(this);
        this.phase = InventoryLayout.Phase.IDLE;
        this.menu = null;
        this.restockPlayer = this.restockWorld = this.restockConnection = null;
        this.endJob();
        msg(Lang.f("Restock aborted - %s.", Lang.tr(reason)));
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        InventoryAutomation.get().release(this);
        this.phase = InventoryLayout.Phase.IDLE;
        this.menu = null;
        this.restockPlayer = this.restockWorld = this.restockConnection = null;
        this.endJob();
    }

    private static InventoryLayout.RestockMode mode() {
        return InventoryTweaksConfigHolder.restockMode();
    }

    private static int clickDelay() {
        return BepSettings.containerClickDelay();
    }

    private static int verifyDelay() {
        return Math.max(clickDelay(), InventoryTweaksConfigHolder.restockVerify());
    }

    private static ItemStack carried() {
        return MeteorClient.mc.player.currentScreenHandler.getCursorStack();
    }

    private static ItemStack inv(int i) {
        return MeteorClient.mc.player.getInventory().getStack(i);
    }

    private static ItemStack slotItem(int slotId) {
        ScreenHandler open = MeteorClient.mc.player.currentScreenHandler;
        return slotId >= 0 && slotId < open.slots.size() ? open.getSlot(slotId).getStack() : ItemStack.EMPTY;
    }

    private static void msg(String text) {
        MsgUtil.sendModuleMsg(text, "inventory-layout");
    }

    public NbtCompound toTag() {
        NbtCompound tag = new NbtCompound();
        NbtList list = new NbtList();

        for (int i = 0; i < 41; i++) {
            InventoryLayout.SavedSlot slot = this.layout[i];
            if (slot != null) {
                NbtCompound t = new NbtCompound();
                t.putInt("slot", i);
                t.putString("item", Registries.ITEM.getId(slot.item()).toString());
                t.putInt("count", slot.count());
                if (slot.potion() != null) {
                    t.putString("potion", slot.potion());
                }

                if (slot.flight() != -1) {
                    t.putInt("flight", slot.flight());
                }

                list.add(t);
            }
        }

        tag.put("slots", list);
        return tag;
    }

    public InventoryLayout fromTag(NbtCompound tag) {
        Arrays.fill(this.layout, null);

        for (NbtElement element : tag.getListOrEmpty("slots")) {
            if (element instanceof NbtCompound t) {
                int slot = t.getInt("slot", -1);
                if (slot >= 0 && slot < 41) {
                    Identifier id = Identifier.tryParse(t.getString("item", ""));
                    if (id != null && Registries.ITEM.containsId(id)) {
                        this.layout[slot] = new InventoryLayout.SavedSlot(
                            (Item)Registries.ITEM.get(id),
                            Math.max(1, t.getInt("count", 1)),
                            t.getString("potion", null),
                            t.getInt("flight", -1)
                        );
                    }
                }
            }
        }

        return this;
    }

    private static enum Phase {
        IDLE,
        CONTAINER,
        ARMOR;

        private Phase() {
        }
    }

    public static enum RestockMode {
        SWAP("Swap"),
        CLICK("Click");

        private final String title;

        private RestockMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return this.title;
        }
    }

    private record SavedSlot(Item item, int count, String potion, int flight) {
        static InventoryLayout.SavedSlot of(ItemStack stack) {
            return stack.isEmpty() ? null : new InventoryLayout.SavedSlot(stack.getItem(), stack.getCount(), potionId(stack), flightDuration(stack));
        }

        boolean matches(ItemStack stack) {
            return !stack.isEmpty()
                && stack.isOf(this.item)
                && Objects.equals(this.potion, potionId(stack))
                && this.flight == flightDuration(stack);
        }

        private static String potionId(ItemStack stack) {
            PotionContentsComponent contents = (PotionContentsComponent)stack.get(DataComponentTypes.POTION_CONTENTS);
            return contents == null ? null : contents.potion().flatMap(h -> h.getKey()).map(k -> k.getValue().toString()).orElse(null);
        }

        private static int flightDuration(ItemStack stack) {
            FireworksComponent fireworks = (FireworksComponent)stack.get(DataComponentTypes.FIREWORKS);
            return fireworks == null ? -1 : fireworks.flightDuration();
        }
    }
}
