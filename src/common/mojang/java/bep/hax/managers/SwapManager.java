package bep.hax.managers;

import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.InventoryManager;
import java.util.function.BooleanSupplier;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public class SwapManager {
    private static SwapManager INSTANCE;
    private final InventoryManager inv = InventoryManager.getInstance();
    private Object owner;
    private int priority;
    private boolean silent;
    private int originalSlot = -1;
    private int heldSlot = -1;
    private ItemStack heldStack = ItemStack.EMPTY;
    private ItemStack resumeStack = ItemStack.EMPTY;
    private int pendingRestoreSlot = -1;
    private boolean pendingRestoreVisible;
    private boolean pendingRestoreToClient;
    private boolean returnOnly;
    private Object sessionPlayer;
    private Object sessionWorld;
    private Object sessionConnection;
    private int releaseTicks;
    private boolean actionConflict;
    private boolean glideBurstSending;
    private boolean foreignConflict;
    private boolean movedSinceTickEnd;
    private boolean postArmed;
    private boolean postPending;
    private boolean attackBlocked;
    private boolean inTickHead;
    private int pendingTeleportConfirms;
    private boolean pendingRelease;
    private boolean bouncing;
    private int lentSlot = -1;
    private boolean actingAsHeld;
    private Object resumeOwner;
    private int resumePriority;
    private boolean resumeSilent;
    private int resumeSlot = -1;
    private int resumeReleaseTicks;

    private SwapManager() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static SwapManager getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new SwapManager();
        }

        return INSTANCE;
    }

    public boolean hold(Object owner, int slot, int priority, int releaseDelay) {
        return this.hold(owner, slot, priority, true, releaseDelay);
    }

    public boolean hold(Object owner, int slot, int priority, boolean silent, int releaseDelay) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && MeteorClient.mc.getConnection() != null && Inventory.isHotbarSlot(slot)) {
            if (!this.checkDrift() || this.pendingRestoreSlot >= 0 || this.lentSlot >= 0 || DeepSwapManager.getInstance().isReservedByOther(owner, slot)) {
                return false;
            } else if (this.owner != null && this.owner != owner && priority <= this.priority) {
                return false;
            } else {
                if (silent || this.owner == owner && this.resumeOwner != null) {
                    this.syncSelection();
                }

                int baseline = this.clientSlot();
                boolean borrowing = this.owner == owner && this.resumeOwner != null;
                boolean visible = borrowing ? !this.silent : !silent;
                if (this.inv.getServerSlot() != slot) {
                    if (this.actionConflict || this.usingMainHandItem() || !this.swapTo(slot, visible)) {
                        return false;
                    }
                } else if (visible) {
                    ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).setSelectedSlot(slot);
                }

                if (this.owner == null) {
                    this.originalSlot = baseline;
                }

                if (this.owner != owner) {
                    this.clearResume();
                }

                this.owner = owner;
                if (!borrowing) {
                    this.priority = priority;
                    this.silent = silent;
                    this.releaseTicks = Math.max(this.releaseTicks, releaseDelay);
                    this.pendingRelease = false;
                }

                this.heldSlot = slot;
                this.heldStack = MeteorClient.mc.player.getInventory().getItem(slot).copy();
                this.publishReservations();
                return true;
            }
        } else {
            return false;
        }
    }

    public boolean pulse(Object owner, int slot, int priority, int ticks) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && MeteorClient.mc.getConnection() != null && Inventory.isHotbarSlot(slot)) {
            if (!this.checkDrift() || this.pendingRestoreSlot >= 0 || this.lentSlot >= 0 || DeepSwapManager.getInstance().isReservedByOther(owner, slot)) {
                return false;
            } else if (this.owner != null && this.owner != owner) {
                if (this.resumeOwner != null) {
                    return false;
                } else if (this.inv.getServerSlot() == slot) {
                    return true;
                } else if (this.actionConflict || this.usingMainHandItem()) {
                    return false;
                } else if (!this.swapTo(slot, false)) {
                    return false;
                } else {
                    this.resumeOwner = this.owner;
                    this.resumePriority = this.priority;
                    this.resumeSilent = this.silent;
                    this.resumeSlot = this.heldSlot;
                    this.resumeStack = this.heldStack.copy();
                    this.resumeReleaseTicks = Math.max(1, this.releaseTicks);
                    this.owner = owner;
                    this.priority = Math.max(priority, this.resumePriority);
                    this.silent = true;
                    this.heldSlot = slot;
                    this.heldStack = MeteorClient.mc.player.getInventory().getItem(slot).copy();
                    this.releaseTicks = ticks;
                    this.pendingRelease = false;
                    this.publishReservations();
                    return true;
                }
            } else if (!this.hold(owner, slot, priority, true, ticks)) {
                return false;
            } else {
                this.releaseTicks = Math.max(this.releaseTicks, ticks);
                this.pendingRelease = false;
                return true;
            }
        } else {
            return false;
        }
    }

    public boolean isForeignSession(Object owner, int priority) {
        this.checkDrift();
        return this.owner != null && this.owner != owner && this.priority > priority;
    }

    public boolean isBorrowing(Object owner) {
        this.checkDrift();
        return this.owner == owner && this.resumeOwner != null;
    }

    public void scheduleRelease(Object owner, int ticks) {
        if (this.owner == owner && this.resumeOwner == null) {
            this.releaseTicks = Math.max(this.releaseTicks, ticks);
        }
    }

    public void releaseNow(Object owner) {
        if (this.owner == owner) {
            if (!this.actionConflict && !this.usingMainHandItem() && this.inTickHead) {
                this.doRelease();
            } else {
                this.releaseTicks = 0;
                this.pendingRelease = true;
            }
        }
    }

    public void onUserAction() {
        if (MeteorClient.mc.player != null && MeteorClient.mc.getConnection() != null) {
            DeepSwapManager.getInstance().onUserAction();
            this.checkDrift();
            if (this.pendingRestoreSlot >= 0) {
                this.restorePending();
            } else {
                if (this.owner != null) {
                    if (this.silent) {
                        this.clearResume();
                        this.doRelease();
                    } else {
                        this.returnBorrowed();
                    }
                } else {
                    this.inv.syncToClient();
                }
            }
        }
    }

    public void onUserAttack() {
        if (!this.attackBlocked) {
            this.onUserAction();
        }
    }

    public boolean bounce(int via) {
        if (MeteorClient.mc.player == null || MeteorClient.mc.getConnection() == null || !Inventory.isHotbarSlot(via)) {
            return false;
        } else if (!this.checkDrift() || this.pendingRestoreSlot >= 0) {
            return false;
        } else if (!this.actionConflict && this.inTickHead && !this.usingMainHandItem()) {
            int slot = this.inv.getServerSlot();
            if (slot != via && Inventory.isHotbarSlot(slot)) {
                this.bouncing = true;

                try {
                    if (!this.inv.setSlotForced(via)) {
                        this.oweReturn(slot, false);
                        return false;
                    }

                    if (!this.inv.setSlotForced(slot)) {
                        this.oweReturn(slot, false);
                        return false;
                    }
                } finally {
                    this.bouncing = false;
                }

                return true;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    public boolean borrow(Object owner, int slot, BooleanSupplier action) {
        if (!this.canBorrow(owner, slot)) {
            return false;
        } else if (this.inv.getServerSlot() != slot) {
            this.bouncing = true;

            boolean borrowed;
            try {
                if (this.inv.setSlotForced(slot)) {
                    this.lentSlot = slot;
                    return this.actAsHeld(slot, action);
                }

                borrowed = false;
            } finally {
                this.bouncing = false;
            }

            return borrowed;
        } else {
            return this.actAsHeld(slot, action);
        }
    }

    public boolean canBorrow(Object owner, int slot) {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.level != null
            && MeteorClient.mc.getConnection() != null
            && MeteorClient.mc.isSameThread()
            && Inventory.isHotbarSlot(slot)) {
            return !this.bouncing
                    && this.checkDrift()
                    && Inventory.isHotbarSlot(this.inv.getServerSlot())
                    && !DeepSwapManager.getInstance().isReservedByOther(owner, slot)
                ? borrowAllowed(
                    this.inTickHead,
                    this.usingMainHandItem(),
                    this.pendingRestoreSlot >= 0,
                    this.actionConflict,
                    this.foreignConflict,
                    this.glideBurstSending || this.isGlideBurstOnlyConflict()
                )
                : false;
        } else {
            return false;
        }
    }

    static boolean borrowAllowed(
        boolean inTickHead, boolean usingMainHand, boolean restoreOwed, boolean actionConflict, boolean foreignConflict, boolean burstSending
    ) {
        return inTickHead && !usingMainHand && !restoreOwed && !foreignConflict && (!actionConflict || burstSending);
    }

    public void syncSelection() {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.gameMode != null
            && MeteorClient.mc.isSameThread()
            && this.inTickHead
            && !this.actionConflict) {
            MeteorClient.mc.gameMode.ensureHasSentCarriedItem();
            this.checkDrift();
        }
    }

    public boolean actAsHeld(int slot, BooleanSupplier action) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.isSameThread() && Inventory.isHotbarSlot(slot) && this.inv.getServerSlot() == slot) {
            PlayerInventoryAccessor inventory = (PlayerInventoryAccessor)MeteorClient.mc.player.getInventory();
            int visible = inventory.getSelectedSlot();
            boolean outer = this.actingAsHeld;
            this.actingAsHeld = true;

            boolean held;
            try {
                inventory.setSelectedSlot(slot);
                held = action.getAsBoolean();
            } finally {
                inventory.setSelectedSlot(visible);
                this.actingAsHeld = outer;
            }

            return held;
        } else {
            return false;
        }
    }

    public boolean isActingAsHeld() {
        return this.actingAsHeld && MeteorClient.mc.isSameThread();
    }

    public boolean isActionConflictTick() {
        return this.actionConflict;
    }

    public void glideBurst(boolean sending) {
        this.glideBurstSending = sending;
    }

    public boolean isGlideBurstOnlyConflict() {
        return this.actionConflict && !this.foreignConflict && this.inTickHead && this.inv.startAwaitsTick();
    }

    public boolean isPostPending() {
        return this.postPending;
    }

    public boolean isAttackBlockedTick() {
        return this.attackBlocked;
    }

    public boolean isAttackResetReady() {
        int slot = this.inv.getServerSlot();
        return this.inTickHead
            && this.pendingTeleportConfirms == 0
            && !this.pendingRelease
            && !this.bouncing
            && this.resumeOwner == null
            && Inventory.isHotbarSlot(slot)
            && (this.owner == null || this.heldSlot == slot && this.priority <= 30);
    }

    public boolean isHolding(Object owner) {
        this.checkDrift();
        return this.pendingRestoreSlot < 0 && this.owner == owner;
    }

    public int referenceSlot() {
        this.checkDrift();
        return this.owner != null ? this.originalSlot : this.clientSlot();
    }

    public int getServerSlot() {
        return this.inv.getServerSlot();
    }

    @EventHandler
    private void onPacketSend(Sent event) {
        if (MeteorClient.mc.getConnection() != null && event.connection == MeteorClient.mc.getConnection().getConnection()) {
            if (this.postArmed && postListed(event.packet)) {
                this.postPending = true;
            }

            if (blocksAttack(event.packet)) {
                this.attackBlocked = true;
            }

            if (!(event.packet instanceof ServerboundInteractPacket)
                && !(event.packet instanceof ServerboundUseItemPacket)
                && !(event.packet instanceof ServerboundUseItemOnPacket)
                && !(event.packet instanceof ServerboundPlayerCommandPacket)) {
                if (event.packet instanceof ServerboundPlayerActionPacket packet
                    && (packet.getAction() == Action.RELEASE_USE_ITEM || packet.getAction() == Action.STAB)) {
                    this.actionConflict = true;
                    this.foreignConflict = true;
                } else if (event.packet instanceof ServerboundAcceptTeleportationPacket) {
                    this.pendingTeleportConfirms++;
                } else if (event.packet instanceof ServerboundMovePlayerPacket) {
                    if (this.pendingTeleportConfirms > 0) {
                        this.pendingTeleportConfirms--;
                    } else {
                        this.actionConflict = false;
                        this.foreignConflict = false;
                        this.attackBlocked = false;
                        this.postPending = false;
                        this.postArmed = true;
                        this.movedSinceTickEnd = true;
                        this.inTickHead = false;
                    }
                } else if (event.packet instanceof ServerboundClientTickEndPacket) {
                    if (!this.movedSinceTickEnd) {
                        this.actionConflict = this.foreignConflict = this.attackBlocked = this.postPending = false;
                        this.postArmed = true;
                    }

                    this.movedSinceTickEnd = false;
                    this.inTickHead = false;
                } else if (event.packet instanceof ServerboundPongPacket) {
                    this.postArmed = this.postPending = false;
                }
            } else {
                this.actionConflict = true;
                if (!this.glideBurstSending) {
                    this.foreignConflict = true;
                }
            }
        }
    }

    static boolean postListed(Packet<?> packet) {
        return packet instanceof ServerboundSetCarriedItemPacket
            || packet instanceof ServerboundPlayerAbilitiesPacket
            || packet instanceof ServerboundInteractPacket
            || packet instanceof ServerboundUseItemOnPacket
            || packet instanceof ServerboundUseItemPacket
            || packet instanceof ServerboundPlayerActionPacket
            || packet instanceof ServerboundPlayerCommandPacket;
    }

    static boolean blocksAttack(Packet<?> packet) {
        if (packet instanceof ServerboundUseItemPacket || packet instanceof ServerboundUseItemOnPacket) {
            return true;
        } else if (packet instanceof ServerboundInteractPacket && !((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)packet).isAttackPacket()) {
            return true;
        } else if (packet instanceof ServerboundPlayerActionPacket action) {
            return switch (action.getAction()) {
                case RELEASE_USE_ITEM, START_DESTROY_BLOCK, STOP_DESTROY_BLOCK, ABORT_DESTROY_BLOCK -> true;
                default -> false;
            };
        } else {
            return false;
        }
    }

    private boolean usingMainHandItem() {
        return MeteorClient.mc.player != null
            && MeteorClient.mc.player.isUsingItem()
            && MeteorClient.mc.player.getUsedItemHand() == InteractionHand.MAIN_HAND;
    }

    @EventHandler(
        priority = 200
    )
    private void onTickPre(Pre event) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            this.inTickHead = true;
            this.checkDrift();
            if (!this.actionConflict && !this.usingMainHandItem()) {
                this.returnBorrowed();
                if (this.pendingRelease) {
                    if (this.pendingRestoreSlot >= 0) {
                        this.restorePending();
                    } else if (this.owner != null) {
                        this.doRelease();
                    }
                }
            }
        }
    }

    @EventHandler(
        priority = -200
    )
    private void onTickPost(Post event) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            this.checkDrift();
            if (this.owner != null && this.releaseTicks > 0 && --this.releaseTicks == 0) {
                if (!this.actionConflict && !this.usingMainHandItem()) {
                    this.pendingRelease = true;
                } else {
                    this.releaseTicks = 1;
                }
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.pendingRestoreSlot = -1;
        this.returnOnly = false;
        this.lentSlot = -1;
        this.clearSession();
        this.sessionPlayer = this.sessionWorld = this.sessionConnection = null;
        this.actionConflict = false;
        this.foreignConflict = false;
        this.attackBlocked = false;
        this.postArmed = this.postPending = false;
        this.glideBurstSending = false;
        this.movedSinceTickEnd = false;
        this.inTickHead = false;
        this.pendingTeleportConfirms = 0;
    }

    private boolean checkDrift() {
        Object connection = MeteorClient.mc.getConnection();
        if (this.sessionPlayer != MeteorClient.mc.player
            || this.sessionWorld != MeteorClient.mc.level
            || this.sessionConnection != connection
            || MeteorClient.mc.player != null && !MeteorClient.mc.player.isAlive()) {
            this.pendingRestoreSlot = -1;
            this.returnOnly = false;
            this.lentSlot = -1;
            this.clearSession();
            this.sessionPlayer = MeteorClient.mc.player;
            this.sessionWorld = MeteorClient.mc.level;
            this.sessionConnection = connection;
        }

        if (!this.bouncing && this.pendingRestoreSlot < 0) {
            if (this.lentSlot >= 0) {
                if (this.inv.getServerSlot() == this.lentSlot) {
                    return true;
                }

                this.lentSlot = -1;
            }

            if (this.owner != null && this.inv.getServerSlot() != this.heldSlot) {
                this.clearSession();
                return false;
            } else if (this.owner != null && !HeldItemIdentity.matches(this.heldStack, MeteorClient.mc.player.getInventory().getItem(this.heldSlot))) {
                this.pendingRestoreSlot = this.silent ? this.clientSlot() : this.originalSlot;
                this.pendingRestoreVisible = !this.silent;
                this.pendingRestoreToClient = this.silent;
                this.returnOnly = false;
                this.clearSession();
                return false;
            } else {
                return true;
            }
        } else {
            return true;
        }
    }

    private void doRelease() {
        if (this.pendingRestoreSlot < 0) {
            if (this.resumeOwner != null && !HeldItemIdentity.matches(this.resumeStack, MeteorClient.mc.player.getInventory().getItem(this.resumeSlot))
                )
             {
                this.clearResume();
            }

            this.pendingRestoreSlot = this.resumeOwner != null ? this.resumeSlot : (!this.silent ? this.originalSlot : this.clientSlot());
            this.pendingRestoreVisible = this.resumeOwner != null ? !this.resumeSilent : !this.silent;
            this.pendingRestoreToClient = this.resumeOwner == null && this.silent;
            this.returnOnly = false;
        }

        this.pendingRelease = true;
        this.restorePending();
    }

    private void restorePending() {
        if (!this.returnOnly
            && this.resumeOwner != null
            && MeteorClient.mc.player != null
            && !HeldItemIdentity.matches(this.resumeStack, MeteorClient.mc.player.getInventory().getItem(this.resumeSlot))) {
            this.clearResume();
            this.pendingRestoreSlot = this.silent ? this.clientSlot() : this.originalSlot;
            this.pendingRestoreVisible = !this.silent;
            this.pendingRestoreToClient = this.silent;
        }

        if (MeteorClient.mc.player != null && MeteorClient.mc.getConnection() != null) {
            int target = this.pendingRestoreToClient ? this.clientSlot() : this.pendingRestoreSlot;
            if (Inventory.isHotbarSlot(target)) {
                if (this.swapTo(target, this.pendingRestoreVisible)) {
                    this.pendingRestoreSlot = -1;
                    this.pendingRelease = false;
                    if (this.returnOnly) {
                        this.returnOnly = false;
                    } else if (this.resumeOwner != null) {
                        this.owner = this.resumeOwner;
                        this.priority = this.resumePriority;
                        this.silent = this.resumeSilent;
                        this.heldSlot = this.resumeSlot;
                        this.heldStack = this.resumeStack.copy();
                        this.releaseTicks = Math.max(1, this.resumeReleaseTicks);
                        this.clearResume();
                    } else {
                        this.clearSession();
                    }

                    this.publishReservations();
                }
            }
        }
    }

    private void returnBorrowed() {
        if (this.lentSlot >= 0) {
            this.bouncing = true;

            try {
                if (this.inv.setSlotForced(this.owner != null ? this.heldSlot : this.clientSlot())) {
                    this.lentSlot = -1;
                }
            } finally {
                this.bouncing = false;
            }
        }
    }

    private boolean swapTo(int slot, boolean visible) {
        int before = this.inv.getServerSlot();
        this.bouncing = true;

        boolean swapped;
        try {
            if (this.inv.setSlotForced(slot)) {
                if (visible) {
                    ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).setSelectedSlot(slot);
                }

                return true;
            }

            this.oweReturn(before, false);
            swapped = false;
        } finally {
            this.bouncing = false;
        }

        return swapped;
    }

    private void oweReturn(int slot, boolean visible) {
        if (this.pendingRestoreSlot < 0 && Inventory.isHotbarSlot(slot) && this.inv.getServerSlot() != slot) {
            this.pendingRestoreSlot = slot;
            this.pendingRestoreVisible = visible;
            this.pendingRestoreToClient = false;
            this.returnOnly = true;
            this.pendingRelease = true;
        }
    }

    private void publishReservations() {
        DeepSwapManager.getInstance().updateHeldReservations(this.owner, this.heldSlot, this.resumeOwner, this.resumeSlot);
    }

    private void clearSession() {
        this.owner = null;
        this.priority = 0;
        this.silent = true;
        this.originalSlot = -1;
        this.heldSlot = -1;
        this.heldStack = ItemStack.EMPTY;
        this.releaseTicks = 0;
        this.pendingRelease = this.pendingRestoreSlot >= 0;
        this.clearResume();
    }

    private void clearResume() {
        this.resumeOwner = null;
        this.resumePriority = 0;
        this.resumeSilent = true;
        this.resumeSlot = -1;
        this.resumeStack = ItemStack.EMPTY;
        this.resumeReleaseTicks = 0;
        this.publishReservations();
    }

    private int clientSlot() {
        return ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot();
    }

    public static final class Priority {
        public static final int FEED = 2;
        public static final int PRECHARGE = 3;
        public static final int MINING = 10;
        public static final int WEAPON = 20;
        public static final int STRIKE = 22;
        public static final int SURROUND = 25;
        public static final int CRYSTAL = 30;
        public static final int PLACE = 35;
        public static final int PEARL = 40;

        public Priority() {
        }
    }
}
