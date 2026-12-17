package bep.hax.util;

import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.mixin.accessor.UpdateSelectedSlotS2CPacketAccessor;
import bep.hax.modules.ContainerSession;
import bep.hax.modules.InventoryAutomation;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.PlayerInput;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import net.minecraft.network.packet.s2c.play.UpdateSelectedSlotS2CPacket;
import net.minecraft.network.packet.c2s.play.TeleportConfirmC2SPacket;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInputC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.network.packet.c2s.play.ClientTickEndC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket.Mode;
import java.util.HashMap;
import java.util.Map;

public class InventoryManager {
    private static InventoryManager INSTANCE;
    /** Longest a slot stays blocked when the server never answers: 2 s at 50 ms a tick. */
    private static final int MAX_GUARD_TICKS = 40;
    private volatile int serverSlot = -1;
    private volatile int lastSentSlot = -1;
    private boolean sendingPacket = false;
    private boolean isEating = false;
    private volatile boolean serverSprinting;
    private volatile PlayerInput serverInput = PlayerInput.DEFAULT;
    private ClickSlotC2SPacket lastClick;
    private volatile boolean joinSyncPending;
    private final InventoryManager.ActionWindow window = new InventoryManager.ActionWindow();
    /** (syncId << 32 | slot) -> click sent, still waiting for the server's answer. */
    private final Map<Long, InventoryManager.PendingClick> slotGuardUntil = new HashMap<>();

    /** Guard entry: revision we sent, tick we sent on, max ticks before the guard expires. */
    private record PendingClick(int revision, int sentTick, int maxTicks) {}

    private static long key(int syncId, int slot) {
        return (long)syncId << 32 | slot & 0xffffffffL;
    }

    private InventoryManager() {
        MeteorClient.EVENT_BUS.subscribe(this);
        this.joinSyncPending = MeteorClient.mc.player != null && MeteorClient.mc.getNetworkHandler() != null;
    }

    public static InventoryManager getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new InventoryManager();
        }

        return INSTANCE;
    }

    @EventHandler
    public void onPacketSend(Send event) {
        if (MeteorClient.mc.getNetworkHandler() != null && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
            if (!this.sendingPacket) {
                if (!event.isCancelled()) {
                    if (event.packet instanceof UpdateSelectedSlotC2SPacket packet) {
                        int packetSlot = packet.getSelectedSlot();
                        if (!PlayerInventory.isValidHotbarIndex(packetSlot) || this.serverSlot == packetSlot) {
                            event.cancel();
                            return;
                        }

                        if (this.lastSentSlot == packetSlot) {
                            event.cancel();
                            this.setSlotForced(packetSlot);
                            return;
                        }
                    }
                }
            }
        }
    }

    @EventHandler(
        priority = 200
    )
    public void onPacketSent(Sent event) {
        if (MeteorClient.mc.getNetworkHandler() != null && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
            if (event.packet instanceof ClientCommandC2SPacket packet) {
                this.serverSprinting = sprintingAfter(this.serverSprinting, packet.getMode());
                if (packet.getMode() == Mode.START_FALL_FLYING) {
                    this.window.start();
                }
            } else if (event.packet instanceof UpdateSelectedSlotC2SPacket packetx) {
                this.serverSlot = packetx.getSelectedSlot();
                this.lastSentSlot = packetx.getSelectedSlot();
            } else if (event.packet instanceof PlayerInputC2SPacket packetx) {
                this.serverInput = packetx.input();
            } else if (event.packet instanceof ClickSlotC2SPacket packetx) {
                this.lastClick = packetx;
                this.window.click();
            } else if (event.packet instanceof PlayerMoveC2SPacket) {
                this.window.movement();
            } else if (event.packet instanceof ClientTickEndC2SPacket) {
                this.window.tickEnd();
            } else if (event.packet instanceof TeleportConfirmC2SPacket) {
                this.window.teleportAccepted();
            }
        }
    }

    static boolean sprintingAfter(boolean sprinting, Mode action) {
        return switch (action) {
            case START_SPRINTING -> true;
            case STOP_SPRINTING -> false;
            default -> sprinting;
        };
    }

    static boolean respawnEndsSprint(byte dataToKeep) {
        return (dataToKeep & 2) == 0;
    }

    public boolean isServerSprinting() {
        return this.serverSprinting;
    }

    public PlayerInput getServerInput() {
        return this.serverInput;
    }

    public boolean clickedThisInterval() {
        return this.window.clicked();
    }

    public boolean startAwaitsTick() {
        return this.window.started();
    }

    public boolean inventoryClickClean() {
        return MeteorClient.mc.player != null
            && MeteorClient.mc.getNetworkHandler() != null
            && GrimUtils.inventoryClickClean(this.serverInput, this.serverSprinting);
    }

    @EventHandler(
        priority = 200
    )
    public void onPacketReceive(Receive event) {
        if (MeteorClient.mc.getNetworkHandler() == null || event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
            if (event.packet instanceof UpdateSelectedSlotS2CPacket packet) {
                this.serverSlot = ((UpdateSelectedSlotS2CPacketAccessor)(Object)packet).getSlot();
            } else if (event.packet instanceof PlayerRespawnS2CPacket packet && respawnEndsSprint(packet.flag())) {
                this.serverSprinting = false;
                this.serverInput = PlayerInput.DEFAULT;
            }
        }
    }

    @EventHandler
    public void onGameJoined(GameJoinedEvent event) {
        this.joinSyncPending = true;
        this.syncSlotOnJoin();
    }

    @EventHandler
    public void onJoinTick(Pre event) {
        if (this.joinSyncPending) {
            this.syncSlotOnJoin();
        }
    }

    private void syncSlotOnJoin() {
        if (MeteorClient.mc.player == null || MeteorClient.mc.getNetworkHandler() == null) {
            return;
        }

        this.joinSyncPending = false;
        this.forceSlot(((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot());
    }

    /** Sends the held slot even when the server is already on it: the anticheat never hears the slot restored at login. */
    public boolean forceSlot(int barSlot) {
        if (MeteorClient.mc.getNetworkHandler() == null || !PlayerInventory.isValidHotbarIndex(barSlot)) {
            return false;
        }

        ClientPlayNetworkHandler connection = MeteorClient.mc.getNetworkHandler();
        boolean previous = this.sendingPacket;
        this.sendingPacket = true;

        try {
            connection.sendPacket(new UpdateSelectedSlotC2SPacket(barSlot));
        } finally {
            this.sendingPacket = previous;
        }

        if (MeteorClient.mc.getNetworkHandler() == connection) {
            this.serverSlot = barSlot;
            this.lastSentSlot = barSlot;
            return true;
        } else {
            return false;
        }
    }

    @EventHandler
    public void onDisconnect(GameLeftEvent event) {
        this.joinSyncPending = false;
        this.serverSlot = -1;
        this.lastSentSlot = -1;
        this.isEating = false;
        this.serverSprinting = false;
        this.serverInput = PlayerInput.DEFAULT;
        this.lastClick = null;
        this.window.reset();
        this.slotGuardUntil.clear();
    }

    public boolean setSlotForced(int barSlot) {
        if (MeteorClient.mc.getNetworkHandler() == null || !PlayerInventory.isValidHotbarIndex(barSlot)) {
            return false;
        } else if (this.serverSlot == barSlot) {
            return true;
        } else if (this.sendingPacket) {
            return false;
        } else {
            ClientPlayNetworkHandler connection = MeteorClient.mc.getNetworkHandler();
            this.sendingPacket = true;

            boolean bounce;
            try {
                if (this.lastSentSlot == barSlot) {
                    int bounceSlotValue = bounceSlot(barSlot, this.serverSlot);
                    connection.sendPacket(new UpdateSelectedSlotC2SPacket(bounceSlotValue));
                    if (MeteorClient.mc.getNetworkHandler() != connection || this.lastSentSlot != bounceSlotValue) {
                        return false;
                    }
                }

                connection.sendPacket(new UpdateSelectedSlotC2SPacket(barSlot));
                bounce = MeteorClient.mc.getNetworkHandler() == connection && this.serverSlot == barSlot;
            } finally {
                this.sendingPacket = false;
            }

            return bounce;
        }
    }

    static int bounceSlot(int barSlot, int serverSlot) {
        return serverSlot >= 0 && serverSlot < 9 && serverSlot != barSlot ? serverSlot : (barSlot + 1) % 9;
    }

    public boolean click(ScreenHandler menu, int slot, int button, SlotActionType input) {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.interactionManager != null
            && MeteorClient.mc.getNetworkHandler() != null
            && MeteorClient.mc.player.currentScreenHandler == menu
            && this.inventoryClickClean()
            && (ViaProtocolUtil.hidesClickPackets() || !this.slotPending(menu, slot))) {
            ClientPlayNetworkHandler connection = MeteorClient.mc.getNetworkHandler();
            ClickSlotC2SPacket previous = this.lastClick;
            int revision = menu.getRevision();
            ItemStack[] before = ContainerSession.capture(menu);
            ItemStack offhand = MeteorClient.mc.player.getInventory().getStack(40).copy();
            MeteorClient.mc.interactionManager.clickSlot(menu.syncId, slot, button, input, MeteorClient.mc.player);
            boolean viaClick = false;
            boolean sent;
            if (this.lastClick == previous) {
                if (ViaProtocolUtil.hidesClickPackets()
                    && MeteorClient.mc.player != null
                    && MeteorClient.mc.player.currentScreenHandler == menu) {
                    // ViaFabricPlus 1.21.4 and older replaces the vanilla click packet with its own,
                    // so the local prediction was made and the click is on its way through Via.
                    viaClick = true;
                    sent = true;
                } else {
                    if (MeteorClient.mc.player != null && MeteorClient.mc.player.currentScreenHandler == menu) {
                        ContainerSession.restore(menu, before);
                        if (input == SlotActionType.SWAP && button == 40) {
                            MeteorClient.mc.player.getInventory().setStack(40, offhand);
                        }
                    }

                    return false;
                }
            } else {
                sent = MeteorClient.mc.getNetworkHandler() == connection
                    && this.lastClick != null
                    && this.lastClick.syncId() == menu.syncId
                    && this.lastClick.slot() == slot
                    && this.lastClick.button() == button
                    && this.lastClick.actionType() == input;
            }

            if (sent) {
                this.armClickGuard(menu, slot, revision, before);
                if (viaClick) {
                    this.window.click();
                    InventoryAutomation.get().noteLocalClick();
                }
            }

            return sent;
        } else {
            return false;
        }
    }

    /** True while a click on this slot is still waiting for the server's answer. */
    public boolean slotPending(ScreenHandler menu, int slot) {
        long key = key(menu.syncId, slot);
        InventoryManager.PendingClick pending = this.slotGuardUntil.get(key);
        if (pending == null) {
            return false;
        }

        int now = TickPacer.clientTick();
        // The server answers by bumping the screen revision, or the guard runs out.
        if (menu.getRevision() != pending.revision || now - pending.sentTick > pending.maxTicks) {
            this.slotGuardUntil.remove(key);
            return false;
        }

        return true;
    }

    private void armSlotGuard(ScreenHandler menu, int slot, int revision) {
        int ticks = Math.max(2, PingTracker.get().latencyOr(100) / 50 * 2 + 2);
        this.slotGuardUntil.put(key(menu.syncId, slot), new InventoryManager.PendingClick(revision, TickPacer.clientTick(), Math.min(ticks, MAX_GUARD_TICKS)));
    }

    /** Blocks every slot the click changed until the server answers, plus the clicked slot itself. */
    public void armClickGuard(ScreenHandler menu, int slot, int revision, ItemStack[] before) {
        this.armSlotGuard(menu, slot, revision);
        int slots = Math.min(menu.slots.size(), before.length - 1);

        for (int i = 0; i < slots; i++) {
            if (!ItemStack.areEqual(before[i], menu.getSlot(i).getStack())) {
                this.armSlotGuard(menu, i, revision);
            }
        }
    }

    /** True while a click that changed this inventory slot is still waiting for the server's answer. */
    public boolean slotPendingForInventory(ScreenHandler menu, int invSlot) {
        if (menu == null || MeteorClient.mc.player == null) {
            return false;
        } else {
            for (int i = 0; i < menu.slots.size(); i++) {
                Slot slot = menu.getSlot(i);
                if (slot.inventory == MeteorClient.mc.player.getInventory() && slot.getIndex() == invSlot) {
                    return this.slotPending(menu, i);
                }
            }

            return false;
        }
    }

    public void syncToClient() {
        if (MeteorClient.mc.player != null) {
            if (this.isDesynced()) {
                this.setSlotForced(((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot());
            }
        }
    }

    public boolean isDesynced() {
        return MeteorClient.mc.player == null
            ? false
            : ((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot() != this.serverSlot;
    }

    public int getServerSlot() {
        return MeteorClient.mc.player == null ? -1 : this.serverSlot;
    }

    public int getLastSentSlot() {
        return this.lastSentSlot;
    }

    public void setEating(boolean eating) {
        this.isEating = eating;
    }

    public boolean isEating() {
        if (this.isEating) {
            return true;
        } else {
            ClientPlayerEntity player = MeteorClient.mc.player;
            return player != null && player.isUsingItem() && player.getActiveItem().get(DataComponentTypes.FOOD) != null;
        }
    }

    static final class ActionWindow {
        private boolean clicked;
        private boolean started;
        private boolean moved;
        private int teleportReplies;

        ActionWindow() {
        }

        synchronized void click() {
            this.clicked = true;
        }

        synchronized void start() {
            this.started = true;
        }

        synchronized void movement() {
            if (this.teleportReplies > 0) {
                this.teleportReplies--;
            } else {
                this.clicked = this.started = false;
                this.moved = true;
            }
        }

        synchronized void teleportAccepted() {
            this.teleportReplies++;
        }

        synchronized void tickEnd() {
            if (!this.moved) {
                this.clicked = this.started = false;
            }

            this.moved = false;
        }

        synchronized boolean clicked() {
            return this.clicked;
        }

        synchronized boolean started() {
            return this.started;
        }

        synchronized void reset() {
            this.clicked = this.started = this.moved = false;
            this.teleportReplies = 0;
        }
    }

    public interface IPlayerInteractEntityC2SPacket {
        boolean isAttackPacket();

        int getTargetEntityId();
    }

    public static enum VelocityMode {
        NORMAL,
        WALLS,
        GRIM_SKIP;

        private VelocityMode() {
        }
    }
}
