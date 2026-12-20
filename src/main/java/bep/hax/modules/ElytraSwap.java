package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.managers.DeepSwapManager;
import bep.hax.managers.SwapManager;
import bep.hax.util.ChestPieces;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.ChestSwapReconciler;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class ElytraSwap extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Integer> durabilityThreshold = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("Durability Threshold")).description("Swap elytra when durability drops below this value."))
                    .defaultValue(10))
                .min(1)
                .max(100)
                .sliderRange(1, 50)
                .build()
        );
    private final Setting<Boolean> onlyWhileFlying = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("Only While Flying"))
                        .description("Only swap elytras while actively flying."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> pauseInInventory = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("Pause In Inventory"))
                        .description("Don't swap while inventory is open to prevent desync."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> swapCooldown = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("Swap Cooldown")).description("Ticks to wait after swapping before checking again."))
                    .defaultValue(100))
                .min(20)
                .max(200)
                .sliderRange(20, 200)
                .build()
        );
    private final Setting<Integer> stageDelay = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("Stage Delay"))
                        .description("Minimum ticks between swap stages; blocked actions wait until they can run."))
                    .defaultValue(8))
                .min(3)
                .max(20)
                .sliderRange(3, 20)
                .build()
        );
    private final Setting<Boolean> notifySwap = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("Notify Swap"))
                        .description("Send a chat message when swapping elytras."))
                    .defaultValue(true))
                .build()
        );
    private final SettingGroup sgCombat = this.settings.createGroup("Combat Protection");
    private final Setting<Boolean> swapOnHit = this.sgCombat
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("Swap On Hit"))
                        .description("Automatically swap elytra to chestplate when hit by an entity."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> hitProtectionDuration = this.sgCombat
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("Protection Duration"))
                            .description("Ticks to keep chestplate equipped after being hit."))
                        .defaultValue(60))
                    .min(20)
                    .max(200)
                    .sliderRange(20, 200)
                    .visible(this.swapOnHit::get))
                .build()
        );
    private final Setting<Boolean> autoSwapBack = this.sgCombat
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("Auto Swap Back"))
                            .description("Automatically swap back to elytra after protection duration."))
                        .defaultValue(true))
                    .visible(this.swapOnHit::get))
                .build()
        );
    private int cooldownTimer = 0;
    private boolean needsSwap = false;
    private int swapStage = 0;
    private int stageTimer = 0;
    private int targetSlot = -1;
    private int newElytraOriginalSlot = -1;
    private int hotbarSlotUsed = -1;
    private ItemStack hotbarOriginalItem = ItemStack.EMPTY;
    private ItemStack equipmentToEquip = ItemStack.EMPTY;
    private ItemStack equipmentTakenOff = ItemStack.EMPTY;
    private Object swapPlayer;
    private Object swapWorld;
    private boolean protectionActive = false;
    private int protectionTimer = 0;
    private int lastHurtTime = 0;
    private boolean needsChestplateSwap = false;
    private int chestplateSwapStage = 0;
    private int chestplateSlot = -1;
    private ItemStack storedElytra = ItemStack.EMPTY;

    public ElytraSwap() {
        super(Bep.HUNT_CATEGORY, "ElytraSwap", "Automatically swaps elytras when they reach low durability.");
    }

    public void onActivate() {
        this.resetSwapState();
    }

    public void onDeactivate() {
        this.resetSwapState();
        this.swapPlayer = this.swapWorld = null;
    }

    private void resetSwapState() {
        SwapManager.getInstance().releaseNow(this);
        DeepSwapManager.getInstance().restoreNow(this);
        this.cooldownTimer = 0;
        this.needsSwap = false;
        this.swapStage = 0;
        this.stageTimer = 0;
        this.targetSlot = -1;
        this.newElytraOriginalSlot = -1;
        this.hotbarSlotUsed = -1;
        this.hotbarOriginalItem = ItemStack.EMPTY;
        this.equipmentToEquip = ItemStack.EMPTY;
        this.equipmentTakenOff = ItemStack.EMPTY;
        this.swapPlayer = this.mc.player;
        this.swapWorld = this.mc.level;
        this.protectionActive = false;
        this.protectionTimer = 0;
        this.lastHurtTime = 0;
        this.needsChestplateSwap = false;
        this.chestplateSwapStage = 0;
        this.chestplateSlot = -1;
        this.storedElytra = ItemStack.EMPTY;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.resetSwapState();
        this.swapPlayer = this.swapWorld = null;
    }

    @EventHandler(
        priority = -200
    )
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.level != null) {
            if (this.swapPlayer == this.mc.player
                && this.swapWorld == this.mc.level
                && this.mc.player.isAlive()
                && !this.mc.player.isSpectator()) {
                if (this.newElytraOriginalSlot >= 9) {
                    DeepSwapManager.getInstance().scheduleRestore(this, (Integer)this.stageDelay.get() + 2);
                }

                if (!(Boolean)this.pauseInInventory.get() || this.mc.player.containerMenu == this.mc.player.inventoryMenu) {
                    if (!ChestSwapGlide.ownsChestSlot() && ChestSwapReconciler.get().ready()) {
                        if (this.needsSwap) {
                            this.processSwapStages();
                        } else if (this.needsChestplateSwap) {
                            if ((Boolean)this.swapOnHit.get() && this.mc.player.hurtTime > this.lastHurtTime) {
                                this.protectionTimer = (Integer)this.hitProtectionDuration.get();
                            }

                            this.lastHurtTime = this.mc.player.hurtTime;
                            this.processChestplateSwap();
                        } else {
                            if ((Boolean)this.swapOnHit.get()) {
                                this.handleCombatProtection();
                            } else if (this.protectionActive || this.needsChestplateSwap) {
                                this.resetSwapState();
                            }

                            if (this.cooldownTimer > 0) {
                                this.cooldownTimer--;
                            } else {
                                ItemStack chestItem = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
                                if (!this.protectionActive) {
                                    if (chestItem.getItem().equals(Items.ELYTRA)) {
                                        if (!(Boolean)this.onlyWhileFlying.get() || this.mc.player.isFallFlying()) {
                                            int currentDurability = chestItem.getMaxDamage() - chestItem.getDamageValue();
                                            if (currentDurability <= (Integer)this.durabilityThreshold.get()) {
                                                this.initiateSwap();
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                this.resetSwapState();
            }
        }
    }

    private void initiateSwap() {
        int bestSlot = -1;
        int bestDurability = (Integer)this.durabilityThreshold.get();

        for (int i = 0; i < 36; i++) {
            ItemStack stack = this.mc.player.getInventory().getItem(i);
            if (stack.getItem().equals(Items.ELYTRA)) {
                int durability = stack.getMaxDamage() - stack.getDamageValue();
                if (durability > bestDurability) {
                    bestDurability = durability;
                    bestSlot = i;
                }
            }
        }

        if (bestSlot != -1) {
            this.targetSlot = bestSlot;
            this.needsSwap = true;
            this.swapStage = 1;
            this.stageTimer = 0;
        }
    }

    private void processSwapStages() {
        if (++this.stageTimer >= (Integer)this.stageDelay.get()) {
            switch (this.swapStage) {
                case 1:
                    if (!this.mc.player.getInventory().getItem(this.targetSlot).is(Items.ELYTRA)) {
                        this.cancelSwap("The replacement elytra moved before it could be staged.");
                        return;
                    }

                    int staged = this.stageEquipment(this.targetSlot);
                    if (staged < 0) {
                        return;
                    }

                    this.targetSlot = staged;
                    this.swapStage = 2;
                    this.stageTimer = 0;
                    break;
                case 2:
                    if (!this.equipStaged(this.targetSlot)) {
                        return;
                    }

                    this.swapStage = 3;
                    this.stageTimer = 0;
                    break;
                case 3:
                    if (!this.restoreEquipment()) {
                        return;
                    }

                    if ((Boolean)this.notifySwap.get()) {
                        ItemStack newChest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
                        if (newChest.is(Items.ELYTRA)) {
                            int newDurability = newChest.getMaxDamage() - newChest.getDamageValue();
                            this.info("Swapped to elytra with %s durability", new Object[]{newDurability});
                        }
                    }

                    this.needsSwap = false;
                    this.swapStage = 0;
                    this.stageTimer = 0;
                    this.targetSlot = -1;
                    this.cooldownTimer = (Integer)this.swapCooldown.get();
            }
        }
    }

    private int stageEquipment(int slot) {
        ItemStack equipment = this.mc.player.getInventory().getItem(slot);
        if (!ChestPieces.isChestEquippable(equipment)) {
            this.cancelSwap("The equipment moved before it could be staged.");
            return -1;
        } else {
            int hotbar = slot < 9 ? slot : this.stagingSlot();
            if (hotbar < 0) {
                return -1;
            } else {
                ItemStack wanted = equipment.copy();
                if (slot >= 9) {
                    DeepSwapManager deep = DeepSwapManager.getInstance();
                    if (!deep.stageEquipment(
                        this, slot, 35, (Integer)this.stageDelay.get() + 2, false, hotbar, this.mc.player.getItemBySlot(EquipmentSlot.CHEST)
                    )) {
                        return -1;
                    }

                    hotbar = deep.stagedSlot(this);
                    if (hotbar < 0) {
                        return -1;
                    }
                }

                this.newElytraOriginalSlot = slot;
                this.hotbarSlotUsed = hotbar;
                this.hotbarOriginalItem = slot >= 9 ? this.mc.player.getInventory().getItem(slot).copy() : ItemStack.EMPTY;
                this.equipmentToEquip = wanted;
                return hotbar;
            }
        }
    }

    private int stagingSlot() {
        int fallback = -1;

        for (int slot = 0; slot < 9; slot++) {
            if (EquipmentInventorySwap.available(this, slot)) {
                ItemStack stack = this.mc.player.getInventory().getItem(slot);
                if (stack.isEmpty() || !this.isEssentialItem(stack)) {
                    return slot;
                }

                if (fallback < 0) {
                    fallback = slot;
                }
            }
        }

        return fallback;
    }

    private boolean equipStaged(int slot) {
        ChestSwapReconciler equipment = ChestSwapReconciler.get();
        if (!equipment.ready()) {
            return false;
        } else if (!ItemStack.matches(this.mc.player.getInventory().getItem(slot), this.equipmentToEquip)) {
            this.cancelSwap("The staged equipment changed; the swap was stopped.");
            return false;
        } else if (this.mc.gameMode != null && this.mc.getConnection() != null && !this.mc.player.isUsingItem()) {
            if (!ChestSwapReconciler.canEquip(this.mc.player.getInventory().getItem(slot))) {
                this.cancelSwap("The equipment cannot be put on in the current state; the swap was stopped.");
                return false;
            } else {
                SwapManager swap = SwapManager.getInstance();
                if (!swap.isActionConflictTick() && swap.hold(this, slot, 35, true, 2)) {
                    this.equipmentTakenOff = this.mc.player.getItemBySlot(EquipmentSlot.CHEST).copy();

                    boolean var4;
                    try {
                        var4 = swap.actAsHeld(slot, () -> {
                            if (equipment.swap(InteractionHand.MAIN_HAND, message -> this.warning(message, new Object[0])) < 0) {
                                return false;
                            } else {
                                DeepSwapManager.getInstance().equipmentUsed(this, this.equipmentTakenOff);
                                this.mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                                return true;
                            }
                        });
                    } finally {
                        swap.scheduleRelease(this, 1);
                    }

                    return var4;
                } else {
                    return false;
                }
            }
        } else {
            return false;
        }
    }

    private boolean restoreEquipment() {
        if (!ChestSwapReconciler.get().ready()) {
            return false;
        } else {
            DeepSwapManager deep = DeepSwapManager.getInstance();
            if (this.newElytraOriginalSlot >= 9 && !deep.hasStage(this)) {
                if (ItemStack.matches(this.mc.player.getInventory().getItem(this.hotbarSlotUsed), this.hotbarOriginalItem)
                    && ItemStack.matchesIgnoringComponents(
                        this.mc.player.getInventory().getItem(this.newElytraOriginalSlot),
                        this.equipmentTakenOff,
                        type -> type == DataComponents.DAMAGE
                    )
                    && returnedDurabilityMatches(
                        this.mc.player.getInventory().getItem(this.newElytraOriginalSlot).getDamageValue(), this.equipmentTakenOff.getDamageValue()
                    )
                    && ItemStack.matchesIgnoringComponents(
                        this.mc.player.getItemBySlot(EquipmentSlot.CHEST), this.equipmentToEquip, type -> type == DataComponents.DAMAGE
                    )) {
                    this.clearEquipmentStage();
                    return true;
                } else {
                    this.cancelSwap("The staged inventory changed; restoration could not be verified.");
                    return false;
                }
            } else {
                ItemStack returned = this.mc.player.getInventory().getItem(this.hotbarSlotUsed);
                if (!ItemStack.matchesIgnoringComponents(
                        this.mc.player.getItemBySlot(EquipmentSlot.CHEST), this.equipmentToEquip, type -> type == DataComponents.DAMAGE
                    )
                    || !ItemStack.matchesIgnoringComponents(returned, this.equipmentTakenOff, type -> type == DataComponents.DAMAGE)
                    || !returnedDurabilityMatches(returned.getDamageValue(), this.equipmentTakenOff.getDamageValue())) {
                    this.cancelSwap("The equipped or returned item changed; inventory restoration was stopped.");
                    return false;
                } else if (this.newElytraOriginalSlot < 9) {
                    this.clearEquipmentStage();
                    return true;
                } else if (!ItemStack.matches(this.mc.player.getInventory().getItem(this.newElytraOriginalSlot), this.hotbarOriginalItem)) {
                    this.cancelSwap("The displaced hotbar stack moved; inventory restoration was stopped.");
                    return false;
                } else {
                    deep.restoreNow(this);
                    return false;
                }
            }
        }
    }

    private void clearEquipmentStage() {
        this.newElytraOriginalSlot = this.hotbarSlotUsed = -1;
        this.hotbarOriginalItem = this.equipmentToEquip = this.equipmentTakenOff = ItemStack.EMPTY;
    }

    static boolean returnedDurabilityMatches(int returnedDamage, int wornDamage) {
        return returnedDamage >= wornDamage;
    }

    private void cancelSwap(String reason) {
        this.warning(reason, new Object[0]);
        this.resetSwapState();
    }

    private boolean isEssentialItem(ItemStack stack) {
        return stack.getItem().equals(Items.TOTEM_OF_UNDYING)
            || stack.getItem().equals(Items.GOLDEN_APPLE)
            || stack.getItem().equals(Items.ENCHANTED_GOLDEN_APPLE)
            || stack.getItem().equals(Items.ENDER_PEARL)
            || stack.getItem().equals(Items.CHORUS_FRUIT);
    }

    private void handleCombatProtection() {
        if (this.mc.player != null) {
            if (this.mc.player.hurtTime > 0 && this.mc.player.hurtTime > this.lastHurtTime) {
                this.lastHurtTime = this.mc.player.hurtTime;
                ItemStack chestItem = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
                if (chestItem.getItem().equals(Items.ELYTRA) && !this.protectionActive) {
                    int bestChestplate = this.findBestChestplate();
                    if (bestChestplate != -1) {
                        this.storedElytra = chestItem.copy();
                        this.chestplateSlot = bestChestplate;
                        this.needsChestplateSwap = true;
                        this.chestplateSwapStage = 1;
                        this.stageTimer = 0;
                        this.protectionActive = true;
                        this.protectionTimer = (Integer)this.hitProtectionDuration.get();
                        if ((Boolean)this.notifySwap.get()) {
                            this.info("Swapping to chestplate for protection!", new Object[0]);
                        }
                    }
                } else if (this.protectionActive) {
                    this.protectionTimer = (Integer)this.hitProtectionDuration.get();
                }
            }

            if (this.mc.player.hurtTime < this.lastHurtTime) {
                this.lastHurtTime = this.mc.player.hurtTime;
            }

            if (this.needsChestplateSwap) {
                this.processChestplateSwap();
            } else {
                if (this.protectionActive && !this.needsChestplateSwap) {
                    this.protectionTimer--;
                    if (this.protectionTimer <= 0) {
                        ItemStack chestItem = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
                        if (!protectionOver((Boolean)this.autoSwapBack.get(), chestItem.getItem().equals(Items.ELYTRA))
                            && !this.storedElytra.isEmpty()) {
                            int elytraSlot = this.findStoredElytra();
                            if (elytraSlot != -1) {
                                this.chestplateSlot = elytraSlot;
                                this.needsChestplateSwap = true;
                                this.chestplateSwapStage = 1;
                                this.stageTimer = 0;
                                if ((Boolean)this.notifySwap.get()) {
                                    this.info("Protection period ended, swapping back to elytra.", new Object[0]);
                                }
                            } else {
                                this.protectionActive = false;
                                this.storedElytra = ItemStack.EMPTY;
                            }
                        } else {
                            this.protectionActive = false;
                            this.storedElytra = ItemStack.EMPTY;
                        }
                    }
                }
            }
        }
    }

    static boolean protectionOver(boolean autoSwapBack, boolean wearingElytra) {
        return !autoSwapBack || wearingElytra;
    }

    private void processChestplateSwap() {
        if (++this.stageTimer >= (Integer)this.stageDelay.get()) {
            switch (this.chestplateSwapStage) {
                case 1:
                    int staged = this.stageEquipment(this.chestplateSlot);
                    if (staged < 0) {
                        return;
                    }

                    this.chestplateSlot = staged;
                    this.chestplateSwapStage = 2;
                    this.stageTimer = 0;
                    break;
                case 2:
                    if (!this.equipStaged(this.chestplateSlot)) {
                        return;
                    }

                    this.chestplateSwapStage = 3;
                    this.stageTimer = 0;
                    break;
                case 3:
                    if (!this.restoreEquipment()) {
                        return;
                    }

                    this.needsChestplateSwap = false;
                    this.chestplateSwapStage = 0;
                    this.stageTimer = 0;
                    this.chestplateSlot = -1;
                    ItemStack chestItem = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
                    if (chestItem.is(Items.ELYTRA)) {
                        this.protectionActive = false;
                        this.storedElytra = ItemStack.EMPTY;
                    }
            }
        }
    }

    private int findBestChestplate() {
        return ChestPieces.bestPiece(false, 0, 36, slot -> false);
    }

    private int findStoredElytra() {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = this.mc.player.getInventory().getItem(i);
            if (stack.getItem().equals(Items.ELYTRA) && Math.abs(stack.getDamageValue() - this.storedElytra.getDamageValue()) <= 5) {
                return i;
            }
        }

        for (int ix = 0; ix < 36; ix++) {
            ItemStack stack = this.mc.player.getInventory().getItem(ix);
            if (stack.getItem().equals(Items.ELYTRA)) {
                return ix;
            }
        }

        return -1;
    }
}
