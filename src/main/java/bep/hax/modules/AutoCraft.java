package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.util.GrimUtils;
import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WindowScreen;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.misc.ISerializable;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection.CraftableStatus;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;

public class AutoCraft extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> antiDesync = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("anti-desync")).description("Try to prevent inventory desync.")).defaultValue(false)).build());
    private final Setting<Integer> craftDelay = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("craft-delay"))
                        .description("Base delay between crafts in ticks (20 ticks = 1 second)."))
                    .defaultValue(4))
                .min(1)
                .sliderMax(40)
                .build()
        );
    private final Setting<Boolean> randomDelay = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("random-delay")).description("Add random variation to craft delay (more human-like)."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> randomDelayRange = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("random-delay-range"))
                            .description("Random ticks to add (0 to this value)."))
                        .defaultValue(2))
                    .min(0)
                    .sliderMax(10)
                    .visible(this.randomDelay::get))
                .build()
        );
    private final Setting<Integer> buttonX = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("button-x"))
                        .description("X offset for buttons (negative = left of inventory)."))
                    .defaultValue(-1))
                .min(-200)
                .max(200)
                .sliderMin(-200)
                .sliderMax(200)
                .build()
        );
    private final Setting<Integer> buttonY = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("button-y"))
                        .description("Y offset for buttons."))
                    .defaultValue(-84))
                .min(-100)
                .max(200)
                .sliderMin(-100)
                .sliderMax(200)
                .build()
        );
    private final Setting<Integer> buttonWidth = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("button-width"))
                        .description("Width of each button."))
                    .defaultValue(60))
                .min(20)
                .max(100)
                .sliderMin(20)
                .sliderMax(100)
                .build()
        );
    private final Setting<Integer> buttonHeight = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("button-height"))
                        .description("Height of each button."))
                    .defaultValue(20))
                .min(16)
                .max(40)
                .sliderMin(16)
                .sliderMax(40)
                .build()
        );
    private final Setting<Integer> buttonSpacing = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("button-spacing"))
                        .description("Vertical spacing between buttons."))
                    .defaultValue(20))
                .min(20)
                .max(50)
                .sliderMin(20)
                .sliderMax(50)
                .build()
        );
    private final List<AutoCraft.CraftButton> craftButtons = new ArrayList<>();
    private AutoCraft.CraftButton activeCraftButton = null;
    private static final int MIN_RECIPE_TICKS = 5;
    private static final long MIN_RECIPE_INTERVAL = 250000000L;
    private int craftTickCounter = 0;
    private int currentDelayTarget = 0;
    private long lastRecipeSent;
    private final ContainerSession session = new ContainerSession();
    private Item pendingItem;
    private boolean outputClicked;
    private int inventoryBefore;
    private List<ItemStack> ingredientsBefore = List.of();
    private ItemStack pendingOutput = ItemStack.EMPTY;

    public AutoCraft() {
        super(Bep.CATEGORY, "auto-craft", "Advanced crafting automation with configurable buttons. Loop mode crafts until materials run out.");
        this.craftButtons.add(new AutoCraft.CraftButton("minecraft:oak_planks", false, false, false));
        this.craftButtons.add(new AutoCraft.CraftButton("minecraft:stick", false, false, false));
        this.craftButtons.add(new AutoCraft.CraftButton("minecraft:torch", false, false, false));
    }

    public WWidget getWidget(GuiTheme theme) {
        WTable table = theme.table();
        WButton openConfig = (WButton)table.add(theme.button("Configure Buttons")).expandX().widget();
        openConfig.action = () -> this.mc.gui.setScreen(new AutoCraft.CraftButtonConfigScreen(theme, this));
        return table;
    }

    public void onDeactivate() {
        this.stopCrafting(null);
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        this.stopCrafting(null);
    }

    private void stopCrafting(String reason) {
        if (reason != null) {
            this.warning(reason, new Object[0]);
        }

        this.activeCraftButton = null;
        this.pendingItem = null;
        this.outputClicked = false;
        this.pendingOutput = ItemStack.EMPTY;
        this.ingredientsBefore = List.of();
        this.session.release();
    }

    @EventHandler
    private void onTick(Post event) {
        if (!Utils.canUpdate() || this.mc.gameMode == null || this.mc.player.isDeadOrDying()) {
            this.stopCrafting(null);
        } else if (this.activeCraftButton != null) {
            if (this.mc.gui.screen() instanceof AbstractContainerScreen
                && (this.mc.player.containerMenu instanceof CraftingMenu || this.mc.player.containerMenu instanceof InventoryMenu)) {
                if (this.session.failure() != null && this.session.active()) {
                    this.stopCrafting(this.session.failure());
                } else if (!this.session.bind(this.mc.player.containerMenu, true)) {
                    if (this.session.active()) {
                        this.stopCrafting("Crafting menu changed.");
                    }
                } else {
                    AbstractContainerMenu menu = this.session.menu();
                    if (menu == null) {
                        this.stopCrafting("Crafting menu changed.");
                    } else if (!menu.getCarried().isEmpty()) {
                        this.stopCrafting("Cursor changed during crafting.");
                    } else {
                        this.craftTickCounter++;
                        if (this.pendingItem != null) {
                            if (this.session.resultApplied(1, this.outputClicked || menu.getSlot(0).getItem().is(this.pendingItem))) {
                                if (this.outputClicked) {
                                    int gained = this.countInventory(menu, this.pendingOutput) - this.inventoryBefore;
                                    if (!craftCompleted(this.ingredientsConsumed(menu), gained, this.activeCraftButton.drop)) {
                                        this.stopCrafting("Crafting result was not taken. Free inventory space before restarting.");
                                    } else {
                                        this.activeCraftButton.currentCrafts++;
                                        this.pendingItem = null;
                                        this.outputClicked = false;
                                        this.ingredientsBefore = List.of();
                                        if (!this.activeCraftButton.loop) {
                                            this.stopCrafting(null);
                                        }
                                    }
                                } else {
                                    ItemStack output = menu.getSlot(0).getItem();
                                    if (!this.activeCraftButton.drop && !this.hasOutputSpace(menu, output)) {
                                        this.stopCrafting("No inventory space for the crafting result.");
                                    } else {
                                        this.pendingOutput = output.copy();
                                        this.inventoryBefore = this.countInventory(menu, output);
                                        ContainerInput action = this.activeCraftButton.drop ? ContainerInput.THROW : ContainerInput.QUICK_MOVE;
                                        if (this.session.click(0, this.activeCraftButton.drop ? 1 : 0, action, 0)) {
                                            this.outputClicked = true;
                                        }
                                    }
                                }
                            }
                        } else if (InventoryAutomation.get().clean()) {
                            if (!BepSettings.pauseOnLag() || !(TickRate.INSTANCE.getTimeSinceLastTick() > 2.0F)) {
                                if ((Boolean)this.antiDesync.get()) {
                                    this.mc.player.getInventory().tick();
                                }

                                if (this.currentDelayTarget == 0) {
                                    this.currentDelayTarget = this.calculateSmartDelay();
                                }

                                if (this.craftTickCounter >= Math.max(this.currentDelayTarget, 5) && System.nanoTime() - this.lastRecipeSent >= 250000000L) {
                                    this.craftTickCounter = this.currentDelayTarget = 0;
                                    if (!this.craftItem(this.activeCraftButton.itemId, this.activeCraftButton.drop, this.activeCraftButton.shiftClick)) {
                                        if (this.session.failure() != null && this.session.active()) {
                                            this.stopCrafting(this.session.failure());
                                        } else if (this.activeCraftButton.currentCrafts > 0) {
                                            this.info("No matching craftable recipe remains.", new Object[0]);
                                            this.stopCrafting(null);
                                        } else {
                                            this.stopCrafting("No matching craftable recipe remains.");
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                this.stopCrafting(null);
            }
        }
    }

    static boolean craftCompleted(boolean consumed, int gained, boolean drop) {
        return consumed && (drop || gained > 0);
    }

    private int gridEnd(AbstractContainerMenu menu) {
        return menu instanceof InventoryMenu ? 4 : 9;
    }

    static boolean ingredientConsumed(int before, int after, boolean sameComponents) {
        return before > 0 && (after < before || !sameComponents);
    }

    private List<ItemStack> captureIngredients(AbstractContainerMenu menu) {
        List<ItemStack> totals = new ArrayList<>();
        int start = menu instanceof InventoryMenu ? 9 : 10;

        for (int slot = 1; slot <= this.gridEnd(menu); slot++) {
            addTotal(totals, menu.getSlot(slot).getItem());
        }

        for (int slot = start; slot < start + 36; slot++) {
            addTotal(totals, menu.getSlot(slot).getItem());
        }

        return totals;
    }

    private static void addTotal(List<ItemStack> totals, ItemStack stack) {
        if (!stack.isEmpty()) {
            for (ItemStack total : totals) {
                if (ItemStack.isSameItemSameComponents(total, stack)) {
                    total.grow(stack.getCount());
                    return;
                }
            }

            totals.add(stack.copy());
        }
    }

    private boolean ingredientsConsumed(AbstractContainerMenu menu) {
        List<ItemStack> after = this.captureIngredients(menu);

        for (ItemStack before : this.ingredientsBefore) {
            if (!ItemStack.isSameItemSameComponents(before, this.pendingOutput)) {
                int remaining = 0;

                for (ItemStack total : after) {
                    if (ItemStack.isSameItemSameComponents(total, before)) {
                        remaining = total.getCount();
                    }
                }

                if (ingredientConsumed(before.getCount(), remaining, true)) {
                    return true;
                }
            }
        }

        return false;
    }

    private int countInventory(AbstractContainerMenu menu, ItemStack output) {
        int count = 0;
        int start = menu instanceof InventoryMenu ? 9 : 10;

        for (int slot = start; slot < start + 36; slot++) {
            ItemStack stack = menu.getSlot(slot).getItem();
            if (ItemStack.isSameItemSameComponents(stack, output)) {
                count += stack.getCount();
            }
        }

        return count;
    }

    private boolean hasOutputSpace(AbstractContainerMenu menu, ItemStack output) {
        int room = 0;
        int start = menu instanceof InventoryMenu ? 9 : 10;

        for (int slot = start; slot < start + 36; slot++) {
            Slot destination = menu.getSlot(slot);
            if (destination.mayPlace(output)) {
                ItemStack stack = destination.getItem();
                if (stack.isEmpty()) {
                    room += destination.getMaxStackSize(output);
                } else if (ItemStack.isSameItemSameComponents(stack, output)) {
                    room += Math.max(0, destination.getMaxStackSize(output) - stack.getCount());
                }
            }
        }

        return room >= output.getCount();
    }

    private boolean craftItem(String itemId, boolean drop, boolean craftMax) {
        if (this.mc.player != null
            && this.mc.gameMode != null
            && this.mc.level != null
            && this.mc.gui.screen() instanceof AbstractContainerScreen
            && GrimUtils.inventoryClickClean()
            && this.mc.player.containerMenu.getCarried().isEmpty()) {
            try {
                this.debug("craftItem called: " + itemId + ", drop=" + drop + ", craftMax=" + craftMax);
                Identifier id = Identifier.parse(itemId);
                Item targetItem = (Item)BuiltInRegistries.ITEM.getValue(id);
                if (targetItem == null) {
                    this.debugError("Target item is null!");
                    return false;
                }

                this.debug("Target item: " + new ItemStack(targetItem).getHoverName().getString());
                int syncId;
                if (this.mc.player.containerMenu instanceof CraftingMenu) {
                    syncId = ((CraftingMenu)this.mc.player.containerMenu).containerId;
                    this.debug("Using CraftingScreenHandler, syncId=" + syncId);
                } else {
                    if (!(this.mc.player.containerMenu instanceof InventoryMenu)) {
                        this.debugError("Not in crafting screen! Handler: " + this.mc.player.containerMenu.getClass().getName());
                        return false;
                    }

                    syncId = ((InventoryMenu)this.mc.player.containerMenu).containerId;
                    this.debug("Using PlayerScreenHandler, syncId=" + syncId);
                }

                List<RecipeCollection> recipeCollections = this.mc.player.getRecipeBook().getCollections();
                this.debug("Searching " + recipeCollections.size() + " recipe collections...");
                int totalCraftable = 0;

                for (RecipeCollection collection : recipeCollections) {
                    List<RecipeDisplayEntry> craftableRecipes = collection.getSelectedRecipes(CraftableStatus.CRAFTABLE);
                    if (craftableRecipes.size() > 0) {
                        totalCraftable += craftableRecipes.size();
                    }

                    for (RecipeDisplayEntry recipe : craftableRecipes) {
                        RecipeDisplay display = recipe.display();

                        for (ItemStack resultStack : display.result().resolveForStacks(SlotDisplayContext.fromLevel(this.mc.level))) {
                            if (resultStack.getItem() == targetItem) {
                                this.debug("Found recipe! Clicking recipe with craftMax=" + craftMax);
                                this.ingredientsBefore = this.captureIngredients(this.mc.player.containerMenu);
                                this.session.awaitResult(0);
                                if (!this.session.sendRequest(() -> this.mc.gameMode.handlePlaceRecipe(syncId, recipe.id(), craftMax))) {
                                    return false;
                                }

                                this.lastRecipeSent = System.nanoTime();
                                this.pendingItem = targetItem;
                                this.outputClicked = false;
                                return true;
                            }
                        }
                    }
                }

                this.debug("Found " + totalCraftable + " total craftable recipes, but none match " + new ItemStack(targetItem).getHoverName().getString());
                this.debugError("No craftable recipe found for " + new ItemStack(targetItem).getHoverName().getString());
            } catch (Exception var18) {
                this.debugError("Craft failed: " + var18.getMessage());
                if (BepSettings.debug()) {
                    var18.printStackTrace();
                }
            }

            return false;
        } else {
            return false;
        }
    }

    public void activateButton(AutoCraft.CraftButton button) {
        if (button == null) {
            this.debugError("Button is null!");
        } else {
            this.debug("=== BUTTON CLICKED ===");
            this.debug("Item: " + button.getName());
            this.debug("ShiftClick: " + button.shiftClick);
            this.debug("Loop: " + button.loop);
            this.debug("Drop: " + button.drop);
            boolean sameButton = this.activeCraftButton != null && this.activeCraftButton.itemId.equals(button.itemId);
            if (sameButton) {
                this.debug("Toggling OFF active button");
                this.stopCrafting(null);
            } else {
                if (this.activeCraftButton != null) {
                    this.activeCraftButton.currentCrafts = 0;
                }

                AutoCraft.CraftButton actualButton = null;

                for (AutoCraft.CraftButton btn : this.craftButtons) {
                    if (btn.itemId.equals(button.itemId)) {
                        actualButton = btn;
                        break;
                    }
                }

                if (actualButton == null) {
                    this.debugError("Could not find button in list!");
                } else {
                    this.session.release();
                    this.pendingItem = null;
                    this.outputClicked = false;
                    this.activeCraftButton = actualButton;
                    this.activeCraftButton.currentCrafts = 0;
                    this.craftTickCounter = 0;
                    this.currentDelayTarget = 0;
                    this.lastRecipeSent = System.nanoTime() - 250000000L;
                }
            }
        }
    }

    public List<AutoCraft.CraftButton> getButtons() {
        return this.craftButtons;
    }

    public AutoCraft.CraftButton getActiveButton() {
        return this.activeCraftButton;
    }

    public int getButtonX() {
        return (Integer)this.buttonX.get();
    }

    public int getButtonY() {
        return (Integer)this.buttonY.get();
    }

    public int getButtonWidth() {
        return (Integer)this.buttonWidth.get();
    }

    public int getButtonHeight() {
        return (Integer)this.buttonHeight.get();
    }

    public int getButtonSpacing() {
        return (Integer)this.buttonSpacing.get();
    }

    private void debug(String message) {
        if (BepSettings.debug()) {
            this.info(message, new Object[0]);
        }
    }

    private void debugError(String message) {
        if (BepSettings.debug()) {
            this.error(message, new Object[0]);
        }
    }

    private int calculateSmartDelay() {
        int baseDelay = (Integer)this.craftDelay.get();
        if ((Boolean)this.randomDelay.get()) {
            int randomAdd = (int)(Math.random() * ((Integer)this.randomDelayRange.get() + 1));
            baseDelay += randomAdd;
        }

        return Math.max(1, baseDelay);
    }

    public CompoundTag toTag() {
        CompoundTag tag = super.toTag();
        ListTag buttonsList = new ListTag();

        for (AutoCraft.CraftButton button : this.craftButtons) {
            buttonsList.add(button.toTag());
        }

        tag.put("craftButtons", buttonsList);
        return tag;
    }

    public Module fromTag(CompoundTag tag) {
        super.fromTag(tag);
        this.craftButtons.clear();
        if (tag.contains("craftButtons")) {
            Optional<ListTag> buttonsListOpt = tag.getList("craftButtons");
            if (!buttonsListOpt.isPresent()) {
                return this;
            }

            ListTag buttonsList = buttonsListOpt.get();
            this.debug("Loading " + buttonsList.size() + " buttons from config...");

            for (int i = 0; i < buttonsList.size(); i++) {
                AutoCraft.CraftButton button = new AutoCraft.CraftButton();
                Optional<CompoundTag> opt = buttonsList.getCompound(i);
                if (opt.isPresent()) {
                    button.fromTag(opt.get());
                    this.craftButtons.add(button);
                    this.debug(
                        "  Button "
                            + (i + 1)
                            + ": "
                            + button.getName()
                            + " (loop="
                            + button.loop
                            + ", drop="
                            + button.drop
                            + ", shiftClick="
                            + button.shiftClick
                            + ")"
                    );
                }
            }
        }

        if (this.craftButtons.isEmpty()) {
            this.debug("No buttons in config, adding defaults");
            this.craftButtons.add(new AutoCraft.CraftButton("minecraft:oak_planks", false, false, false));
            this.craftButtons.add(new AutoCraft.CraftButton("minecraft:stick", false, false, false));
            this.craftButtons.add(new AutoCraft.CraftButton("minecraft:torch", false, false, false));
        }

        return this;
    }

    public static class CraftButton implements ISerializable<AutoCraft.CraftButton> {
        public String itemId;
        public boolean loop;
        public boolean drop;
        public boolean shiftClick;
        public int fireworkDuration;
        public int currentCrafts;

        public CraftButton() {
            this.itemId = "minecraft:stick";
            this.loop = false;
            this.drop = false;
            this.shiftClick = false;
            this.fireworkDuration = 1;
            this.currentCrafts = 0;
        }

        public CraftButton(String itemId, boolean loop, boolean drop, boolean shiftClick) {
            this.itemId = itemId;
            this.loop = loop;
            this.drop = drop;
            this.shiftClick = shiftClick;
            this.fireworkDuration = 1;
            this.currentCrafts = 0;
        }

        public AutoCraft.CraftButton copy() {
            AutoCraft.CraftButton copy = new AutoCraft.CraftButton(this.itemId, this.loop, this.drop, this.shiftClick);
            copy.fireworkDuration = this.fireworkDuration;
            copy.currentCrafts = this.currentCrafts;
            return copy;
        }

        public String getName() {
            try {
                Identifier id = Identifier.parse(this.itemId);
                Item item = (Item)BuiltInRegistries.ITEM.getValue(id);
                return new ItemStack(item).getHoverName().getString();
            } catch (Exception var3) {
                return this.itemId;
            }
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putString("itemId", this.itemId);
            tag.putBoolean("loop", this.loop);
            tag.putBoolean("drop", this.drop);
            tag.putBoolean("shiftClick", this.shiftClick);
            tag.putInt("fireworkDuration", this.fireworkDuration);
            return tag;
        }

        public AutoCraft.CraftButton fromTag(CompoundTag tag) {
            this.itemId = tag.getString("itemId").orElse("");
            this.loop = tag.getBoolean("loop").orElse(false);
            this.drop = tag.getBoolean("drop").orElse(false);
            this.shiftClick = tag.getBoolean("shiftClick").orElse(false);
            this.fireworkDuration = tag.getInt("fireworkDuration").orElse(1);
            return this;
        }
    }

    private static class CraftButtonConfigScreen extends WindowScreen {
        private final AutoCraft module;

        public CraftButtonConfigScreen(GuiTheme theme, AutoCraft module) {
            super(theme, "Craft Buttons");
            this.module = module;
        }

        public void initWidgets() {
            WTable table = (WTable)this.add(this.theme.table()).expandX().widget();
            table.add(this.theme.label("Item")).expandCellX();
            table.add(this.theme.label("Loop"));
            table.add(this.theme.label("Drop"));
            table.add(this.theme.label("Shift"));
            table.add(this.theme.label("Edit"));
            table.add(this.theme.label("Delete"));
            table.row();

            for (int i = 0; i < this.module.craftButtons.size(); i++) {
                int index = i;
                AutoCraft.CraftButton btn = this.module.craftButtons.get(i);

                try {
                    Identifier id = Identifier.parse(btn.itemId);
                    Item item = (Item)BuiltInRegistries.ITEM.getValue(id);
                    table.add(this.theme.label(new ItemStack(item).getHoverName().getString()));
                } catch (Exception var7) {
                    table.add(this.theme.label(btn.itemId));
                }

                table.add(this.theme.label(btn.loop ? "Yes" : "No"));
                table.add(this.theme.label(btn.drop ? "Yes" : "No"));
                table.add(this.theme.label(btn.shiftClick ? "Yes" : "No"));
                WButton editBtn = (WButton)table.add(this.theme.button("Edit")).widget();
                editBtn.action = () -> this.minecraft.gui.setScreen(new AutoCraft.EditButtonScreen(this.theme, this.module, index));
                WButton deleteBtn = (WButton)table.add(this.theme.button("Delete")).widget();
                deleteBtn.action = () -> {
                    this.module.craftButtons.remove(index);
                    this.reload();
                };
                table.row();
            }

            WButton addBtn = (WButton)this.add(this.theme.button("Add New Button")).expandX().widget();
            addBtn.action = () -> this.minecraft.gui.setScreen(new AutoCraft.EditButtonScreen(this.theme, this.module, -1));
        }
    }

    private static class EditButtonScreen extends WindowScreen {
        private final AutoCraft module;
        private final int buttonIndex;
        private final AutoCraft.CraftButton button;
        private boolean loopEnabled;
        private boolean dropEnabled;
        private boolean shiftClickEnabled;
        private Item selectedItem;
        private int fireworkDuration;

        public EditButtonScreen(GuiTheme theme, AutoCraft module, int buttonIndex) {
            super(theme, buttonIndex == -1 ? "Add Button" : "Edit Button");
            this.module = module;
            this.buttonIndex = buttonIndex;
            if (buttonIndex >= 0 && buttonIndex < module.craftButtons.size()) {
                this.button = module.craftButtons.get(buttonIndex).copy();
            } else {
                this.button = new AutoCraft.CraftButton("minecraft:stick", false, false, false);
            }

            this.loopEnabled = this.button.loop;
            this.dropEnabled = this.button.drop;
            this.shiftClickEnabled = this.button.shiftClick;
            this.fireworkDuration = this.button.fireworkDuration;

            try {
                Identifier id = Identifier.parse(this.button.itemId);
                this.selectedItem = (Item)BuiltInRegistries.ITEM.getValue(id);
            } catch (Exception var5) {
                this.selectedItem = Items.STICK;
            }
        }

        public void initWidgets() {
            WTable table = (WTable)this.add(this.theme.table()).expandX().widget();
            table.add(this.theme.label("Craft Item:"));
            WButton itemSelectBtn = (WButton)table.add(this.theme.button(new ItemStack(this.selectedItem).getHoverName().getString())).minWidth(200.0).expandX().widget();
            itemSelectBtn.action = () -> this.minecraft.gui.setScreen(new AutoCraft.ItemSelectorScreen(this.theme, this));
            table.row();
            table.add(this.theme.label("Loop Crafting:"));
            WButton loopBtn = (WButton)table.add(this.theme.button(this.loopEnabled ? "Enabled" : "Disabled")).widget();
            loopBtn.action = () -> {
                this.loopEnabled = !this.loopEnabled;
                loopBtn.set(this.loopEnabled ? "Enabled" : "Disabled");
            };
            table.row();
            table.add(this.theme.label("Drop Items:"));
            WButton dropBtn = (WButton)table.add(this.theme.button(this.dropEnabled ? "Enabled" : "Disabled")).widget();
            dropBtn.action = () -> {
                this.dropEnabled = !this.dropEnabled;
                dropBtn.set(this.dropEnabled ? "Enabled" : "Disabled");
            };
            table.row();
            table.add(this.theme.label("Shift-Click Mode:"));
            WButton shiftBtn = (WButton)table.add(this.theme.button(this.shiftClickEnabled ? "Enabled" : "Disabled")).widget();
            shiftBtn.action = () -> {
                this.shiftClickEnabled = !this.shiftClickEnabled;
                shiftBtn.set(this.shiftClickEnabled ? "Enabled" : "Disabled");
            };
            table.row();
            if (this.selectedItem == Items.FIREWORK_ROCKET) {
                table.add(this.theme.label("Firework Duration:"));
                WButton durationBtn = (WButton)table.add(this.theme.button(Lang.f("Flight: %s", this.fireworkDuration))).widget();
                durationBtn.action = () -> {
                    this.fireworkDuration = this.fireworkDuration % 3 + 1;
                    durationBtn.set(Lang.f("Flight: %s", this.fireworkDuration));
                };
                table.row();
            }

            table.add(this.theme.horizontalSeparator()).expandX();
            table.add(this.theme.horizontalSeparator()).expandX();
            table.row();
            table.add(this.theme.label("Loop: Continuously craft until materials run out")).expandCellX();
            table.add(this.theme.label(""));
            table.row();
            table.add(this.theme.label("Shift-Click: Use recipe book shift-click (craft max)")).expandCellX();
            table.add(this.theme.label(""));
            table.row();
            table.add(this.theme.horizontalSeparator()).expandX();
            table.add(this.theme.horizontalSeparator()).expandX();
            table.row();
            WButton saveBtn = (WButton)table.add(this.theme.button("Save")).expandX().widget();
            table.add(this.theme.label("")).expandX();
            saveBtn.action = () -> {
                String itemId = BuiltInRegistries.ITEM.getKey(this.selectedItem).toString();
                AutoCraft.CraftButton newButton = new AutoCraft.CraftButton(itemId, this.loopEnabled, this.dropEnabled, this.shiftClickEnabled);
                newButton.fireworkDuration = this.fireworkDuration;
                if (this.buttonIndex >= 0 && this.buttonIndex < this.module.craftButtons.size()) {
                    this.module.craftButtons.set(this.buttonIndex, newButton);
                } else {
                    this.module.craftButtons.add(newButton);
                }

                this.minecraft.gui.setScreen(new AutoCraft.CraftButtonConfigScreen(this.theme, this.module));
            };
            table.row();
            WButton cancelBtn = (WButton)table.add(this.theme.button("Cancel")).expandX().widget();
            cancelBtn.action = () -> this.minecraft.gui.setScreen(new AutoCraft.CraftButtonConfigScreen(this.theme, this.module));
            table.add(this.theme.label("")).expandX();
        }

        public void setSelectedItem(Item item) {
            this.selectedItem = item;
        }
    }

    private static class ItemSelectorScreen extends WindowScreen {
        private final AutoCraft.EditButtonScreen parentScreen;
        private String searchQuery = "";
        private WTextBox searchBox;

        public ItemSelectorScreen(GuiTheme theme, AutoCraft.EditButtonScreen parentScreen) {
            super(theme, "Select Item");
            this.parentScreen = parentScreen;
        }

        public void initWidgets() {
            WTable searchTable = (WTable)this.add(this.theme.table()).expandX().widget();
            searchTable.add(this.theme.label("Search:"));
            this.searchBox = (WTextBox)searchTable.add(this.theme.textBox(this.searchQuery)).minWidth(300.0).expandX().widget();
            this.searchBox.setFocused(true);
            WButton searchButton = (WButton)searchTable.add(this.theme.button("Search")).widget();
            searchButton.action = () -> {
                this.searchQuery = this.searchBox.get().toLowerCase();
                this.reload();
            };
            this.add(this.theme.horizontalSeparator()).expandX();
            List<Item> itemsToShow = new ArrayList<>();
            List<Item> commonItems = new ArrayList<>();
            commonItems.add(Items.OAK_PLANKS);
            commonItems.add(Items.STICK);
            commonItems.add(Items.TORCH);
            commonItems.add(Items.CRAFTING_TABLE);
            commonItems.add(Items.CHEST);
            commonItems.add(Items.FURNACE);
            commonItems.add(Items.LADDER);
            commonItems.add(Items.FIREWORK_ROCKET);
            commonItems.add(Items.PAPER);
            commonItems.add(Items.BOOK);
            commonItems.add(Items.IRON_BLOCK);
            commonItems.add(Items.GOLD_BLOCK);
            commonItems.add(Items.DIAMOND_BLOCK);
            commonItems.add(Items.GOLD_INGOT);
            commonItems.add(Items.IRON_INGOT);
            commonItems.add(Items.SHULKER_BOX);
            if (this.searchQuery.isEmpty()) {
                itemsToShow.addAll(commonItems);
            } else {
                for (Item item : BuiltInRegistries.ITEM) {
                    if (item != Items.AIR) {
                        String itemName = new ItemStack(item).getHoverName().getString().toLowerCase();
                        String itemId = BuiltInRegistries.ITEM.getKey(item).toString().toLowerCase();
                        if (itemName.contains(this.searchQuery) || itemId.contains(this.searchQuery)) {
                            itemsToShow.add(item);
                            if (itemsToShow.size() >= 50) {
                                break;
                            }
                        }
                    }
                }
            }

            WTable itemTable = (WTable)this.add(this.theme.table()).expandX().widget();
            int col = 0;

            for (Item itemx : itemsToShow) {
                String displayName = new ItemStack(itemx).getHoverName().getString();
                WButton itemBtn = (WButton)itemTable.add(this.theme.button(displayName)).minWidth(180.0).widget();
                itemBtn.action = () -> {
                    this.parentScreen.setSelectedItem(itemx);
                    this.minecraft.gui.setScreen(this.parentScreen);
                };
                if (++col >= 2) {
                    col = 0;
                    itemTable.row();
                }
            }

            if (itemsToShow.isEmpty()) {
                itemTable.add(this.theme.label("No items found"));
            }

            this.add(this.theme.horizontalSeparator()).expandX();
            WButton backBtn = (WButton)this.add(this.theme.button("Back")).expandX().widget();
            backBtn.action = () -> this.minecraft.gui.setScreen(this.parentScreen);
        }
    }
}
