package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.util.GrimUtils;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.SlotUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;

public class MapDuplicator extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> showStatus = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("show-status")).description("Show status messages in chat.")).defaultValue(true)).build());
    private final Setting<Boolean> silentCrafting = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("silent-crafting"))
                        .description("Allow crafting without opening inventory (may not work on all servers)."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Integer> craftingLoops = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("crafting-loops"))
                        .description("Number of times to duplicate each map stack."))
                    .defaultValue(1))
                .min(1)
                .max(64)
                .sliderMin(1)
                .sliderMax(64)
                .build()
        );
    private final ContainerSession session = new ContainerSession();
    private int tickCounter = 0;
    private boolean isCrafting = false;
    private int mapsToDuplicate = 0;
    private int emptyMapsAvailable = 0;
    private List<MapDuplicator.CraftingTask> craftingQueue = new ArrayList<>();
    private int currentTaskIndex = 0;
    private int craftingStep = 0;
    private ScreenHandler craftingMenu;
    private final List<ItemStack> expectedSlots = new ArrayList<>();
    private ItemStack expectedCursor = ItemStack.EMPTY;
    private int resultWaitTicks = 0;
    private volatile MapDuplicator.CraftingConfirmation confirmation;

    public MapDuplicator() {
        super(Bep.CATEGORY, "Map Copier", "Automatically duplicates all maps using inventory crafting.");
    }

    public void onActivate() {
        if (this.session.closing()) {
            this.error("The previous cursor cleanup is still running. Try again in a moment.", new Object[0]);
            this.toggle();
        } else {
            this.tickCounter = 0;
            this.isCrafting = false;
            this.currentTaskIndex = 0;
            this.craftingStep = 0;
            this.craftingQueue.clear();
            this.craftingMenu = null;
            this.expectedSlots.clear();
            this.expectedCursor = ItemStack.EMPTY;
            this.resultWaitTicks = 0;
            this.confirmation = null;
            if (!(Boolean)this.silentCrafting.get()) {
                this.mc.execute(() -> {
                    if (this.isActive() && this.mc.player != null && this.mc.player.currentScreenHandler == this.mc.player.playerScreenHandler) {
                        this.mc.setScreen(new InventoryScreen(this.mc.player));
                    }
                });
            }
        }
    }

    public void onDeactivate() {
        this.session.returnCursor(-1);
        this.isCrafting = false;
        this.craftingQueue.clear();
        this.craftingMenu = null;
        this.expectedSlots.clear();
        this.expectedCursor = ItemStack.EMPTY;
        this.confirmation = null;
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        this.onDeactivate();
    }

    @EventHandler(
        priority = -200
    )
    private void onPacketReceive(Receive event) {
        MapDuplicator.CraftingConfirmation pending = this.confirmation;
        if (pending != null && !event.isCancelled()) {
            if (event.packet instanceof ScreenHandlerSlotUpdateS2CPacket packet) {
                pending.observeSlot(packet.getSyncId(), packet.getSlot(), packet.getRevision());
            } else if (event.packet instanceof InventoryS2CPacket packet) {
                pending.observeContent(packet.syncId(), packet.revision());
            }
        }
    }

    @EventHandler
    private void onTick(Post event) {
        if (this.mc.player != null && this.mc.world != null) {
            this.tickCounter++;
            if (!this.isCrafting || this.validateCraftingState()) {
                if (!this.isCrafting) {
                    if (!(this.mc.player.currentScreenHandler instanceof PlayerScreenHandler) && !(this.mc.player.currentScreenHandler instanceof CraftingScreenHandler)) {
                        return;
                    }

                    this.craftingMenu = this.mc.player.currentScreenHandler;
                    if (!this.session.bind(this.craftingMenu, !(Boolean)this.silentCrafting.get())) {
                        return;
                    }

                    if (!this.craftingMenu.getCursorStack().isEmpty()) {
                        this.abortCrafting("Clear the cursor before starting map duplication.");
                        return;
                    }

                    int endSlot = this.craftingMenu instanceof PlayerScreenHandler ? 4 : 9;

                    for (int i = 1; i <= endSlot; i++) {
                        ItemStack stack = this.craftingMenu.getSlot(i).getStack();
                        if (!stack.isEmpty() && (i != 2 || !stack.isOf(Items.MAP))) {
                            this.abortCrafting("Clear the crafting grid before starting (empty maps may remain in slot 2).");
                            return;
                        }
                    }

                    this.analyzeInventory();
                    int totalEmptyMapsNeeded = this.mapsToDuplicate * (Integer)this.craftingLoops.get();
                    if (this.mapsToDuplicate == 0 || this.emptyMapsAvailable < totalEmptyMapsNeeded) {
                        if ((Boolean)this.showStatus.get()) {
                            if (this.mapsToDuplicate == 0) {
                                this.info("No maps to duplicate found.", new Object[0]);
                            } else {
                                this.error(
                                    "Insufficient empty maps! Need %s (%s stacks \u00d7 %s) but only have %s.",
                                    new Object[]{totalEmptyMapsNeeded, this.mapsToDuplicate, this.craftingLoops.get(), this.emptyMapsAvailable}
                                );
                            }
                        }

                        this.toggle();
                        return;
                    }

                    this.startCrafting();
                }

                if (this.isCrafting && this.tickCounter >= BepSettings.containerClickDelay()) {
                    this.tickCounter = 0;
                    this.processCrafting();
                }
            }
        } else {
            if (this.isCrafting) {
                this.toggle();
            }
        }
    }

    private void analyzeInventory() {
        this.mapsToDuplicate = 0;
        this.emptyMapsAvailable = 0;
        this.craftingQueue.clear();

        for (int i = 0; i < 9; i++) {
            ItemStack stack = this.mc.player.getInventory().getStack(i);
            if (stack.getItem() == Items.FILLED_MAP && stack.getCount() > 0) {
                this.mapsToDuplicate++;

                for (int loop = 0; loop < this.craftingLoops.get(); loop++) {
                    this.craftingQueue.add(new MapDuplicator.CraftingTask(SlotUtils.indexToId(i), stack.copy()));
                }
            }
        }

        for (int ix = 9; ix < 36; ix++) {
            ItemStack stack = this.mc.player.getInventory().getStack(ix);
            if (stack.getItem() == Items.FILLED_MAP && stack.getCount() > 0) {
                this.mapsToDuplicate++;

                for (int loop = 0; loop < this.craftingLoops.get(); loop++) {
                    this.craftingQueue.add(new MapDuplicator.CraftingTask(SlotUtils.indexToId(ix), stack.copy()));
                }
            }
        }

        for (int ixx = 0; ixx < 9; ixx++) {
            ItemStack stack = this.mc.player.getInventory().getStack(ixx);
            if (stack.getItem() == Items.MAP) {
                this.emptyMapsAvailable = this.emptyMapsAvailable + stack.getCount();
            }
        }

        for (int ixxx = 9; ixxx < 36; ixxx++) {
            ItemStack stack = this.mc.player.getInventory().getStack(ixxx);
            if (stack.getItem() == Items.MAP) {
                this.emptyMapsAvailable = this.emptyMapsAvailable + stack.getCount();
            }
        }

        if (this.mc.player.currentScreenHandler instanceof PlayerScreenHandler || this.mc.player.currentScreenHandler instanceof CraftingScreenHandler) {
            ScreenHandler handler = this.mc.player.currentScreenHandler;
            if (handler instanceof PlayerScreenHandler) {
                for (int ixxxx = 1; ixxxx <= 4; ixxxx++) {
                    try {
                        if (ixxxx < handler.slots.size()) {
                            ItemStack stack = handler.getSlot(ixxxx).getStack();
                            if (stack.getItem() == Items.MAP) {
                                this.emptyMapsAvailable = this.emptyMapsAvailable + stack.getCount();
                            }
                        }
                    } catch (Exception var5) {
                    }
                }
            } else if (handler instanceof CraftingScreenHandler) {
                for (int ixxxx = 1; ixxxx <= 9; ixxxx++) {
                    try {
                        if (ixxxx < handler.slots.size()) {
                            ItemStack stack = handler.getSlot(ixxxx).getStack();
                            if (stack.getItem() == Items.MAP) {
                                this.emptyMapsAvailable = this.emptyMapsAvailable + stack.getCount();
                            }
                        }
                    } catch (Exception var4) {
                    }
                }
            }
        }

        int totalEmptyMapsNeeded = this.mapsToDuplicate * (Integer)this.craftingLoops.get();
        if (this.emptyMapsAvailable >= totalEmptyMapsNeeded) {
            if ((Boolean)this.showStatus.get()) {
                this.info(
                    "Found %s filled map stacks and %s empty maps. Will duplicate %s stacks %s times each.",
                    new Object[]{this.mapsToDuplicate, this.emptyMapsAvailable, this.mapsToDuplicate, this.craftingLoops.get()}
                );
            }
        }
    }

    private void startCrafting() {
        if (this.craftingQueue.isEmpty()) {
            if ((Boolean)this.showStatus.get()) {
                this.error("Cannot start crafting: no maps to duplicate.", new Object[0]);
            }
        } else {
            int totalEmptyMapsNeeded = this.mapsToDuplicate * (Integer)this.craftingLoops.get();
            if (this.emptyMapsAvailable < totalEmptyMapsNeeded) {
                if ((Boolean)this.showStatus.get()) {
                    this.error(
                        "Cannot start crafting: insufficient empty maps. Need %s but only have %s.",
                        new Object[]{totalEmptyMapsNeeded, this.emptyMapsAvailable}
                    );
                }
            } else {
                this.currentTaskIndex = 0;
                this.craftingStep = 0;
                this.isCrafting = true;
                this.captureCraftingState();
                if ((Boolean)this.showStatus.get()) {
                    this.info(
                        "Starting map duplication process for %s crafting tasks (%s stacks \u00d7 %s loops)...",
                        new Object[]{this.craftingQueue.size(), this.mapsToDuplicate, this.craftingLoops.get()}
                    );
                }
            }
        }
    }

    private void processCrafting() {
        if (this.isCrafting && this.validateCraftingState() && GrimUtils.inventoryClickClean()) {
            if (this.currentTaskIndex >= this.craftingQueue.size()) {
                this.finishCrafting();
            } else {
                this.performCraftingStep();
            }
        }
    }

    private void performCraftingStep() {
        MapDuplicator.CraftingTask currentTask = this.craftingQueue.get(this.currentTaskIndex);
        if (!this.isValidSlot(currentTask.mapSlot)) {
            this.abortCrafting("Invalid map slot. Check the cursor and crafting grid before restarting.");
        } else {
            ItemStack source = this.craftingMenu.getSlot(currentTask.mapSlot).getStack();
            ItemStack cursor = this.craftingMenu.getCursorStack();
            ItemStack mapInput = this.craftingMenu.getSlot(1).getStack();
            ItemStack emptyInput = this.craftingMenu.getSlot(2).getStack();
            switch (this.craftingStep) {
                case 0:
                    if (!cursor.isEmpty() || !mapInput.isEmpty() || !this.sameMap(source, currentTask)) {
                        this.abortCrafting("The queued map or crafting input changed. Check the grid before restarting.");
                        return;
                    }

                    if (this.clickSlot(currentTask.mapSlot, SlotActionType.PICKUP)) {
                        this.craftingStep = 1;
                    }
                    break;
                case 1:
                    if (!this.sameMap(cursor, currentTask) || !mapInput.isEmpty() || !source.isEmpty()) {
                        this.abortCrafting("Map pickup changed. Check the cursor and grid before restarting.");
                        return;
                    }

                    if (this.clickSlot(1, SlotActionType.PICKUP)) {
                        this.craftingStep = 2;
                    }
                    break;
                case 2:
                    if (!cursor.isEmpty() || !this.sameMap(mapInput, currentTask)) {
                        this.abortCrafting("Map input changed. Check the cursor and grid before restarting.");
                        return;
                    }

                    if (emptyInput.isOf(Items.MAP)) {
                        this.craftingStep = 4;
                    } else {
                        int emptyMapSlot = this.findNextEmptyMap();
                        if (!emptyInput.isEmpty() || emptyMapSlot == -1) {
                            this.abortCrafting("No usable empty maps. Check the crafting grid before restarting.");
                            return;
                        }

                        if (this.clickSlot(emptyMapSlot, SlotActionType.PICKUP)) {
                            this.craftingStep = 3;
                        }
                    }
                    break;
                case 3:
                    if (!cursor.isOf(Items.MAP) || !emptyInput.isEmpty() || !this.sameMap(mapInput, currentTask)) {
                        this.abortCrafting("Empty-map pickup changed. Check the cursor and grid before restarting.");
                        return;
                    }

                    if (this.clickSlot(2, SlotActionType.PICKUP)) {
                        this.craftingStep = 4;
                    }
                    break;
                case 4:
                    if (!cursor.isEmpty() || !this.sameMap(mapInput, currentTask) || !emptyInput.isOf(Items.MAP)) {
                        this.abortCrafting("Crafting ingredients changed. Check the grid before restarting.");
                        return;
                    }

                    ItemStack output = this.craftingMenu.getSlot(0).getStack();
                    if (output.isEmpty()) {
                        if (++this.resultWaitTicks > 40) {
                            this.abortCrafting("No map result received. Check the grid before restarting.");
                        }

                        return;
                    }

                    if (!this.sameMap(output, currentTask) || output.getCount() != 2) {
                        this.abortCrafting("Unexpected crafting result. Check the grid before restarting.");
                        return;
                    }

                    if (this.clickSlot(0, SlotActionType.PICKUP)) {
                        this.craftingStep = 5;
                        this.resultWaitTicks = 0;
                    }
                    break;
                case 5:
                    if (!this.sameMap(cursor, currentTask) || !source.isEmpty()) {
                        this.abortCrafting("Map output or destination changed. Check the cursor before restarting.");
                        return;
                    }

                    if (this.clickSlot(currentTask.mapSlot, SlotActionType.PICKUP)) {
                        this.craftingStep = 6;
                    }
                    break;
                case 6:
                    if (!cursor.isEmpty() || !this.sameMap(source, currentTask) || !mapInput.isEmpty() && !this.sameMap(mapInput, currentTask)) {
                        this.abortCrafting("Map return changed. Check the cursor and grid before restarting.");
                        return;
                    }

                    if (!mapInput.isEmpty()) {
                        this.returnCraftingSlot(1);
                        return;
                    }

                    this.craftingStep = 7;
                    break;
                case 7:
                    MapDuplicator.CraftingTask nextTask = this.currentTaskIndex + 1 < this.craftingQueue.size()
                        ? this.craftingQueue.get(this.currentTaskIndex + 1)
                        : null;
                    if ((nextTask == null || nextTask.mapSlot != currentTask.mapSlot) && (Boolean)this.showStatus.get()) {
                        this.info("Map stack completed all %s loop(s)!", new Object[]{this.craftingLoops.get()});
                    }

                    this.currentTaskIndex++;
                    this.craftingStep = 0;
            }
        }
    }

    private boolean sameMap(ItemStack stack, MapDuplicator.CraftingTask task) {
        return stack.isOf(Items.FILLED_MAP) && ItemStack.areItemsAndComponentsEqual(stack, task.mapStack);
    }

    private boolean isValidSlot(int slotId) {
        return this.craftingMenu != null && this.mc.player.currentScreenHandler == this.craftingMenu && slotId >= 0 && slotId < this.craftingMenu.slots.size();
    }

    private void captureCraftingState() {
        this.expectedSlots.clear();

        for (int i = 1; i < this.craftingMenu.slots.size(); i++) {
            this.expectedSlots.add(this.craftingMenu.getSlot(i).getStack().copy());
        }

        this.expectedCursor = this.craftingMenu.getCursorStack().copy();
    }

    private boolean validateCraftingState() {
        if (this.session.failure() == null
            && this.session.menu() == this.craftingMenu
            && this.mc.player.currentScreenHandler == this.craftingMenu
            && (this.craftingMenu instanceof PlayerScreenHandler || this.craftingMenu instanceof CraftingScreenHandler)) {
            boolean matches = ItemStack.areEqual(this.expectedCursor, this.craftingMenu.getCursorStack())
                && this.expectedSlots.size() == this.craftingMenu.slots.size() - 1;

            for (int i = 1; matches && i < this.craftingMenu.slots.size(); i++) {
                matches = ItemStack.areEqual(this.expectedSlots.get(i - 1), this.craftingMenu.getSlot(i).getStack());
            }

            MapDuplicator.CraftingConfirmation pending = this.confirmation;
            MapDuplicator.CraftingConfirmation.Status status = pending == null
                ? (matches ? MapDuplicator.CraftingConfirmation.Status.CONFIRMED : MapDuplicator.CraftingConfirmation.Status.CHANGED)
                : pending.status(this.mc.player.currentScreenHandler, this.craftingMenu.getRevision(), matches, System.nanoTime());
            if (status == MapDuplicator.CraftingConfirmation.Status.CHANGED) {
                this.abortCrafting("Crafting inventory or cursor changed. Check the cursor and grid before restarting.");
                return false;
            } else if (status == MapDuplicator.CraftingConfirmation.Status.TIMED_OUT) {
                this.abortCrafting("Timed out waiting for the server's crafting revision. Check the cursor and grid before restarting.");
                return false;
            } else if (status == MapDuplicator.CraftingConfirmation.Status.WAITING) {
                return false;
            } else {
                this.confirmation = null;
                return true;
            }
        } else {
            this.abortCrafting("Crafting menu changed. Check the cursor and grid before restarting.");
            return false;
        }
    }

    private boolean clickSlot(int slot, SlotActionType action) {
        if (this.validateCraftingState() && this.isValidSlot(slot) && this.mc.interactionManager != null && GrimUtils.inventoryClickClean()) {
            int gridEnd = this.craftingMenu instanceof PlayerScreenHandler ? 4 : 9;
            boolean canCraftAgain = this.craftingMenu.getSlot(1).getStack().getCount() > 1
                && this.craftingMenu.getSlot(2).getStack().getCount() > 1;
            int updates = MapDuplicator.CraftingConfirmation.resultUpdates(slot, gridEnd, canCraftAgain);
            if (updates > 0) {
                this.confirmation = new MapDuplicator.CraftingConfirmation(
                    this.craftingMenu, this.craftingMenu.syncId, this.craftingMenu.getRevision(), updates, System.nanoTime()
                );
            }

            if (!this.session.click(slot, 0, action)) {
                this.confirmation = null;
                return false;
            } else if (this.mc.player.currentScreenHandler != this.craftingMenu) {
                this.abortCrafting("Crafting menu changed. Check the cursor and grid before restarting.");
                return false;
            } else {
                if (action == SlotActionType.QUICK_MOVE && this.craftingMenu.getSlot(slot).hasStack()) {
                    this.confirmation = null;
                }

                this.captureCraftingState();
                return true;
            }
        } else {
            return false;
        }
    }

    private void returnCraftingSlot(int slot) {
        ItemStack before = this.craftingMenu.getSlot(slot).getStack().copy();
        if (this.clickSlot(slot, SlotActionType.QUICK_MOVE) && ItemStack.areEqual(before, this.craftingMenu.getSlot(slot).getStack())) {
            this.abortCrafting("Cannot return crafting items to inventory. Free space and clear the grid before restarting.");
        }
    }

    private boolean clearCraftingGrid() {
        if (!this.craftingMenu.getCursorStack().isEmpty()) {
            this.abortCrafting("Items remain on the cursor. Clear it before restarting.");
            return false;
        } else {
            int endSlot = this.craftingMenu instanceof PlayerScreenHandler ? 4 : 9;

            for (int slot = 1; slot <= endSlot; slot++) {
                if (this.craftingMenu.getSlot(slot).hasStack()) {
                    this.returnCraftingSlot(slot);
                    return false;
                }
            }

            return true;
        }
    }

    private int findNextEmptyMap() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = this.mc.player.getInventory().getStack(i);
            if (stack.getItem() == Items.MAP) {
                return SlotUtils.indexToId(i);
            }
        }

        for (int ix = 9; ix < 36; ix++) {
            ItemStack stack = this.mc.player.getInventory().getStack(ix);
            if (stack.getItem() == Items.MAP) {
                return SlotUtils.indexToId(ix);
            }
        }

        return -1;
    }

    private void finishCrafting() {
        if (this.clearCraftingGrid()) {
            this.isCrafting = false;
            if ((Boolean)this.showStatus.get()) {
                this.info("Map duplication completed! Duplicated %s maps.", new Object[]{this.currentTaskIndex});
            }

            this.toggle();
        }
    }

    private void abortCrafting(String reason) {
        if ((Boolean)this.showStatus.get()) {
            this.error(reason, new Object[0]);
        }

        this.toggle();
    }

    public String getInfoString() {
        return this.mapsToDuplicate + "/" + this.emptyMapsAvailable;
    }

    static final class CraftingConfirmation {
        static final long TIMEOUT_NANOS = 5000000000L;
        private final Object menu;
        private final int containerId;
        private final int requiredUpdates;
        private final long startedAt;
        private int lastReceivedRevision;
        private int receivedResults;
        private boolean fullSync;

        CraftingConfirmation(Object menu, int containerId, int revision, int requiredUpdates, long startedAt) {
            this.menu = menu;
            this.containerId = containerId;
            this.lastReceivedRevision = revision;
            this.requiredUpdates = requiredUpdates;
            this.startedAt = startedAt;
        }

        static int resultUpdates(int slot, int gridEnd, boolean canCraftAgain) {
            if (slot == 0) {
                return canCraftAgain ? 3 : 2;
            } else {
                return slot >= 1 && slot <= gridEnd ? 1 : 0;
            }
        }

        synchronized void observeSlot(int containerId, int slot, int revision) {
            if (containerId == this.containerId && slot == 0 && newer(revision, this.lastReceivedRevision)) {
                this.lastReceivedRevision = revision;
                this.receivedResults++;
            }
        }

        synchronized void observeContent(int containerId, int revision) {
            if (containerId == this.containerId && newer(revision, this.lastReceivedRevision)) {
                this.lastReceivedRevision = revision;
                this.fullSync = true;
            }
        }

        synchronized MapDuplicator.CraftingConfirmation.Status status(Object menu, int appliedRevision, boolean contentsMatch, long now) {
            if (menu == this.menu && contentsMatch) {
                if (!this.fullSync && this.receivedResults < this.requiredUpdates
                    || appliedRevision != this.lastReceivedRevision && !newer(appliedRevision, this.lastReceivedRevision)) {
                    return now - this.startedAt >= 5000000000L
                        ? MapDuplicator.CraftingConfirmation.Status.TIMED_OUT
                        : MapDuplicator.CraftingConfirmation.Status.WAITING;
                } else {
                    return MapDuplicator.CraftingConfirmation.Status.CONFIRMED;
                }
            } else {
                return MapDuplicator.CraftingConfirmation.Status.CHANGED;
            }
        }

        private static boolean newer(int revision, int previous) {
            int difference = revision - previous & 32767;
            return difference > 0 && difference < 16384;
        }

        static enum Status {
            WAITING,
            CONFIRMED,
            CHANGED,
            TIMED_OUT;

            private Status() {
            }
        }
    }

    private static class CraftingTask {
        public final int mapSlot;
        public final ItemStack mapStack;

        public CraftingTask(int mapSlot, ItemStack mapStack) {
            this.mapSlot = mapSlot;
            this.mapStack = mapStack;
        }
    }
}
