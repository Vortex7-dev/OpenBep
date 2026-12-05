package bep.hax.modules;

import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.util.InventoryManager;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;

final class AutoRegearEquipmentExchange {
    private static final int CHEST_SLOT = 6;
    private final LocalPlayer player = MeteorClient.mc.player;
    private final ClientLevel level = MeteorClient.mc.level;
    private final InventoryMenu menu = this.player.inventoryMenu;
    private final int sourceSlot;
    private ItemStack incoming;
    private ItemStack outgoing;
    private int step;
    private int delay;
    private String failure;

    AutoRegearEquipmentExchange(int inventorySlot) {
        this.sourceSlot = menuSlot(inventorySlot);
        this.incoming = this.sourceSlot < 0 ? ItemStack.EMPTY : this.menu.getSlot(this.sourceSlot).getItem().copy();
        this.outgoing = this.menu.getSlot(6).getItem().copy();
    }

    AutoRegearEquipmentExchange.Result tick() {
        if (this.failure != null) {
            return AutoRegearEquipmentExchange.Result.FAILED;
        } else if (MeteorClient.mc.player != this.player
            || MeteorClient.mc.level != this.level
            || !this.player.isAlive()
            || this.player.containerMenu != this.menu) {
            return this.fail("Player or inventory menu changed during the equipment exchange.");
        } else if (this.sourceSlot >= 0 && !this.incoming.isEmpty()) {
            ItemStack chest = this.menu.getSlot(6).getItem();
            if (this.step < 2 && equipmentMatches(chest, this.outgoing)) {
                this.outgoing = chest.copy();
            }

            if (this.step >= 2 && equipmentMatches(chest, this.incoming)) {
                this.incoming = chest.copy();
            }

            if (!matches(
                this.step,
                this.menu.getSlot(this.sourceSlot).getItem(),
                this.menu.getSlot(6).getItem(),
                this.menu.getCarried(),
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
                    || this.menu.getSlot(this.sourceSlot).mayPickup(this.player)
                        && this.menu.getSlot(6).mayPickup(this.player)
                        && this.menu.getSlot(6).mayPlace(this.incoming)
                        && (this.outgoing.isEmpty() || this.menu.getSlot(this.sourceSlot).mayPlace(this.outgoing))) {
                    if (!DeepSwapManager.getInstance().reserveInventoryClick(false)) {
                        return AutoRegearEquipmentExchange.Result.WAITING;
                    } else {
                        int slot = this.step == 1 ? 6 : this.sourceSlot;
                        ItemStack beforeSlot = this.menu.getSlot(slot).getItem().copy();
                        ItemStack beforeCursor = this.menu.getCarried().copy();
                        if (!InventoryManager.getInstance().click(this.menu, slot, 0, ContainerInput.PICKUP)) {
                            if (MeteorClient.mc.player == this.player && this.player.containerMenu == this.menu) {
                                this.menu.getSlot(slot).setByPlayer(beforeSlot);
                                this.menu.setCarried(beforeCursor);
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
        if (actual.isDamageableItem() && expected.isDamageableItem()) {
            ItemStack copy = actual.copy();
            copy.setDamageValue(expected.getDamageValue());
            return ItemStack.matches(copy, expected);
        } else {
            return ItemStack.matches(actual, expected);
        }
    }

    static boolean matches(int step, ItemStack source, ItemStack chest, ItemStack cursor, ItemStack incoming, ItemStack outgoing) {
        return switch (step) {
            case 0 -> cursor.isEmpty() && ItemStack.matches(source, incoming) && ItemStack.matches(chest, outgoing);
            case 1 -> source.isEmpty() && ItemStack.matches(cursor, incoming) && ItemStack.matches(chest, outgoing);
            case 2 -> source.isEmpty() && ItemStack.matches(cursor, outgoing) && ItemStack.matches(chest, incoming);
            case 3 -> cursor.isEmpty() && ItemStack.matches(source, outgoing) && ItemStack.matches(chest, incoming);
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
