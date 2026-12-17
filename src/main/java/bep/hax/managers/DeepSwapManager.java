package bep.hax.managers;

import bep.hax.config.BepSettings;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.modules.ElytraBounce;
import bep.hax.util.ChestSwapGlide;
import bep.hax.util.ChestSwapReconciler;
import bep.hax.util.InventoryManager;
import bep.hax.util.LogUtil;
import bep.hax.util.PingTracker;
import bep.hax.util.TickPacer;
import bep.hax.util.ViaProtocolUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.movement.elytrafly.ElytraFlightModes;
import meteordevelopment.meteorclient.systems.modules.movement.elytrafly.ElytraFly;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.Hand;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

public class DeepSwapManager {
    private static final int MAX_SESSIONS = 3;
    private static final int SETTLE_COOLDOWN = 10;
    private static final int SETTLE_GAP_OK = 2;
    private static final int WANT_MAX_AGE = 3;
    private static final int MAX_STAGE_REDO = 6;
    private static final int MAX_RESTORE_REDO = 6;
    private static DeepSwapManager INSTANCE;
    private final List<DeepSwapManager.Session> sessions = new ArrayList<>();
    private final DeepSwapManager.SessionContext context = new DeepSwapManager.SessionContext();
    private DeepSwapManager.HeldReservations heldReservations = new DeepSwapManager.HeldReservations(null, -1, null, -1);
    private boolean clickedThisTick;
    private boolean wantSettle = true;
    private boolean settleWanted;
    private boolean settleActive;
    private int settleCooldown;
    private Object settleOwner;
    private boolean settleStarved;
    private int urgentUntil = -1;
    private boolean settleUrgent;
    private int urgentSettleCooldown;
    private Object wantOwner;
    private int wantInvSlot = -1;
    private int wantPriority;
    private int wantDelay;
    private int wantPreferred = -1;
    private int wantAge;

    public void updateHeldReservations(Object owner, int slot, Object resumeOwner, int resumeSlot) {
        this.heldReservations = new DeepSwapManager.HeldReservations(owner, slot, resumeOwner, resumeSlot);
    }

    private DeepSwapManager() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static DeepSwapManager getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new DeepSwapManager();
        }

        return INSTANCE;
    }

    public boolean enabled() {
        return BepSettings.deepSwap();
    }

    public int reach(Object owner, Predicate<ItemStack> match, int priority, int restoreDelay, boolean allowSettle) {
        if (this.enabled() && MeteorClient.mc.player != null) {
            DeepSwapManager.Session session = this.session(owner);
            if (session != null
                && !session.restoring
                && this.verify(session)
                && match.test(MeteorClient.mc.player.getInventory().getStack(session.hotbarSlot))) {
                this.scheduleRestore(owner, restoreDelay);
                return session.hotbarSlot;
            } else {
                int invSlot = this.findInMain(owner, match);
                if (invSlot == -1) {
                    return -1;
                } else if (!this.stage(owner, invSlot, priority, restoreDelay, allowSettle, -1)) {
                    return -1;
                } else {
                    session = this.session(owner);
                    return session != null && this.verify(session) && match.test(MeteorClient.mc.player.getInventory().getStack(session.hotbarSlot))
                        ? session.hotbarSlot
                        : -1;
                }
            }
        } else {
            return -1;
        }
    }

    public boolean canReach(Object owner, Predicate<ItemStack> match) {
        return this.enabled() && MeteorClient.mc.player != null ? this.findInMain(owner, match) != -1 : false;
    }

    public int stagedSlot(Object owner) {
        DeepSwapManager.Session session = this.session(owner);
        if (session != null && !session.restoring) {
            return this.verify(session) ? session.hotbarSlot : -1;
        } else {
            return -1;
        }
    }

    public boolean stage(Object owner, int invSlot, int priority, int restoreDelay, boolean allowSettle, int preferred) {
        this.checkContext();
        if (MeteorClient.mc.player == null || MeteorClient.mc.getNetworkHandler() == null || MeteorClient.mc.interactionManager == null || !this.context.ready()) {
            return false;
        } else if (invSlot >= 9 && invSlot < 36) {
            if (!ViaProtocolUtil.hidesClickPackets()
                && InventoryManager.getInstance().slotPendingForInventory(MeteorClient.mc.player.playerScreenHandler, invSlot)) {
                return false;
            }

            DeepSwapManager.Session session = this.session(owner);
            if (session != null && session.restoring) {
                return false;
            } else if (this.isForeignHome(owner, invSlot)) {
                return false;
            } else {
                boolean live = session != null && this.verify(session);
                if (session != null && !live && this.sessions.contains(session)) {
                    // Restore in flight, rollback redo not possible this tick, or staged item not in place yet.
                    return false;
                }

                if (live) {
                    session.priority = priority;
                    session.allowSettle = allowSettle;
                    if (invSlot == session.homeSlot) {
                        this.restoreNow(owner);
                        return false;
                    }

                    if (!this.usable(owner, session.hotbarSlot)) {
                        this.restoreNow(owner);
                        return false;
                    }
                }

                if (MeteorClient.mc.player.getInventory().getStack(invSlot).isEmpty()) {
                    return false;
                } else if (!this.canClickIgnoringMovement()) {
                    return false;
                } else {
                    int hotbarSlot = live ? session.hotbarSlot : this.pickSlot(owner, preferred);
                    if (!PlayerInventory.isValidHotbarIndex(hotbarSlot)) {
                        return false;
                    } else if (!live && !this.makeRoom(priority)) {
                        return false;
                    } else if (this.movementClean()) {
                        if (this.clickBudgetSpent()) {
                            return false;
                        } else {
                            if (!live) {
                                session = new DeepSwapManager.Session(owner);
                                session.priority = priority;
                                session.allowSettle = allowSettle;
                                session.hotbarSlot = hotbarSlot;
                                session.homeSlot = invSlot;
                                session.homeStack = MeteorClient.mc.player.getInventory().getStack(hotbarSlot).copy();
                            }

                            if (!this.heldByOther(owner, hotbarSlot) && this.click(session, invSlot)) {
                                if (!live) {
                                    this.sessions.add(session);
                                }

                                session.staged(MeteorClient.mc.player.getInventory().getStack(hotbarSlot).getItem());
                                session.restoreTicks = Math.max(1, restoreDelay);
                                this.clearWant();
                                return true;
                            } else {
                                return false;
                            }
                        }
                    } else {
                        if (this.wantOwner == null || this.wantOwner == owner || allowSettle || !this.wantSettle) {
                            this.wantOwner = owner;
                            this.wantInvSlot = invSlot;
                            this.wantPriority = priority;
                            this.wantDelay = restoreDelay;
                            this.wantPreferred = preferred;
                            this.wantSettle = allowSettle;
                            this.wantAge = 0;
                        }

                        this.requestSettle(allowSettle, false);
                        return false;
                    }
                }
            }
        } else {
            return false;
        }
    }

    public boolean stageEquipment(Object owner, int invSlot, int priority, int restoreDelay, boolean allowSettle, int preferred, ItemStack returnedEquipment) {
        this.checkContext();
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null && ChestSwapReconciler.get().ready()) {
            DeepSwapManager.Session existing = this.session(owner);
            if (existing != null) {
                return !existing.restoring && existing.equipment != null && existing.homeSlot == invSlot && this.verify(existing);
            } else if (!this.movementClean()) {
                this.requestSettle(allowSettle, false);
                return false;
            } else if (!this.stage(owner, invSlot, priority, restoreDelay, allowSettle, preferred)) {
                return false;
            } else {
                DeepSwapManager.Session staged = this.session(owner);
                staged.equipment = new DeepSwapManager.EquipmentStage(
                    MeteorClient.mc.player.getInventory().getStack(staged.hotbarSlot), returnedEquipment
                );
                return true;
            }
        } else {
            return false;
        }
    }

    public void equipmentUsed(Object owner, ItemStack returnedEquipment) {
        DeepSwapManager.Session session = this.session(owner);
        if (session != null && session.equipment != null) {
            session.equipment.used(returnedEquipment);
        }
    }

    public boolean hasStage(Object owner) {
        return this.session(owner) != null;
    }

    public void scheduleRestore(Object owner, int ticks) {
        DeepSwapManager.Session session = this.session(owner);
        if (session != null && !session.restoring) {
            session.restoreTicks = Math.max(session.restoreTicks, ticks);
        }
    }

    public void restoreNow(Object owner) {
        this.checkContext();
        if (this.wantOwner == owner) {
            this.clearWant();
        }

        DeepSwapManager.Session session = this.session(owner);
        if (session != null) {
            session.requestRestore();
            this.serviceRestore(session, true);
        }
    }

    public void onUserAction() {
        if (!this.sessions.isEmpty() && MeteorClient.mc.player != null) {
            int selected = ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot();

            for (DeepSwapManager.Session session : this.sessions.toArray(new DeepSwapManager.Session[0])) {
                if (session.hotbarSlot == selected) {
                    session.restoring = true;
                    this.tryRestore(session, false);
                }
            }
        }
    }

    public ItemStack maskedStack(int slot) {
        if (!this.sessions.isEmpty() && MeteorClient.mc.player != null) {
            PlayerInventory inventory = MeteorClient.mc.player.getInventory();
            if (inventory.getSelectedSlot() == slot) {
                return null;
            } else {
                for (DeepSwapManager.Session session : this.sessions) {
                    if (session.hotbarSlot == slot) {
                        ItemStack inHotbar = inventory.getStack(slot);
                        if (!inHotbar.isEmpty() && inHotbar.getItem() != session.stagedItem) {
                            return null;
                        }

                        ItemStack home = inventory.getStack(session.homeSlot);
                        return ItemStack.areItemsEqual(home, session.homeStack) ? home : session.homeStack;
                    }
                }

                return null;
            }
        } else {
            return null;
        }
    }

    public boolean consumeSettle() {
        if (!this.settleWanted) {
            return false;
        } else {
            this.settleWanted = false;
            if (MeteorClient.mc.player != null
                && MeteorClient.mc.world != null
                && MeteorClient.mc.player.isSneaking()
                && MeteorClient.mc.player.isOnGround()
                && this.wouldStepOffEdge()) {
                return false;
            } else if (MeteorClient.mc.player != null && this.jumpOwed()) {
                if (ChestSwapGlide.startOwesJump()) {
                    this.settleStarved = true;
                }

                return false;
            } else {
                this.settleActive = true;
                return true;
            }
        }
    }

    public boolean yieldSettle() {
        boolean waiting = this.settleWanted || this.settleStarved;
        this.settleStarved = false;
        return waiting;
    }

    private boolean jumpOwed() {
        PlayerInput keys = MeteorClient.mc.player.input.playerInput;
        ElytraFly fly = (ElytraFly)Modules.get().get(ElytraFly.class);
        boolean hover = fly != null
            && fly.isActive()
            && (Boolean)fly.autoHover.get()
            && fly.flightMode.get() != ElytraFlightModes.Bounce
            && keys.sneak()
            && MeteorClient.mc.player.isGliding();
        return settleVetoed(
            ChestSwapGlide.startOwesJump(),
            InventoryManager.getInstance().startAwaitsTick(),
            ElytraBounce.ownsJumpKey(),
            jumpCouldStartGlide(keys.jump(), MeteorClient.mc.player.isGliding(), this.gliderWorn()),
            hover
        );
    }

    static boolean settleVetoed(boolean startOwesJump, boolean startOnWire, boolean bounceOwnsJump, boolean jumpCouldStartGlide, boolean hoverOnShift) {
        return startOwesJump || startOnWire || bounceOwnsJump || jumpCouldStartGlide || hoverOnShift;
    }

    static boolean jumpCouldStartGlide(boolean jump, boolean fallFlying, boolean glider) {
        return jump && !fallFlying && glider;
    }

    private boolean gliderWorn() {
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            if (LivingEntity.canGlideWith(MeteorClient.mc.player.getEquippedStack(slot), slot)) {
                return true;
            }
        }

        return false;
    }

    public boolean reserveInventoryClick(boolean allowSettle) {
        if (MeteorClient.mc.player == null
            || MeteorClient.mc.getNetworkHandler() == null
            || MeteorClient.mc.interactionManager == null
            || this.clickBudgetSpent()
            || MeteorClient.mc.player.isSpectator()) {
            return false;
        } else if (!InventoryManager.getInstance().inventoryClickClean()) {
            this.requestSettle(allowSettle, false);
            return false;
        } else {
            this.clickedThisTick = true;
            return true;
        }
    }

    public void claimUrgentClick() {
        this.urgentUntil = TickPacer.clientTick() + 1;
    }

    public void releaseUrgentClick() {
        this.urgentUntil = -1;
    }

    public boolean reserveUrgentClick() {
        this.claimUrgentClick();
        if (MeteorClient.mc.player == null
            || MeteorClient.mc.getNetworkHandler() == null
            || MeteorClient.mc.interactionManager == null
            || MeteorClient.mc.player.isSpectator()) {
            return false;
        } else if (!InventoryManager.getInstance().inventoryClickClean()) {
            this.requestSettle(true, true);
            return false;
        } else if (this.intervalSpent()) {
            return false;
        } else {
            this.clickedThisTick = true;
            return true;
        }
    }

    private boolean clickBudgetSpent() {
        return this.intervalSpent() || TickPacer.clientTick() <= this.urgentUntil;
    }

    private boolean intervalSpent() {
        return this.clickedThisTick || InventoryManager.getInstance().clickedThisInterval();
    }

    public void requestSettleFor(Object owner) {
        if (this.requestSettle(true, false) && this.settleOwner == null) {
            this.settleOwner = owner;
        }
    }

    public boolean settledFor(Object owner) {
        return this.settleActive && this.settleOwner == owner;
    }

    private boolean wouldStepOffEdge() {
        Vec3d delta = MeteorClient.mc.player.getVelocity();
        Box box = MeteorClient.mc.player.getBoundingBox();
        double step = MeteorClient.mc.player.getStepHeight();
        return MeteorClient.mc
            .world
            .isSpaceEmpty(
                MeteorClient.mc.player,
                new Box(
                    box.minX + 1.0E-7 + delta.x,
                    box.minY - step - 1.0E-7,
                    box.minZ + 1.0E-7 + delta.z,
                    box.maxX - 1.0E-7 + delta.x,
                    box.minY,
                    box.maxZ - 1.0E-7 + delta.z
                )
            );
    }

    @EventHandler(
        priority = 200
    )
    private void onTickPre(Pre event) {
        this.checkContext();
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            this.context.tick(MeteorClient.mc.player.playerScreenHandler.getRevision());
            this.settleActive = false;
            this.clickedThisTick = false;
            if (this.settleCooldown > 0) {
                this.settleCooldown--;
            }

            if (this.urgentSettleCooldown > 0) {
                this.urgentSettleCooldown--;
            }

            if (this.wantOwner != null && ++this.wantAge > 3) {
                this.clearWant();
            }

            if (!this.sessions.isEmpty() && this.context.ready()) {
                int selected = ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot();

                for (DeepSwapManager.Session session : this.sessions.toArray(new DeepSwapManager.Session[0])) {
                    if (!session.restoring
                        && session.equipment == null
                        && session.hotbarSlot == selected
                        && !ownHold(this.heldReservations, session.owner, session.hotbarSlot)) {
                        session.restoring = true;
                    }

                    if (!session.restoring
                        && this.stageTakenBack(session, MeteorClient.mc.player.getInventory().getStack(session.hotbarSlot))) {
                        this.redoStage(session);
                    }

                    if (session.restoring) {
                        this.serviceRestore(session, true);
                    }
                }
            }
        }
    }

    private void checkContext() {
        if (this.context.connectionChanged(MeteorClient.mc.getNetworkHandler(), MeteorClient.mc.player, !this.sessions.isEmpty())) {
            this.sessions.clear();
            this.clearWant();
        }
    }

    @EventHandler(
        priority = -200
    )
    private void onTickPost(Post event) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            if (this.settleActive) {
                boolean landed = this.clickedThisTick;

                for (DeepSwapManager.Session session : this.sessions.toArray(new DeepSwapManager.Session[0])) {
                    if (session.restoring) {
                        this.serviceRestore(session, true);
                        if (!this.sessions.contains(session)) {
                            landed = true;
                        }
                    }
                }

                if (!landed && this.wantOwner != null) {
                    landed = this.stage(this.wantOwner, this.wantInvSlot, this.wantPriority, this.wantDelay, this.wantSettle, this.wantPreferred);
                }

                this.settleCooldown = landed ? 2 : 10;
                if (this.settleUrgent && !landed) {
                    this.urgentSettleCooldown = 2;
                }

                if (landed) {
                    this.settleStarved = false;
                }
            }

            this.settleActive = false;
            this.settleWanted = false;
            this.settleUrgent = false;
            this.settleOwner = null;

            for (DeepSwapManager.Session sessionx : this.sessions.toArray(new DeepSwapManager.Session[0])) {
                if (!sessionx.restoring && this.verify(sessionx) && sessionx.restoreTicks > 0 && --sessionx.restoreTicks == 0) {
                    sessionx.restoring = true;
                }
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.sessions.clear();
        this.updateHeldReservations(null, -1, null, -1);
        this.clearWant();
        this.clickedThisTick = false;
        this.settleWanted = false;
        this.settleActive = false;
        this.settleOwner = null;
        this.settleStarved = false;
        this.settleCooldown = 0;
        this.settleUrgent = false;
        this.urgentSettleCooldown = 0;
        this.urgentUntil = -1;
    }

    private DeepSwapManager.Session session(Object owner) {
        for (DeepSwapManager.Session session : this.sessions) {
            if (session.owner == owner) {
                return session;
            }
        }

        return null;
    }

    private boolean makeRoom(int priority) {
        if (this.sessions.size() < 3) {
            return true;
        } else {
            DeepSwapManager.Session weakest = null;

            for (DeepSwapManager.Session session : this.sessions) {
                if (session.priority < priority && (weakest == null || session.priority < weakest.priority)) {
                    weakest = session;
                }
            }

            if (weakest != null && !weakest.restoring) {
                this.restoreNow(weakest.owner);
            }

            return false;
        }
    }

    private int designatedSlot() {
        return BepSettings.inventorySwapSlot() - 1;
    }

    private int pickSlot(Object owner, int preferred) {
        int designated = this.designatedSlot();
        if (this.usable(owner, designated)) {
            return designated;
        } else {
            return this.usable(owner, preferred) ? preferred : this.autoSlot(owner);
        }
    }

    private int autoSlot(Object owner) {
        int selected = ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot();
        int best = -1;
        int bestCost = Integer.MAX_VALUE;
        int bestDist = -1;

        for (int i = 0; i < 9; i++) {
            if (this.usable(owner, i)) {
                int cost = MeteorClient.mc.player.getInventory().getStack(i).isEmpty() ? 0 : 1;
                int dist = Math.abs(i - selected);
                if (cost < bestCost || cost == bestCost && dist >= bestDist) {
                    best = i;
                    bestCost = cost;
                    bestDist = dist;
                }
            }
        }

        return best;
    }

    private boolean usable(Object owner, int slot) {
        if (!PlayerInventory.isValidHotbarIndex(slot)) {
            return false;
        } else if (((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot() == slot || slot == ChestSwapGlide.reservedPairSlot()) {
            return false;
        } else if (InventoryManager.getInstance().slotPendingForInventory(MeteorClient.mc.player.playerScreenHandler, slot)) {
            return false;
        } else {
            return this.heldByOther(owner, slot) ? false : !this.isReservedByOther(owner, slot);
        }
    }

    public boolean isReservedByOther(Object owner, int slot) {
        for (DeepSwapManager.Session session : this.sessions) {
            if (session.owner != owner && (session.hotbarSlot == slot || session.homeSlot == slot)) {
                return true;
            }
        }

        return false;
    }

    public boolean heldByOther(Object owner, int slot) {
        SwapManager swap = SwapManager.getInstance();
        return this.heldReservations.conflicts(owner, slot)
            || conflictsWithHeldSlot(slot, swap.getServerSlot(), swap.isForeignSession(owner, Integer.MIN_VALUE));
    }

    static boolean conflictsWithHeldSlot(int slot, int heldSlot, boolean otherOwnerHolds) {
        return slot == heldSlot && otherOwnerHolds;
    }

    static boolean ownHold(DeepSwapManager.HeldReservations reservations, Object owner, int slot) {
        return reservations.owner() == owner && reservations.slot() == slot;
    }

    private boolean isForeignHome(Object owner, int invSlot) {
        for (DeepSwapManager.Session session : this.sessions) {
            if (session.owner != owner && session.homeSlot == invSlot) {
                return true;
            }
        }

        return false;
    }

    private int findInMain(Object owner, Predicate<ItemStack> match) {
        PlayerInventory inventory = MeteorClient.mc.player.getInventory();

        for (int i = 9; i < 36; i++) {
            ItemStack stack = inventory.getStack(i);
            if (!stack.isEmpty() && match.test(stack) && !this.isForeignHome(owner, i)) {
                return i;
            }
        }

        return -1;
    }

    private void serviceRestore(DeepSwapManager.Session session, boolean allowSettle) {
        if (session.restoreSent && !this.restoreSettled(session)) {
            return;
        }

        this.tryRestore(session, allowSettle);
    }

    private void tryRestore(DeepSwapManager.Session session, boolean allowSettle) {
        if (session.restoreSent) {
            return;
        }

        if (session.equipment == null
            || ChestSwapReconciler.get().ready() && !SwapManager.getInstance().isHolding(session.owner) && !SwapManager.getInstance().isActionConflictTick()) {
            if (this.verify(session)) {
                int target = this.restoreSlot(session);
                if (target == -1) {
                    this.sessions.remove(session);
                } else if (MeteorClient.mc.player.getInventory().getStack(session.hotbarSlot).isEmpty() && session.homeStack.isEmpty()) {
                    this.sessions.remove(session);
                } else if (this.canClickIgnoringMovement()) {
                    if (!this.heldByOther(session.owner, session.hotbarSlot)) {
                        if (!this.movementClean()) {
                            if (allowSettle) {
                                this.requestSettle(session.allowSettle, false);
                            }
                        } else if (!this.clickBudgetSpent()) {
                            int revision = MeteorClient.mc.player.playerScreenHandler.getRevision();
                            if (this.click(session, target)) {
                                if (ViaProtocolUtil.hidesClickPackets()) {
                                    // Via rewrites the click packet: send the swap and finish without waiting for an ack.
                                    this.sessions.remove(session);
                                } else {
                                    // Keep the session until the server answers the restore click; a restore it
                                    // takes back is redone instead of being left in the hotbar.
                                    session.restoreSent = true;
                                    session.restoreRevision = revision;
                                    session.restoreSentAt = TickPacer.clientTick();
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private boolean restoreSettled(DeepSwapManager.Session session) {
        if (MeteorClient.mc.player == null) {
            return false;
        }

        PlayerScreenHandler menu = MeteorClient.mc.player.playerScreenHandler;
        boolean answered = menu.getRevision() != session.restoreRevision;
        boolean expired = TickPacer.clientTick() - session.restoreSentAt > Math.max(10, PingTracker.get().latencyOr(150) / 50 * 2 + 4);
        if (!answered && !expired) {
            return false;
        }

        PlayerInventory inventory = MeteorClient.mc.player.getInventory();
        ItemStack inHotbar = inventory.getStack(session.hotbarSlot);
        if (HeldItemIdentity.matches(session.homeStack, inHotbar)) {
            this.sessions.remove(session);
            return false;
        } else if (session.recognizes(inHotbar)) {
            session.restoreSent = false;
            if (++session.restoreAttempts > MAX_RESTORE_REDO) {
                LogUtil.warn("Deep swap dropped: the server kept taking back the restore in hotbar slot " + (session.hotbarSlot + 1) + ".");
                this.sessions.remove(session);
                return false;
            }

            return true;
        } else {
            LogUtil.warn("Deep swap dropped: the inventory moved while restoring hotbar slot " + (session.hotbarSlot + 1) + ".");
            this.sessions.remove(session);
            return false;
        }
    }

    private boolean stageTakenBack(DeepSwapManager.Session session, ItemStack inHotbar) {
        if (session.restoring || session.restoreSent || MeteorClient.mc.player == null || session.stagedItem == null && session.equipment == null) {
            return false;
        }

        if (!HeldItemIdentity.matches(session.homeStack, inHotbar)) {
            return false;
        }

        ItemStack atHome = MeteorClient.mc.player.getInventory().getStack(session.homeSlot);
        if (atHome.isEmpty()) {
            return false;
        } else {
            return session.equipment != null ? session.equipment.recognizes(atHome) : atHome.getItem() == session.stagedItem;
        }
    }

    private boolean redoStage(DeepSwapManager.Session session) {
        if (MeteorClient.mc.player == null) {
            return false;
        }

        int now = TickPacer.clientTick();
        if (now < session.redoAt
            || !this.canClickIgnoringMovement()
            || !this.movementClean()
            || this.clickBudgetSpent()
            || this.heldByOther(session.owner, session.hotbarSlot)) {
            return false;
        }

        if (now - session.redoAt > 10) {
            session.redoAttempts = 0;
        }

        if (session.redoAttempts >= MAX_STAGE_REDO) {
            LogUtil.warn("Deep swap dropped: the server kept taking back the staged item in hotbar slot " + (session.hotbarSlot + 1) + ".");
            this.sessions.remove(session);
            return false;
        }

        session.redoAttempts++;
        session.redoAt = now + 2;
        if (this.click(session, session.homeSlot)) {
            session.staged(MeteorClient.mc.player.getInventory().getStack(session.hotbarSlot).getItem());
            return true;
        } else {
            return false;
        }
    }

    private boolean requestSettle(boolean allowed, boolean urgent) {
        if (!allowed || this.settleActive || settleCooling(urgent, this.settleCooldown, this.urgentSettleCooldown)) {
            return false;
        } else if (MeteorClient.mc.player != null
            && !MeteorClient.mc.player.hasVehicle()
            && !MeteorClient.mc.player.isClimbing()
            && (!MeteorClient.mc.player.isGliding() || !MeteorClient.mc.player.isTouchingWater() && !MeteorClient.mc.player.isInLava())) {
            this.settleWanted = true;
            if (urgent) {
                this.settleUrgent = true;
            }

            return true;
        } else {
            return false;
        }
    }

    static boolean settleCooling(boolean urgent, int cooldown, int urgentCooldown) {
        return (urgent ? urgentCooldown : cooldown) > 0;
    }

    private boolean canClickIgnoringMovement() {
        if (MeteorClient.mc.player == null
            || MeteorClient.mc.getNetworkHandler() == null
            || MeteorClient.mc.interactionManager == null
            || !MeteorClient.mc.player.isAlive()
            || MeteorClient.mc.player.isSpectator()) {
            return false;
        } else if (MeteorClient.mc.player.currentScreenHandler != MeteorClient.mc.player.playerScreenHandler) {
            return false;
        } else {
            return !MeteorClient.mc.player.currentScreenHandler.getCursorStack().isEmpty()
                ? false
                : !MeteorClient.mc.player.isUsingItem() || MeteorClient.mc.player.getActiveHand() != Hand.MAIN_HAND;
        }
    }

    private boolean movementClean() {
        return InventoryManager.getInstance().inventoryClickClean();
    }

    private boolean verify(DeepSwapManager.Session session) {
        if (!this.sessions.contains(session)) {
            return false;
        } else if (MeteorClient.mc.player == null) {
            this.sessions.remove(session);
            return false;
        } else {
            this.checkContext();
            if (this.sessions.contains(session) && session.restoreSent) {
                // Local prediction already swapped the stacks; wait for the server's answer before judging.
                return false;
            } else if (this.sessions.contains(session) && this.context.ready()) {
                ItemStack inHotbar = MeteorClient.mc.player.getInventory().getStack(session.hotbarSlot);
                if (session.recognizes(inHotbar) && this.restoreSlot(session) != -1) {
                    return true;
                } else if (this.stageTakenBack(session, inHotbar)) {
                    // The server rolled the stage back: stage it again instead of dropping the session.
                    return this.redoStage(session);
                } else {
                    LogUtil.warn("Deep swap dropped: the inventory moved under the staged item, leaving it in hotbar slot " + (session.hotbarSlot + 1) + ".");
                    this.sessions.remove(session);
                    return false;
                }
            } else {
                return false;
            }
        }
    }

    private int restoreSlot(DeepSwapManager.Session session) {
        if (MeteorClient.mc.player == null) {
            return -1;
        } else {
            PlayerInventory inventory = MeteorClient.mc.player.getInventory();
            if (HeldItemIdentity.matches(session.homeStack, inventory.getStack(session.homeSlot))) {
                return session.homeSlot;
            } else {
                if (session.homeStack.isEmpty()) {
                    for (int i = 9; i < 36; i++) {
                        if (inventory.getStack(i).isEmpty() && !this.isForeignHome(session.owner, i)) {
                            return i;
                        }
                    }
                }

                return -1;
            }
        }
    }

    private boolean click(DeepSwapManager.Session session, int invSlot) {
        if (this.heldByOther(session.owner, session.hotbarSlot)) {
            return false;
        }

        if (MeteorClient.mc.player == null) {
            return false;
        }

        PlayerScreenHandler menu = MeteorClient.mc.player.playerScreenHandler;
        // InventoryManager.click already guards invSlot; also guard the hotbar slot this swap writes to.
        if (!ViaProtocolUtil.hidesClickPackets()
            && InventoryManager.getInstance().slotPendingForInventory(menu, session.hotbarSlot)) {
            return false;
        }

        ItemStack source = MeteorClient.mc.player.getInventory().getStack(invSlot).copy();
        ItemStack hotbar = MeteorClient.mc.player.getInventory().getStack(session.hotbarSlot).copy();
        this.clickedThisTick = true;
        if (!InventoryManager.getInstance().click(menu, invSlot, session.hotbarSlot, SlotActionType.SWAP)) {
            if (MeteorClient.mc.player.currentScreenHandler == menu) {
                MeteorClient.mc.player.getInventory().setStack(invSlot, source);
                MeteorClient.mc.player.getInventory().setStack(session.hotbarSlot, hotbar);
            }

            return false;
        } else {
            boolean exchanged = ItemStack.areEqual(MeteorClient.mc.player.getInventory().getStack(session.hotbarSlot), source)
                && ItemStack.areEqual(MeteorClient.mc.player.getInventory().getStack(invSlot), hotbar);
            if (!exchanged) {
                LogUtil.warn("Deep swap refused: the dispatched click did not exchange the expected stacks.");
            }

            return exchanged;
        }
    }

    private void clearWant() {
        this.wantOwner = null;
        this.wantInvSlot = -1;
        this.wantPriority = 0;
        this.wantDelay = 0;
        this.wantPreferred = -1;
        this.wantAge = 0;
    }

    static final class EquipmentStage {
        private final ItemStack input;
        private ItemStack returned;
        private boolean used;

        EquipmentStage(ItemStack input, ItemStack returned) {
            this.input = input.copy();
            this.returned = returned.copy();
        }

        void used(ItemStack returned) {
            this.returned = returned.copy();
            this.used = true;
        }

        boolean recognizes(ItemStack stack) {
            return HeldItemIdentity.matches(this.input, stack) || this.used && HeldItemIdentity.matches(this.returned, stack);
        }
    }

    record HeldReservations(Object owner, int slot, Object resumeOwner, int resumeSlot) {
        boolean conflicts(Object candidateOwner, int candidateSlot) {
            return this.owner != null && this.owner != candidateOwner && this.slot == candidateSlot
                || this.resumeOwner != null && this.resumeOwner != candidateOwner && this.resumeSlot == candidateSlot;
        }
    }

    private static final class Session {
        private final Object owner;
        private int priority;
        private int hotbarSlot;
        private int homeSlot;
        private ItemStack homeStack;
        private Item stagedItem;
        private DeepSwapManager.EquipmentStage equipment;
        private int restoreTicks;
        private boolean allowSettle;
        private boolean restoring;
        private int redoAt;
        private int redoAttempts;
        private boolean restoreSent;
        private int restoreRevision;
        private int restoreSentAt;
        private int restoreAttempts;

        private Session(Object owner) {
            this.owner = owner;
            this.homeStack = ItemStack.EMPTY;
        }

        void staged(Item item) {
            this.stagedItem = item;
        }

        void requestRestore() {
            this.restoring = true;
        }

        boolean recognizes(ItemStack stack) {
            return this.equipment != null ? this.equipment.recognizes(stack) : stack.isEmpty() || stack.getItem() == this.stagedItem;
        }
    }

    static final class SessionContext {
        static final int SYNC_TIMEOUT = 100;
        private Object connection;
        private Object player;
        private boolean awaiting;
        private int waited;

        SessionContext() {
        }

        boolean connectionChanged(Object connection, Object player, boolean live) {
            if (connection != this.connection) {
                this.connection = connection;
                this.player = player;
                this.awaiting = false;
                this.waited = 0;
                return true;
            } else {
                if (player != this.player) {
                    this.player = player;
                    this.awaiting = live;
                    this.waited = 0;
                }

                return false;
            }
        }

        void tick(int inventoryStateId) {
            if (this.awaiting && (inventoryStateId != 0 || ++this.waited > 100)) {
                this.awaiting = false;
            }
        }

        boolean ready() {
            return !this.awaiting;
        }
    }
}
