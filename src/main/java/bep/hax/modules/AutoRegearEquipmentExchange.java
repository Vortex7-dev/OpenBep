package bep.hax.modules;

import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.util.InventoryManager;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.network.ClientPlayerEntity;

final class AutoRegearEquipmentExchange {
    private static final int CHEST_SLOT = 6;
    private final ClientPlayerEntity player = MeteorClient.mc.player;
    private final ClientWorld level = MeteorClient.mc.world;
    private final PlayerScreenHandler menu = this.player.playerScreenHandler;
    private final int sourceSlot;
    private ItemStack incoming;
    private ItemStack outgoing;
    private int step;
    private int delay;
    private String failure;

    AutoRegearEquipmentExchange(int inventorySlot) {
        this.sourceSlot = menuSlot(inventorySlot);
        this.incoming = this.sourceSlot < 0 ? ItemStack.EMPTY : this.menu.getSlot(this.sourceSlot).getStack().copy();
        this.outgoing = this.menu.getSlot(6).getStack().copy();
    }

    AutoRegearEquipmentExchange.Result tick() {
        if (this.failure != null) {
            return AutoRegearEquipmentExchange.Result.FAILED;
        } else if (MeteorClient.mc.player != this.player
            || MeteorClient.mc.world != this.level
            || !this.player.isAlive()
            || this.player.currentScreenHandler != this.menu) {
            return this.fail("Player or inventory menu changed during the equipment exchange.");
        } else if (this.sourceSlot >= 0 && !this.incoming.isEmpty()) {
            ItemStack chest = this.menu.getSlot(6).getStack();
            if (this.step < 2 && equipmentMatches(chest, this.outgoing)) {
                this.outgoing = chest.copy();
            }

            if (this.step >= 2 && equipmentMatches(chest, this.incoming)) {
                this.incoming = chest.copy();
            }

            if (!matches(
                this.step,
                this.menu.getSlot(this.sourceSlot).getStack(),
                this.menu.getSlot(6).getStack(),
                this.menu.getCursorStack(),
                this.incoming,
                this.outgoing
            )) {
                return this.fail("Equipment slots or cursor changed during the exchange.");
            } else if (this.delay > 0) {
                this.delay--;
                return AutoRegearEquipmentExchange.Result.WAITING;
            } else if (this.step == 3) {
                return AutoRegearEquipmentExchange.Result.COMPLETE;
            } else if (this.step == 2 && this.outgoing.isEmpty()) {
                this.step = 3;
                return AutoRegearEquipmentExchange.Result.WAITING;
            } else if (!this.player.isUsingItem() && InventoryManager.getInstance().inventoryClickClean()) {
                if (this.step >= 2
                    || this.menu.getSlot(this.sourceSlot).canTakeItems(this.player)
                        && this.menu.getSlot(6).canTakeItems(this.player)
                        && this.menu.getSlot(6).canInsert(this.incoming)
                        && (this.outgoing.isEmpty() || this.menu.getSlot(this.sourceSlot).canInsert(this.outgoing))) {
                    if (!DeepSwapManager.getInstance().reserveInventoryClick(false)) {
                        return AutoRegearEquipmentExchange.Result.WAITING;
                    } else {
                        int slot = this.step == 1 ? 6 : this.sourceSlot;
                        ItemStack beforeSlot = this.menu.getSlot(slot).getStack().copy();
                        ItemStack beforeCursor = this.menu.getCursorStack().copy();
                        if (!InventoryManager.getInstance().click(this.menu, slot, 0, SlotActionType.PICKUP)) {
                            if (MeteorClient.mc.player == this.player && this.player.currentScreenHandler == this.menu) {
                                this.menu.getSlot(slot).setStack(beforeSlot);
                                this.menu.setCursorStack(beforeCursor);
                            }

                            return this.fail("Equipment click was not dispatched.");
                        } else {
                            this.step++;
                            this.delay = Math.max(1, BepSettings.containerClickDelay());
                            return AutoRegearEquipmentExchange.Result.WAITING;
                        }
                    }
                } else {
                    return this.fail("Equipment cannot be exchanged in these slots.");
                }
            } else {
                return AutoRegearEquipmentExchange.Result.WAITING;
            }
        } else {
            return this.fail("Equipment source is unavailable.");
        }
    }

    String failure() {
        return this.failure;
    }

    private AutoRegearEquipmentExchange.Result fail(String reason) {
        this.failure = reason;
        return AutoRegearEquipmentExchange.Result.FAILED;
    }

    static int menuSlot(int inventorySlot) {
        if (inventorySlot >= 0 && inventorySlot < 9) {
            return inventorySlot + 36;
        } else if (inventorySlot >= 9 && inventorySlot < 36) {
            return inventorySlot;
        } else {
            return inventorySlot == 40 ? 45 : -1;
        }
    }

    static boolean equipmentMatches(ItemStack actual, ItemStack expected) {
        if (actual.isDamageable() && expected.isDamageable()) {
            ItemStack copy = actual.copy();
            copy.setDamage(expected.getDamage());
            return ItemStack.areEqual(copy, expected);
        } else {
            return ItemStack.areEqual(actual, expected);
        }
    }

    static boolean matches(int step, ItemStack source, ItemStack chest, ItemStack cursor, ItemStack incoming, ItemStack outgoing) {
        return switch (step) {
            case 0 -> cursor.isEmpty() && ItemStack.areEqual(source, incoming) && ItemStack.areEqual(chest, outgoing);
            case 1 -> source.isEmpty() && ItemStack.areEqual(cursor, incoming) && ItemStack.areEqual(chest, outgoing);
            case 2 -> source.isEmpty() && ItemStack.areEqual(cursor, outgoing) && ItemStack.areEqual(chest, incoming);
            case 3 -> cursor.isEmpty() && ItemStack.areEqual(source, outgoing) && ItemStack.areEqual(chest, incoming);
            default -> false;
        };
    }

    static enum Result {
        WAITING,
        COMPLETE,
        FAILED;

        private Result() {
        }
    }
}
