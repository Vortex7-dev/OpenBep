package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.ChestSwapReconciler;
import bep.hax.util.InventoryManager;
import bep.hax.util.TickPacer;
import it.unimi.dsi.fastutil.ints.IntCollection;
import it.unimi.dsi.fastutil.ints.IntIterator;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.item.AxeItem;
import net.minecraft.item.ArrowItem;
import net.minecraft.item.BlockItem;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.Item;
import net.minecraft.item.HoeItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.PotionItem;
import net.minecraft.item.ShovelItem;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.component.type.FireworksComponent;
import net.minecraft.component.DataComponentTypes;

public class Replenish extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgItems = this.settings.createGroup("Items");
    private final SettingGroup sgAdvanced = this.settings.createGroup("Advanced");
    private final Setting<Integer> threshold = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("threshold")).description("Refill when stack reaches this amount.")).defaultValue(8))
                .min(1)
                .max(63)
                .sliderMin(1)
                .sliderMax(63)
                .build()
        );
    private final Setting<Boolean> pauseOnUse = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("pause-on-use"))
                        .description("Pause refilling while using items."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> smartRefill = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("smart-refill"))
                        .description("Only refill when you're about to run out completely."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Replenish.StackPreference> stackPreference = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("stack-preference"))
                        .description("Which stacks to prioritize when refilling."))
                    .defaultValue(Replenish.StackPreference.SmallStacks))
                .build()
        );
    private final Setting<Boolean> refillBlocks = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("blocks"))
                        .description("Refill building blocks."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> refillFood = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("food"))
                        .description("Refill food items."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> refillTools = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("tools"))
                        .description("Refill tools (pickaxe, axe, shovel, etc)."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> refillWeapons = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("weapons"))
                        .description("Refill weapons (sword, bow, crossbow)."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> refillProjectiles = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("projectiles"))
                        .description("Refill projectiles (arrows, fireworks)."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> refillPearls = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("ender-pearls"))
                        .description("Refill ender pearls."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> refillPotions = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("potions"))
                        .description("Refill potions."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> refillTotems = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("totems"))
                        .description("Refill totems of undying."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> refillGaps = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("golden-apples"))
                        .description("Refill golden apples."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> refillFireworks = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("fireworks"))
                        .description("Refill firework rockets."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<List<Item>> blacklist = this.sgItems
        .add(
            ((meteordevelopment.meteorclient.settings.ItemListSetting.Builder)((meteordevelopment.meteorclient.settings.ItemListSetting.Builder)new meteordevelopment.meteorclient.settings.ItemListSetting.Builder()
                        .name("blacklist"))
                    .description("Items that will never be replenished, regardless of other settings."))
                .build()
        );
    private final Setting<Boolean> useShiftClick = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("use-shift-click"))
                        .description("Use shift-click packets for faster refilling."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> maintainTool = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("maintain-tool-type"))
                        .description("Only replace tools with the same type and material."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> respectCustomNames = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("respect-custom-names"))
                        .description("Wait until custom-named items are completely empty before replacing with differently-named items."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> refillAllStackable = this.sgAdvanced
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("refill-all-stackable"))
                        .description("Refill ALL stackable items, not just specific categories."))
                    .defaultValue(true))
                .build()
        );
    private int delayTicks;
    private final ContainerSession session = new ContainerSession();
    private final Map<Integer, ItemStack> hotbarItems = new HashMap<>();
    private final int[] answeredAt = new int[36];
    private Object inventory;
    private Object world;
    private boolean clicking;

    public Replenish() {
        super(Bep.CATEGORY, "replenish", "Refills hotbar stacks and replaces exhausted items.");
    }

    public void onActivate() {
        if (this.session.closing()) {
            this.error("The previous refill is still returning its cursor. Try again in a moment.", new Object[0]);
            this.toggle();
        } else {
            this.reset();
        }
    }

    public void onDeactivate() {
        this.reset();
    }

    private void reset() {
        this.delayTicks = 0;
        this.hotbarItems.clear();
        Arrays.fill(this.answeredAt, 0);
        this.inventory = this.world = null;
        if (!this.session.closing()) {
            this.session.release();
        }
    }

    private void releaseOperation(Replenish.RefillOperation op) {
        this.session.returnCursor(op.sourceSlot);
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        this.reset();
    }

    @EventHandler
    private void onSent(Sent event) {
        if (!this.clicking && this.mc.player != null) {
            if (event.packet instanceof ClickSlotC2SPacket packet) {
                if (packet.syncId() != 0) {
                    this.hotbarItems.clear();
                } else {
                    this.forget(touchedHotbarSlots(packet.slot(), packet.button(), packet.actionType(), packet.modifiedStacks().keySet()));
                }
            } else if (event.packet instanceof PlayerActionC2SPacket packetx) {
                switch (packetx.getAction()) {
                    case DROP_ITEM:
                    case DROP_ALL_ITEMS:
                    case SWAP_ITEM_WITH_OFFHAND:
                        this.hotbarItems.remove(this.heldSlot());
                }
            }
        }
    }

    private void forget(int hotbarMask) {
        for (int slot = 0; slot < 9; slot++) {
            if ((hotbarMask & 1 << slot) != 0) {
                this.hotbarItems.remove(slot);
            }
        }
    }

    static int touchedHotbarSlots(int slotNum, int button, SlotActionType input, IntCollection changed) {
        int mask = hotbarBit(slotNum);
        IntIterator it = changed.iterator();

        while (it.hasNext()) {
            mask |= hotbarBit(it.nextInt());
        }

        if (input == SlotActionType.SWAP && button >= 0 && button < 9) {
            mask |= 1 << button;
        }

        return mask;
    }

    private static int hotbarBit(int menuSlot) {
        return menuSlot >= 36 && menuSlot < 45 ? 1 << menuSlot - 36 : 0;
    }

    private int heldSlot() {
        int server = InventoryManager.getInstance().getServerSlot();
        return PlayerInventory.isValidHotbarIndex(server) ? server : ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null && this.mc.interactionManager != null && !this.mc.player.isDead()) {
            if (this.inventory != this.mc.player.getInventory() || this.world != this.mc.world) {
                this.reset();
                this.inventory = this.mc.player.getInventory();
                this.world = this.mc.world;
            }

            this.rememberHotbar();
            if (!this.session.closing()) {
                if (this.delayTicks > 0) {
                    this.delayTicks--;
                } else {
                    Replenish.RefillOperation refill = this.plan();
                    if (refill != null) {
                        if (InventoryAutomation.get().clean() && !startOwed()) {
                            this.processRefill(refill);
                        } else {
                            DeepSwapManager.getInstance().requestSettleFor(this);
                        }
                    }
                }
            }
        } else {
            this.reset();
        }
    }

    @EventHandler
    private void onPostTick(Post event) {
        if (this.mc.player != null
            && this.mc.world != null
            && this.mc.interactionManager != null
            && !this.mc.player.isDead()
            && this.inventory == this.mc.player.getInventory()) {
            if (DeepSwapManager.getInstance().settledFor(this) && !this.session.closing() && this.delayTicks <= 0 && !startOwed()) {
                Replenish.RefillOperation refill = this.plan();
                if (refill != null) {
                    this.processRefill(refill);
                }
            }
        }
    }

    private static boolean startOwed() {
        return ChestSwapGlide.startOwesJump() || InventoryManager.getInstance().startAwaitsTick();
    }

    private Replenish.RefillOperation plan() {
        if (this.mc.player.currentScreenHandler != this.mc.player.playerScreenHandler || InventoryAutomation.get().owned()) {
            return null;
        } else if ((Boolean)this.pauseOnUse.get() && this.mc.player.isUsingItem()) {
            return null;
        } else if (!this.mc.player.playerScreenHandler.getCursorStack().isEmpty()) {
            return null;
        } else if (!diving() && ChestSwapReconciler.get().ready()) {
            DeepSwapManager deepSwap = DeepSwapManager.getInstance();
            int target = 0;

            ItemStack live;
            int source;
            boolean quickMove;
            while (true) {
                if (target >= 9) {
                    return null;
                }

                live = this.mc.player.getInventory().getStack(target);
                ItemStack identity = live.isEmpty() ? this.hotbarItems.get(target) : live;
                if (identity != null
                    && !this.unanswered(target)
                    && !deepSwap.isReservedByOther(this, target)
                    && this.shouldRefillItem(identity)
                    && needsTrackedRefill(live.getCount(), identity.getMaxCount(), (Boolean)this.smartRefill.get(), (Integer)this.threshold.get(), true)) {
                    source = this.findSourceSlot(identity, live.isEmpty(), 0, (Replenish.StackPreference)this.stackPreference.get());
                    if (source >= 0) {
                        quickMove = this.quickMoves(this.mc.player.playerScreenHandler, this.mc.player.getInventory().getStack(source), target + 36);
                        if (quickMove) {
                            break;
                        }

                        source = this.findSourceSlot(
                            identity, live.isEmpty(), live.isEmpty() ? 0 : live.getCount() + 1, Replenish.StackPreference.FullStacks
                        );
                        if (source >= 0) {
                            break;
                        }
                    }
                }

                target++;
            }

            return new Replenish.RefillOperation(
                this.mc.player.playerScreenHandler,
                source,
                target + 36,
                this.mc.player.getInventory().getStack(source).copy(),
                live.copy(),
                quickMove
            );
        } else {
            return null;
        }
    }

    private static boolean diving() {
        ElytraMace mace = (ElytraMace)Modules.get().get(ElytraMace.class);
        return mace != null && mace.isActive() && mace.isFlying();
    }

    private boolean unanswered(int slot) {
        return TickPacer.clientTick() < this.answeredAt[slot];
    }

    private void rememberHotbar() {
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = this.mc.player.getInventory().getStack(slot);
            if (!stack.isEmpty()) {
                ItemStack remembered = this.hotbarItems.get(slot);
                if (remembered == null || !ItemStack.areItemsAndComponentsEqual(remembered, stack)) {
                    this.hotbarItems.put(slot, stack.copy());
                }
            } else if (this.mc.currentScreen instanceof HandledScreen) {
                this.hotbarItems.remove(slot);
            }
        }
    }

    static boolean needsRefill(int count, int maxCount, boolean smart, int threshold) {
        return count > 0 && count < maxCount && count <= (smart ? 1 : threshold);
    }

    static boolean needsTrackedRefill(int count, int maxCount, boolean smart, int threshold, boolean remembered) {
        return count == 0 ? remembered : needsRefill(count, maxCount, smart, threshold);
    }

    private boolean shouldRefillItem(ItemStack stack) {
        Item item = stack.getItem();
        if (((List)this.blacklist.get()).contains(item)) {
            return false;
        } else if ((Boolean)this.refillAllStackable.get() && stack.getMaxCount() > 1) {
            return true;
        } else if ((Boolean)this.refillTotems.get() && item == Items.TOTEM_OF_UNDYING) {
            return true;
        } else if ((Boolean)this.refillPearls.get() && item == Items.ENDER_PEARL) {
            return true;
        } else if (!(Boolean)this.refillGaps.get() || item != Items.GOLDEN_APPLE && item != Items.ENCHANTED_GOLDEN_APPLE) {
            if ((Boolean)this.refillFireworks.get() && item == Items.FIREWORK_ROCKET) {
                return true;
            } else if ((Boolean)this.refillBlocks.get() && item instanceof BlockItem) {
                return true;
            } else if ((Boolean)this.refillFood.get() && item.getComponents().contains(DataComponentTypes.FOOD)) {
                return true;
            } else if (!(Boolean)this.refillTools.get()
                || !(item instanceof ShovelItem)
                    && !(item instanceof AxeItem)
                    && !(item instanceof HoeItem)
                    && !item.toString().toLowerCase().contains("pickaxe")) {
                if (!(Boolean)this.refillWeapons.get()
                    || !item.toString().toLowerCase().contains("sword") && !(item instanceof BowItem) && !(item instanceof CrossbowItem)) {
                    return !this.refillProjectiles.get() || !(item instanceof ArrowItem) && item != Items.FIREWORK_ROCKET
                        ? (Boolean)this.refillPotions.get() && item instanceof PotionItem
                        : true;
                } else {
                    return true;
                }
            } else {
                return true;
            }
        } else {
            return true;
        }
    }

    private int findSourceSlot(ItemStack identity, boolean emptyTarget, int minCount, Replenish.StackPreference preference) {
        DeepSwapManager deepSwap = DeepSwapManager.getInstance();
        int[] ranks = new int[27];
        int[] counts = new int[ranks.length];

        for (int i = 0; i < ranks.length; i++) {
            int slot = 9 + i;
            ItemStack source = this.mc.player.getInventory().getStack(slot);
            boolean free = !source.isEmpty() && !this.unanswered(slot) && !deepSwap.isReservedByOther(this, slot);
            ranks[i] = free ? sourceRank(identity, source, emptyTarget, (Boolean)this.respectCustomNames.get(), (Boolean)this.maintainTool.get()) : -1;
            counts[i] = source.getCount();
        }

        int best = chooseSource(ranks, counts, minCount, preference);
        return best < 0 ? -1 : 9 + best;
    }

    static int sourceRank(ItemStack identity, ItemStack source, boolean emptyTarget, boolean respectNames, boolean maintainTool) {
        if (emptyTarget && identity.contains(DataComponentTypes.MAX_DAMAGE)) {
            return source.getItem() != identity.getItem()
                ? -1
                : (Objects.equals(identity.get(DataComponentTypes.ENCHANTMENTS), source.get(DataComponentTypes.ENCHANTMENTS)) ? 0 : 1);
        } else if (!sameSelection(identity, source, emptyTarget || !respectNames)
            || !emptyTarget && !ItemStack.areItemsAndComponentsEqual(identity, source) && !canReplaceName(respectNames, true, identity.getCount(), source.getCount())
            || maintainTool && source.getItem() != identity.getItem()) {
            return !emptyTarget && respectNames && identity.contains(DataComponentTypes.CUSTOM_NAME) ? -1 : rocketRank(identity, source);
        } else {
            return 0;
        }
    }

    static int rocketRank(ItemStack identity, ItemStack source) {
        if (flightRocket(identity) && flightRocket(source)) {
            return flightDuration(identity) == flightDuration(source) ? 1 : 2;
        } else {
            return -1;
        }
    }

    public static boolean flightRocket(ItemStack stack) {
        if (!stack.isOf(Items.FIREWORK_ROCKET)) {
            return false;
        } else {
            FireworksComponent fireworks = (FireworksComponent)stack.get(DataComponentTypes.FIREWORKS);
            return fireworks == null || fireworks.explosions().isEmpty();
        }
    }

    private static int flightDuration(ItemStack stack) {
        FireworksComponent fireworks = (FireworksComponent)stack.get(DataComponentTypes.FIREWORKS);
        return fireworks == null ? -1 : fireworks.flightDuration();
    }

    static int chooseSource(int[] ranks, int[] counts, int minCount, Replenish.StackPreference preference) {
        int best = -1;

        for (int i = 0; i < ranks.length; i++) {
            if (ranks[i] >= 0 && counts[i] >= minCount) {
                if (best < 0 || ranks[i] < ranks[best]) {
                    best = i;
                } else if (ranks[i] <= ranks[best]
                    && (
                        preference == Replenish.StackPreference.SmallStacks
                            ? counts[i] < counts[best]
                            : preference == Replenish.StackPreference.FullStacks && counts[i] > counts[best]
                    )) {
                    best = i;
                }
            }
        }

        return best;
    }

    static boolean sameSelection(ItemStack first, ItemStack second, boolean ignoreName) {
        if (!ignoreName) {
            return ItemStack.areItemsAndComponentsEqual(first, second);
        } else {
            ItemStack a = first.copy();
            ItemStack b = second.copy();
            a.remove(DataComponentTypes.CUSTOM_NAME);
            b.remove(DataComponentTypes.CUSTOM_NAME);
            return ItemStack.areItemsAndComponentsEqual(a, b);
        }
    }

    static boolean canReplaceName(boolean respectName, boolean sameOtherComponents, int before, int replacement) {
        return !respectName && sameOtherComponents && replacement > before;
    }

    static int firstDestination(int[] counts, boolean[] compatible, int maxCount) {
        for (int i = 0; i < counts.length; i++) {
            if (compatible[i] && counts[i] > 0 && counts[i] < maxCount) {
                return i;
            }
        }

        for (int ix = 0; ix < counts.length; ix++) {
            if (counts[ix] == 0) {
                return ix;
            }
        }

        return -1;
    }

    private static boolean quickMoveTargets(PlayerScreenHandler menu, ItemStack source, int targetSlot) {
        if (source.getMaxCount() > 1 && !source.contains(DataComponentTypes.EQUIPPABLE)) {
            int[] counts = new int[9];
            boolean[] compatible = new boolean[9];

            for (int i = 0; i < 9; i++) {
                ItemStack stack = menu.getSlot(i + 36).getStack();
                counts[i] = stack.getCount();
                compatible[i] = ItemStack.areItemsAndComponentsEqual(stack, source);
            }

            return firstDestination(counts, compatible, source.getMaxCount()) == targetSlot - 36;
        } else {
            return false;
        }
    }

    private static boolean spills(PlayerScreenHandler menu, ItemStack source, int targetSlot) {
        if (source.getCount() <= source.getMaxCount() - menu.getSlot(targetSlot).getStack().getCount()) {
            return false;
        } else {
            for (int i = 36; i < 45; i++) {
                if (menu.getSlot(i).getStack().isEmpty()) {
                    return true;
                }
            }

            return false;
        }
    }

    private boolean quickMoves(PlayerScreenHandler menu, ItemStack source, int targetSlot) {
        return (Boolean)this.useShiftClick.get() && quickMoveTargets(menu, source, targetSlot) && !spills(menu, source, targetSlot);
    }

    private void processRefill(Replenish.RefillOperation op) {
        if (this.session.bind(op.menu, false)) {
            boolean sent = op.quickMove
                ? this.click(op.sourceSlot, 0, SlotActionType.QUICK_MOVE)
                : this.click(op.sourceSlot, op.targetSlot - 36, SlotActionType.SWAP);
            if (sent) {
                this.completeRefill(op);
            } else if (this.session.failure() != null) {
                this.stopRefill(this.session.failure(), op);
            } else {
                this.releaseOperation(op);
            }
        }
    }

    private boolean click(int slot, int button, SlotActionType action) {
        this.clicking = true;

        boolean var4;
        try {
            var4 = this.session.click(slot, button, action);
        } finally {
            this.clicking = false;
        }

        return var4;
    }

    private void completeRefill(Replenish.RefillOperation op) {
        this.delayTicks = BepSettings.containerClickDelay();
        this.answeredAt[op.sourceSlot] = this.answeredAt[op.targetSlot - 36] = TickPacer.clientTick() + this.roundTripTicks();
        ItemStack target = op.menu.getSlot(op.targetSlot).getStack();
        if (ItemStack.areItemsAndComponentsEqual(target, op.sourceStack) && target.getCount() > op.targetStack.getCount()) {
            this.hotbarItems.put(op.targetSlot - 36, target.copy());
            this.session.release();
        } else {
            this.stopRefill("The selected hotbar slot was not replenished.", op);
        }
    }

    private int roundTripTicks() {
        PlayerListEntry info = this.mc.getNetworkHandler() == null ? null : this.mc.getNetworkHandler().getPlayerListEntry(this.mc.player.getUuid());
        return Math.max(0, info == null ? 0 : info.getLatency()) / 50 + 2;
    }

    private void stopRefill(String reason, Replenish.RefillOperation op) {
        this.warning(reason, new Object[0]);
        this.releaseOperation(op);
        this.delayTicks = 20;
    }

    private static class RefillOperation {
        final PlayerScreenHandler menu;
        final int sourceSlot;
        final int targetSlot;
        final ItemStack sourceStack;
        final ItemStack targetStack;
        final boolean quickMove;

        RefillOperation(PlayerScreenHandler menu, int sourceSlot, int targetSlot, ItemStack sourceStack, ItemStack targetStack, boolean quickMove) {
            this.menu = menu;
            this.sourceSlot = sourceSlot;
            this.targetSlot = targetSlot;
            this.sourceStack = sourceStack;
            this.targetStack = targetStack;
            this.quickMove = quickMove;
        }
    }

    public static enum StackPreference {
        FirstMatch("First Match"),
        FullStacks("Full Stacks"),
        SmallStacks("Small Stacks");

        private final String title;

        private StackPreference(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return this.title;
        }
    }
}
