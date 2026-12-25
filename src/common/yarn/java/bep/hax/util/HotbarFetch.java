package bep.hax.util;

import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.modules.InventoryAutomation;
import java.util.function.IntConsumer;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

public final class HotbarFetch {
    private static final int FAILURE_BACKOFF_TICKS = 20;
    private final Object owner;
    private final boolean emptyOnly;
    private final IntConsumer landed;
    private int pendingSlot = -1;
    private ItemStack pendingStack = ItemStack.EMPTY;
    private int backoffUntil = Integer.MIN_VALUE;

    public HotbarFetch(Object owner, IntConsumer landed) {
        this(owner, false, landed);
    }

    public HotbarFetch(Object owner, boolean emptyOnly, IntConsumer landed) {
        this.owner = owner;
        this.emptyOnly = emptyOnly;
        this.landed = landed;
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public boolean fetch(int invSlot) {
        this.pendingSlot = -1;
        if (!this.mayClick(invSlot)) {
            return false;
        } else if (!InventoryManager.getInstance().inventoryClickClean()) {
            this.pendingSlot = invSlot;
            this.pendingStack = MeteorClient.mc.player.getInventory().getStack(invSlot).copy();
            DeepSwapManager.getInstance().requestSettleFor(this.owner);
            return false;
        } else {
            return this.click(invSlot);
        }
    }

    @EventHandler
    private void onTickPost(Post event) {
        int slot = this.pendingSlot;
        this.pendingSlot = -1;
        if (slot >= 0 && MeteorClient.mc.player != null && DeepSwapManager.getInstance().settledFor(this.owner)) {
            if (ItemStack.areEqual(MeteorClient.mc.player.getInventory().getStack(slot), this.pendingStack) && this.mayClick(slot)) {
                this.click(slot);
            }
        }
    }

    public static int room() {
        return room(false);
    }

    public static int emptyRoom() {
        return room(true);
    }

    private static int room(boolean emptyOnly) {
        if (MeteorClient.mc.player == null) {
            return -1;
        } else {
            PlayerInventory inventory = MeteorClient.mc.player.getInventory();
            int selected = BepCompat.selectedSlot(inventory);
            int pair = ChestSwapGlide.reservedPairSlot();
            DeepSwapManager deep = DeepSwapManager.getInstance();
            boolean[] empty = new boolean[9];
            boolean[] blocked = new boolean[9];

            for (int slot = 0; slot < 9; slot++) {
                ItemStack stack = inventory.getStack(slot);
                empty[slot] = stack.isEmpty();
                blocked[slot] = slot == selected
                    || slot == pair
                    || deep.heldByOther(null, slot)
                    || deep.isReservedByOther(null, slot)
                    || kept(stack)
                    || emptyOnly && !empty[slot];
            }

            return pickRoom(selected, emptyOnly ? -1 : BepSettings.inventorySwapSlot() - 1, empty, blocked);
        }
    }

    static int pickRoom(int selected, int designated, boolean[] empty, boolean[] blocked) {
        for (int slot = 0; slot < empty.length; slot++) {
            if (empty[slot] && !blocked[slot]) {
                return slot;
            }
        }

        if (designated >= 0 && designated < blocked.length && !blocked[designated]) {
            return designated;
        } else {
            int best = -1;
            int bestDistance = -1;

            for (int slotx = 0; slotx < blocked.length; slotx++) {
                if (!blocked[slotx]) {
                    int distance = Math.abs(slotx - selected);
                    if (distance >= bestDistance) {
                        best = slotx;
                        bestDistance = distance;
                    }
                }
            }

            return best;
        }
    }

    private static boolean kept(ItemStack stack) {
        return stack.isOf(Items.FIREWORK_ROCKET)
            || stack.isOf(Items.TOTEM_OF_UNDYING)
            || stack.isOf(Items.MACE)
            || ChestPieces.isGlider(stack)
            || ChestPieces.isChestEquippable(stack);
    }

    private boolean mayClick(int invSlot) {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.interactionManager != null
            && MeteorClient.mc.getNetworkHandler() != null
            && MeteorClient.mc.player.isAlive()
            && !MeteorClient.mc.player.isSpectator()) {
            if (invSlot < 0 || invSlot >= 36 || MeteorClient.mc.player.getInventory().getStack(invSlot).isEmpty()) {
                return false;
            } else if (MeteorClient.mc.player.currentScreenHandler != MeteorClient.mc.player.playerScreenHandler
                || !MeteorClient.mc.player.currentScreenHandler.getCursorStack().isEmpty()
                || MeteorClient.mc.player.isUsingItem()) {
                return false;
            } else if (TickPacer.clientTick() < this.backoffUntil || InventoryAutomation.get().owned() || !ChestSwapReconciler.get().ready()) {
                return false;
            } else {
                return !ChestSwapGlide.startOwesJump()
                        && !InventoryManager.getInstance().startAwaitsTick()
                        && !SwapManager.getInstance().isActionConflictTick()
                    ? room(this.emptyOnly) >= 0
                    : false;
            }
        } else {
            return false;
        }
    }

    private boolean click(int invSlot) {
        int room = room(this.emptyOnly);
        if (room >= 0 && DeepSwapManager.getInstance().reserveInventoryClick(false)) {
            PlayerInventory inventory = MeteorClient.mc.player.getInventory();
            ItemStack moving = inventory.getStack(invSlot).copy();
            int menuSlot = PlayerInventory.isValidHotbarIndex(invSlot) ? 36 + invSlot : invSlot;
            if (!InventoryManager.getInstance().click(MeteorClient.mc.player.playerScreenHandler, menuSlot, room, SlotActionType.SWAP)) {
                return false;
            } else if (!ItemStack.areEqual(inventory.getStack(room), moving)) {
                this.backoffUntil = TickPacer.clientTick() + 20;
                LogUtil.warn("Hotbar fetch: the click did not move the stack into hotbar slot " + (room + 1) + " - leaving the inventory alone.");
                return false;
            } else {
                this.landed.accept(room);
                return true;
            }
        } else {
            return false;
        }
    }
}
