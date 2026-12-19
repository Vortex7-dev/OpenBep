package bep.hax.modules;

import bep.hax.config.BepSettings;
import bep.hax.managers.DeepSwapManager;
import bep.hax.util.InventoryManager;
import bep.hax.util.ViaProtocolUtil;
import java.util.function.Predicate;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.OpenScreenEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.block.Blocks;
import net.minecraft.block.Block;
import net.minecraft.block.ChestBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.block.BlockState;
import net.minecraft.block.enums.ChestType;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.CraftRequestC2SPacket;
import net.minecraft.network.packet.c2s.play.RenameItemC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.network.packet.s2c.play.OpenScreenS2CPacket;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;

public final class ContainerSession {
    private static final long RESULT_TIMEOUT = 5000000000L;
    private static final long CLEANUP_TIMEOUT = 10000000000L;
    private final InventoryAutomation automation = InventoryAutomation.get();
    private ScreenHandler menu;
    private Object player;
    private Object level;
    private Screen screen;
    private boolean requireScreen;
    private ItemStack cursor = ItemStack.EMPTY;
    private volatile String failure;
    private volatile boolean active;
    private volatile boolean dispatching;
    private Packet<?> dispatchedPacket;
    private volatile boolean opening;
    private volatile boolean interactionSent;
    private volatile OpenScreenS2CPacket acknowledgement;
    private Predicate<ScreenHandlerType<?>> expectedType;
    private BlockPos target;
    private long started;
    private boolean cleanup;
    private boolean closeOnCleanup;
    private int returnSlot = -1;
    private long cleanupStarted;
    private volatile MenuRevision revision;
    private volatile int resultSlot = -1;
    private boolean tolerateForeignClicks;
    private volatile boolean foreignClick;

    public ContainerSession() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static ScreenHandlerType<?> typeAt(BlockPos pos) {
        BlockState state = MeteorClient.mc.world.getBlockState(pos);
        Block block = state.getBlock();
        if (block instanceof ChestBlock) {
            return state.get(ChestBlock.CHEST_TYPE) == ChestType.SINGLE ? ScreenHandlerType.GENERIC_9X3 : ScreenHandlerType.GENERIC_9X6;
        } else if (block == Blocks.BARREL || block == Blocks.ENDER_CHEST) {
            return ScreenHandlerType.GENERIC_9X3;
        } else if (block instanceof ShulkerBoxBlock) {
            return ScreenHandlerType.SHULKER_BOX;
        } else if (block == Blocks.ANVIL || block == Blocks.CHIPPED_ANVIL || block == Blocks.DAMAGED_ANVIL) {
            return ScreenHandlerType.ANVIL;
        } else if (block == Blocks.HOPPER) {
            return ScreenHandlerType.HOPPER;
        } else if (block == Blocks.DISPENSER || block == Blocks.DROPPER) {
            return ScreenHandlerType.GENERIC_3X3;
        } else if (block == Blocks.FURNACE) {
            return ScreenHandlerType.FURNACE;
        } else if (block == Blocks.BLAST_FURNACE) {
            return ScreenHandlerType.BLAST_FURNACE;
        } else if (block == Blocks.SMOKER) {
            return ScreenHandlerType.SMOKER;
        } else if (block == Blocks.BREWING_STAND) {
            return ScreenHandlerType.BREWING_STAND;
        } else {
            return block == Blocks.CRAFTER ? ScreenHandlerType.CRAFTER_3X3 : null;
        }
    }

    public synchronized boolean bind(ScreenHandler menu, boolean requireScreen) {
        if (this.active) {
            return this.menu() == menu;
        } else if (MeteorClient.mc.player != null
            && menu == MeteorClient.mc.player.currentScreenHandler
            && menu.getCursorStack().isEmpty()
            && this.automation.acquire(this)) {
            this.initialize(requireScreen);
            this.menu = menu;
            this.screen = MeteorClient.mc.currentScreen;
            this.active = true;
            return true;
        } else {
            return false;
        }
    }

    public synchronized boolean beginOpen(BlockPos target, Predicate<ScreenHandlerType<?>> expectedType) {
        if (!this.active
            && MeteorClient.mc.player != null
            && MeteorClient.mc.player.currentScreenHandler == MeteorClient.mc.player.playerScreenHandler
            && MeteorClient.mc.player.playerScreenHandler.getCursorStack().isEmpty()
            && this.automation.acquire(this)) {
            this.initialize(true);
            this.target = target;
            this.expectedType = expectedType;
            this.opening = true;
            this.active = true;
            return true;
        } else {
            return false;
        }
    }

    private void initialize(boolean requireScreen) {
        this.player = MeteorClient.mc.player;
        this.level = MeteorClient.mc.world;
        this.requireScreen = requireScreen;
        this.failure = null;
        this.cursor = ItemStack.EMPTY;
        this.tolerateForeignClicks = this.foreignClick = false;
        this.started = System.nanoTime();
    }

    public synchronized void tolerateForeignClicks() {
        if (this.active) {
            this.tolerateForeignClicks = true;
        }
    }

    public synchronized boolean interact(Runnable action) {
        if (this.active && this.opening) {
            this.dispatching = true;

            try {
                action.run();
            } finally {
                this.dispatching = false;
            }

            if (!this.interactionSent) {
                this.fail("Container interaction was not dispatched.");
            }

            return this.interactionSent;
        } else {
            return false;
        }
    }

    public synchronized ScreenHandler menu() {
        if (!this.active || this.cleanup || this.failure != null) {
            return null;
        } else if (MeteorClient.mc.player == this.player
            && MeteorClient.mc.world == this.level
            && MeteorClient.mc.player != null
            && !MeteorClient.mc.player.isDead()) {
            if (this.opening) {
                OpenScreenS2CPacket ack = this.acknowledgement;
                if (ack == null || MeteorClient.mc.player.currentScreenHandler == MeteorClient.mc.player.playerScreenHandler) {
                    if (System.nanoTime() - this.started > 5000000000L) {
                        this.fail("Container did not open.");
                    }

                    return null;
                }

                ScreenHandler current = MeteorClient.mc.player.currentScreenHandler;
                if (current.syncId != ack.getSyncId() || current.getType() != ack.getScreenHandlerType()) {
                    this.fail("A different container opened.");
                    return null;
                }

                this.menu = current;
                this.screen = MeteorClient.mc.currentScreen;
                this.opening = false;
            }

            if (ownsMenu(this.menu, MeteorClient.mc.player.currentScreenHandler, this.screen, MeteorClient.mc.currentScreen, this.requireScreen)
                && (!this.requireScreen || this.screen instanceof HandledScreen)) {
                return this.menu;
            } else {
                this.fail("Container or screen changed.");
                return null;
            }
        } else {
            this.fail("Player or world changed.");
            return null;
        }
    }

    public synchronized boolean click(int slot, int button, SlotActionType action) {
        return this.click(slot, button, action, -1);
    }

    public synchronized boolean click(int slot, int button, SlotActionType action, int resultSlot) {
        if (this.foreignClick) {
            return false;
        } else {
            ScreenHandler current = this.menu();
            if (current != null && MeteorClient.mc.interactionManager != null && slot >= 0 && slot < current.slots.size()) {
                if (!ItemStack.areEqual(this.cursor, current.getCursorStack())) {
                    this.fail("Cursor changed during the operation.");
                    return false;
                } else if (!this.automation.reserve(this)) {
                    return false;
                } else {
                    if (resultSlot >= 0) {
                        this.awaitResult(resultSlot);
                    }

                    return this.dispatchClick(current, slot, button, action);
                }
            } else {
                return false;
            }
        }
    }

    public synchronized boolean burstClick(int slot) {
        if (this.foreignClick) {
            return false;
        } else {
            ScreenHandler current = this.menu();
            if (current != null && MeteorClient.mc.interactionManager != null && slot >= 0 && slot < current.slots.size()) {
                if (!ItemStack.areEqual(this.cursor, current.getCursorStack())) {
                    this.fail("Cursor changed during the operation.");
                    return false;
                } else {
                    return this.automation.clean() && this.automation.clickedBy(this) ? this.dispatchClick(current, slot, 0, SlotActionType.QUICK_MOVE) : false;
                }
            } else {
                return false;
            }
        }
    }

    private boolean dispatchClick(ScreenHandler current, int slot, int button, SlotActionType action) {
        ItemStack[] before = capture(current);
        int revision = current.getRevision();
        this.dispatchedPacket = null;
        this.dispatching = true;

        try {
            MeteorClient.mc.interactionManager.clickSlot(current.syncId, slot, button, action, MeteorClient.mc.player);
        } finally {
            this.dispatching = false;
        }

        boolean viaClick = this.dispatchedPacket == null
            && ViaProtocolUtil.hidesClickPackets()
            && MeteorClient.mc.player != null
            && MeteorClient.mc.player.currentScreenHandler == current;
        if (this.dispatchedPacket instanceof ClickSlotC2SPacket packet
                && packet.getSyncId() == current.syncId
                && packet.getSlot() == slot
                && packet.getButton() == button
                && packet.getActionType() == action
            || viaClick) {
            InventoryManager.getInstance().armClickGuard(current, slot, revision, before);
            if (viaClick) {
                InventoryAutomation.get().noteLocalClick();
            }

            this.cursor = current.getCursorStack().copy();
            return true;
        } else {
            if (this.dispatchedPacket == null && MeteorClient.mc.player.currentScreenHandler == current) {
                restore(current, before);
            }

            this.fail(
                this.dispatchedPacket == null
                    ? "Inventory click was cancelled locally and rolled back."
                    : "Inventory click was replaced locally; inspect the menu before continuing."
            );
            return false;
        }
    }

    public static ItemStack[] capture(ScreenHandler menu) {
        ItemStack[] stacks = new ItemStack[menu.slots.size() + 1];

        for (int slot = 0; slot < menu.slots.size(); slot++) {
            stacks[slot] = menu.getSlot(slot).getStack().copy();
        }

        stacks[menu.slots.size()] = menu.getCursorStack().copy();
        return stacks;
    }

    public static void restore(ScreenHandler menu, ItemStack[] stacks) {
        int slots = Math.min(menu.slots.size(), stacks.length - 1);

        for (int pass = 0; pass < 2; pass++) {
            for (int slot = 0; slot < slots; slot++) {
                if (!ItemStack.areEqual(stacks[slot], menu.getSlot(slot).getStack())) {
                    menu.getSlot(slot).setStack(stacks[slot].copy());
                }
            }
        }

        menu.setCursorStack(stacks[stacks.length - 1].copy());
    }

    public synchronized void awaitResult(int slot) {
        this.resultSlot = slot;
        this.revision = new MenuRevision(this.menu.getRevision());
        this.started = System.nanoTime();
    }

    public synchronized boolean resultApplied(int updates, boolean expectedResult) {
        ScreenHandler current = this.menu();
        if (current != null && this.revision != null) {
            if (this.revision.applied(current.getRevision(), updates, expectedResult)) {
                return true;
            } else {
                if (System.nanoTime() - this.started > 5000000000L) {
                    this.fail("Timed out waiting for the server's result.");
                }

                return false;
            }
        } else {
            return false;
        }
    }

    public synchronized boolean close() {
        if (!this.active) {
            return true;
        } else if (this.foreignClick) {
            return false;
        } else {
            ScreenHandler current = this.menu();
            if (current == null) {
                return false;
            } else if (!ItemStack.areEqual(this.cursor, current.getCursorStack())) {
                this.fail("Cursor changed before closing the container.");
                return false;
            } else if (current.getCursorStack().isEmpty() && this.automation.clean() && this.dispatchClose(current)) {
                this.release();
                return true;
            } else {
                return false;
            }
        }
    }

    private boolean dispatchClose(ScreenHandler current) {
        this.dispatching = true;

        boolean sent;
        try {
            sent = closeExact(current);
        } finally {
            this.dispatching = false;
        }

        if (!sent) {
            this.fail("Container close was cancelled locally; the container stays open.");
        }

        return sent;
    }

    public static boolean closeExact(ScreenHandler menu) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.player.currentScreenHandler == menu) {
            if (!InventoryAutomation.get().sendExact(new CloseHandledScreenC2SPacket(menu.syncId)) && menu != MeteorClient.mc.player.playerScreenHandler) {
                return false;
            } else {
                if (MeteorClient.mc.currentScreen instanceof HandledScreen<?> screen && screen.getScreenHandler() == menu) {
                    MeteorClient.mc.player.closeScreen();
                } else {
                    MeteorClient.mc.player.currentScreenHandler = MeteorClient.mc.player.playerScreenHandler;
                }

                return true;
            }
        } else {
            return false;
        }
    }

    public synchronized void finish() {
        this.finish(-1);
    }

    public synchronized void finish(int returnSlot) {
        this.startCleanup(returnSlot, true);
    }

    public synchronized void returnCursor(int returnSlot) {
        this.startCleanup(returnSlot, false);
    }

    private void startCleanup(int returnSlot, boolean close) {
        if (this.active && !this.cleanup) {
            this.cleanup = true;
            this.closeOnCleanup = close;
            this.returnSlot = returnSlot;
            this.cleanupStarted = System.nanoTime();
            this.cleanupTick();
        }
    }

    static ContainerSession.Cleanup cleanupStep(
        boolean menuLive, boolean cursorTracked, boolean cursorEmpty, boolean returnSlotFree, boolean closeMenu, boolean expired
    ) {
        if (!menuLive) {
            return ContainerSession.Cleanup.RELEASE;
        } else if (!cursorEmpty) {
            return cursorTracked && returnSlotFree && !expired ? ContainerSession.Cleanup.RETURN_CURSOR : ContainerSession.Cleanup.SHOW_CURSOR;
        } else {
            return closeMenu && !expired ? ContainerSession.Cleanup.CLOSE : ContainerSession.Cleanup.RELEASE;
        }
    }

    private void cleanupTick() {
        ScreenHandler current = this.liveMenu();
        ItemStack carried = current == null ? ItemStack.EMPTY : current.getCursorStack();
        int slot = carried.isEmpty() ? -1 : this.returnSlot(current, carried);
        switch (cleanupStep(
            current != null,
            ItemStack.areEqual(this.cursor, carried),
            carried.isEmpty(),
            slot >= 0,
            current != null && this.closeOnCleanup && current != MeteorClient.mc.player.playerScreenHandler,
            System.nanoTime() - this.cleanupStarted > 10000000000L
        )) {
            case RETURN_CURSOR:
                if (this.requireScreen) {
                    stopMovement();
                }

                if (MeteorClient.mc.interactionManager != null && this.automation.reserve(this)) {
                    this.dispatchClick(current, slot, 0, SlotActionType.PICKUP);
                }
                break;
            case CLOSE:
                if (this.requireScreen) {
                    stopMovement();
                }

                if (this.automation.clean() && this.dispatchClose(current)) {
                    this.release();
                }
                break;
            case SHOW_CURSOR:
                if (current == MeteorClient.mc.player.playerScreenHandler && MeteorClient.mc.currentScreen == null) {
                    this.dispatching = true;

                    try {
                        MeteorClient.mc.setScreen(new InventoryScreen(MeteorClient.mc.player));
                    } finally {
                        this.dispatching = false;
                    }
                }

                this.release();
                break;
            case RELEASE:
                this.release();
        }
    }

    private ScreenHandler liveMenu() {
        return this.menu != null
                && MeteorClient.mc.player != null
                && MeteorClient.mc.player == this.player
                && MeteorClient.mc.world == this.level
                && !MeteorClient.mc.player.isDead()
                && MeteorClient.mc.player.currentScreenHandler == this.menu
            ? this.menu
            : null;
    }

    private int returnSlot(ScreenHandler menu, ItemStack carried) {
        if (accepts(menu, this.returnSlot, carried)) {
            return this.returnSlot;
        } else {
            for (int slot = 0; slot < menu.slots.size(); slot++) {
                if (accepts(menu, slot, carried)) {
                    return slot;
                }
            }

            return -1;
        }
    }

    private static boolean accepts(ScreenHandler menu, int index, ItemStack carried) {
        if (index >= 0 && index < menu.slots.size()) {
            Slot slot = menu.getSlot(index);
            if (slot.inventory == MeteorClient.mc.player.getInventory() && slot.getIndex() < 36 && slot.canInsert(carried)) {
                ItemStack stack = slot.getStack();
                return stack.isEmpty() || ItemStack.areItemsAndComponentsEqual(stack, carried) && stack.getCount() < slot.getMaxItemCount(stack);
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    public synchronized boolean abandon() {
        if (!abandonable(
            this.active,
            this.cleanup,
            this.opening,
            this.failure != null,
            this.acknowledgement != null,
            MeteorClient.mc.player != null && MeteorClient.mc.player.currentScreenHandler == MeteorClient.mc.player.playerScreenHandler
        )) {
            return false;
        } else {
            this.release();
            return true;
        }
    }

    static boolean abandonable(boolean active, boolean cleanup, boolean opening, boolean failed, boolean acknowledged, boolean inventoryMenu) {
        if (active && !cleanup) {
            return failed ? opening || inventoryMenu : opening && !acknowledged && inventoryMenu;
        } else {
            return false;
        }
    }

    public synchronized void release() {
        this.automation.release(this);
        this.active = this.opening = this.interactionSent = this.cleanup = this.closeOnCleanup = this.tolerateForeignClicks = this.foreignClick = false;
        this.returnSlot = -1;
        this.menu = null;
        this.screen = null;
        this.player = this.level = null;
        this.target = null;
        this.acknowledgement = null;
        this.revision = null;
        this.cursor = ItemStack.EMPTY;
    }

    public boolean active() {
        return this.active;
    }

    public String failure() {
        return this.failure;
    }

    public boolean closing() {
        return this.cleanup;
    }

    public boolean opening() {
        return this.opening;
    }

    private void fail(String reason) {
        this.failure = reason;
    }

    static boolean ownsMenu(Object expected, Object current, Object expectedScreen, Object currentScreen, boolean requireScreen) {
        return expected != null && expected == current && (!requireScreen || expectedScreen == currentScreen);
    }

    static boolean acceptsOpen(boolean opening, boolean sent, boolean acknowledged, boolean expectedType) {
        return opening && sent && !acknowledged && expectedType;
    }

    @EventHandler(
        priority = -200
    )
    private synchronized void onScreen(OpenScreenEvent event) {
        if (this.active && !this.dispatching && !event.isCancelled()) {
            if (this.opening) {
                OpenScreenS2CPacket ack = this.acknowledgement;
                if (ack == null
                    || !(
                        event.screen instanceof HandledScreen<?> next
                            && next.getScreenHandler().syncId == ack.getSyncId()
                            && next.getScreenHandler().getType() == ack.getScreenHandlerType()
                    )) {
                    this.fail("Screen changed before the intended container opened.");
                }
            } else if (this.requireScreen && event.screen != this.screen) {
                this.fail("Screen changed during the container operation.");
            }
        }
    }

    @EventHandler(
        priority = -200
    )
    private synchronized void onReceive(Receive event) {
        if (this.active && !event.isCancelled() && MeteorClient.mc.getNetworkHandler() != null && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
            if (event.packet instanceof OpenScreenS2CPacket packet) {
                if (!acceptsOpen(
                    this.opening,
                    this.interactionSent,
                    this.acknowledgement != null,
                    this.expectedType != null && this.expectedType.test(packet.getScreenHandlerType())
                )) {
                    this.fail("Unexpected container acknowledgement.");
                } else {
                    this.acknowledgement = packet;
                }
            }

            MenuRevision pending = this.revision;
            ScreenHandler current = this.menu;
            if (pending != null && current != null) {
                if (event.packet instanceof ScreenHandlerSlotUpdateS2CPacket packetx && packetx.getSyncId() == current.syncId && packetx.getSlot() == this.resultSlot) {
                    pending.observe(packetx.getRevision(), false);
                } else if (event.packet instanceof InventoryS2CPacket packetx && packetx.getSyncId() == current.syncId) {
                    pending.observe(packetx.getRevision(), true);
                }
            }
        }
    }

    @EventHandler
    private synchronized void onSent(Sent event) {
        if (this.active && MeteorClient.mc.getNetworkHandler() != null && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
            if (event.packet instanceof PlayerInteractBlockC2SPacket packet) {
                if (this.opening && this.dispatching && packet.getBlockHitResult().getBlockPos().equals(this.target)) {
                    this.interactionSent = true;
                } else {
                    this.fail("Another block interaction interrupted the container operation.");
                }
            } else if (!(event.packet instanceof ClickSlotC2SPacket) && !(event.packet instanceof CloseHandledScreenC2SPacket) && !(event.packet instanceof CraftRequestC2SPacket)) {
                if (event.packet instanceof RenameItemC2SPacket) {
                    if (this.dispatching) {
                        this.dispatchedPacket = event.packet;
                    }
                } else if (this.opening
                    && (
                        event.packet instanceof PlayerInteractEntityC2SPacket interact && !((InventoryManager.IPlayerInteractEntityC2SPacket)interact).isAttackPacket()
                            || event.packet instanceof PlayerInteractItemC2SPacket
                    )) {
                    this.fail("Another interaction interrupted the container opening.");
                }
            } else if (this.dispatching) {
                this.dispatchedPacket = event.packet;
            } else if (this.tolerateForeignClicks && event.packet instanceof ClickSlotC2SPacket) {
                this.foreignClick = true;
            } else {
                this.fail("Another inventory action interrupted the container operation.");
            }
        }
    }

    public synchronized boolean sendRequest(Runnable action) {
        if (this.foreignClick) {
            return false;
        } else {
            ScreenHandler current = this.menu();
            if (current != null && this.automation.clean()) {
                if (current.getCursorStack().isEmpty() && ItemStack.areEqual(this.cursor, current.getCursorStack())) {
                    this.dispatching = true;
                    this.dispatchedPacket = null;

                    try {
                        action.run();
                    } finally {
                        this.dispatching = false;
                    }

                    boolean sent = this.dispatchedPacket instanceof CraftRequestC2SPacket || this.dispatchedPacket instanceof RenameItemC2SPacket;
                    if (!sent) {
                        this.fail("Menu request was cancelled locally.");
                    }

                    return sent;
                } else {
                    this.fail("Cursor changed before the menu request.");
                    return false;
                }
            } else {
                return false;
            }
        }
    }

    @EventHandler
    private synchronized void onTickPre(Pre event) {
        if (this.active && MeteorClient.mc.player == this.player && MeteorClient.mc.world == this.level && MeteorClient.mc.player != null) {
            if (BepSettings.pauseOnLag() && TickRate.INSTANCE.getTimeSinceLastTick() > 2.0F) {
                long now = System.nanoTime();
                this.started = now;
                this.cleanupStarted = now;
            }

            if (this.cleanup) {
                this.cleanupTick();
            } else {
                if (this.foreignClick) {
                    this.foreignClick = false;
                    if (MeteorClient.mc.player.currentScreenHandler != this.menu || !ItemStack.areEqual(this.cursor, this.menu.getCursorStack())) {
                        this.fail("Another inventory action interrupted the container operation.");
                    }
                }

                if (this.requireScreen) {
                    if (this.failure == null || MeteorClient.mc.player.currentScreenHandler != MeteorClient.mc.player.playerScreenHandler) {
                        stopMovement();
                        if (!this.automation.clean()) {
                            DeepSwapManager.getInstance().reserveInventoryClick(true);
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    private synchronized void onTick(Post event) {
        if (this.active
            && (
                MeteorClient.mc.player != this.player
                    || MeteorClient.mc.world != this.level
                    || MeteorClient.mc.player == null
                    || MeteorClient.mc.player.isDead()
            )) {
            this.release();
        }
    }

    public static void stopMovement() {
        MeteorClient.mc.options.forwardKey.setPressed(false);
        MeteorClient.mc.options.backKey.setPressed(false);
        MeteorClient.mc.options.leftKey.setPressed(false);
        MeteorClient.mc.options.rightKey.setPressed(false);
        MeteorClient.mc.options.jumpKey.setPressed(false);
        MeteorClient.mc.options.sneakKey.setPressed(false);
        MeteorClient.mc.options.sprintKey.setPressed(false);
        if (MeteorClient.mc.player != null) {
            MeteorClient.mc.player.setSprinting(false);
        }
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        this.release();
    }

    static enum Cleanup {
        RETURN_CURSOR,
        CLOSE,
        SHOW_CURSOR,
        RELEASE;

        private Cleanup() {
        }
    }
}
