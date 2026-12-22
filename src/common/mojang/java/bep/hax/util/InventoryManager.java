package bep.hax.util;

import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.mixin.accessor.UpdateSelectedSlotS2CPacketAccessor;
import bep.hax.modules.ContainerSession;
import bep.hax.modules.InventoryAutomation;
import java.util.HashMap;
import java.util.Map;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public class InventoryManager {
    /** Longest a slot stays blocked when the server never answers: 2 s at 50 ms a tick. */
    private static final int MAX_GUARD_TICKS = 40;
    private static InventoryManager INSTANCE;
    private volatile int serverSlot = -1;
    private volatile int lastSentSlot = -1;
    private boolean sendingPacket = false;
    private boolean isEating = false;
    private volatile boolean serverSprinting;
    private volatile Input serverInput = Input.EMPTY;
    private ServerboundContainerClickPacket lastClick;
    private volatile boolean joinSyncPending;
    private final InventoryManager.ActionWindow window = new InventoryManager.ActionWindow();
    /** (containerId << 32 | slot) -> click sent, still waiting for the server's answer. */
    private final Map<Long, InventoryManager.PendingClick> slotGuardUntil = new HashMap<>();

    /** Guard entry: state id we sent, tick we sent on, max ticks before the guard expires. */
    private record PendingClick(int revision, int sentTick, int maxTicks) {}

    private static long key(int containerId, int slot) {
        return (long)containerId << 32 | slot & 0xFFFFFFFFL;
    }

    private InventoryManager() {
        MeteorClient.EVENT_BUS.subscribe(this);
        this.joinSyncPending = MeteorClient.mc.player != null && MeteorClient.mc.getConnection() != null;
    }

    public static InventoryManager getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new InventoryManager();
        }

        return INSTANCE;
    }

    @EventHandler
    public void onPacketSend(Send event) {
        if (MeteorClient.mc.getConnection() != null && event.connection == MeteorClient.mc.getConnection().getConnection()) {
            if (!this.sendingPacket) {
                if (!event.isCancelled()) {
                    if (event.packet instanceof ServerboundSetCarriedItemPacket packet) {
                        int packetSlot = packet.getSlot();
                        if (!Inventory.isHotbarSlot(packetSlot) || this.serverSlot == packetSlot) {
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
        if (MeteorClient.mc.getConnection() != null && event.connection == MeteorClient.mc.getConnection().getConnection()) {
            if (event.packet instanceof ServerboundPlayerCommandPacket packet) {
                this.serverSprinting = sprintingAfter(this.serverSprinting, packet.getAction());
                if (packet.getAction() == Action.START_FALL_FLYING) {
                    this.window.start();
                }
            } else if (event.packet instanceof ServerboundSetCarriedItemPacket packetx) {
                this.serverSlot = packetx.getSlot();
                this.lastSentSlot = packetx.getSlot();
            } else if (event.packet instanceof ServerboundPlayerInputPacket packetx) {
                this.serverInput = packetx.input();
            } else if (event.packet instanceof ServerboundContainerClickPacket packetx) {
                this.lastClick = packetx;
                this.window.click();
            } else if (event.packet instanceof ServerboundMovePlayerPacket) {
                this.window.movement();
            } else if (event.packet instanceof ServerboundClientTickEndPacket) {
                this.window.tickEnd();
            } else if (event.packet instanceof ServerboundAcceptTeleportationPacket) {
                this.window.teleportAccepted();
            }
        }
    }

    static boolean sprintingAfter(boolean sprinting, Action action) {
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

    public Input getServerInput() {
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
            && MeteorClient.mc.getConnection() != null
            && GrimUtils.inventoryClickClean(this.serverInput, this.serverSprinting);
    }

    @EventHandler(
        priority = 200
    )
    public void onPacketReceive(Receive event) {
        if (MeteorClient.mc.getConnection() == null || event.connection == MeteorClient.mc.getConnection().getConnection()) {
            if (event.packet instanceof ClientboundSetHeldSlotPacket packet) {
                this.serverSlot = ((UpdateSelectedSlotS2CPacketAccessor)(Object)packet).getSlot();
            } else if (event.packet instanceof ClientboundRespawnPacket packet && respawnEndsSprint(packet.dataToKeep())) {
                this.serverSprinting = false;
                this.serverInput = Input.EMPTY;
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
        if (MeteorClient.mc.player == null || MeteorClient.mc.getConnection() == null) {
            return;
        }

        this.joinSyncPending = false;
        this.forceSlot(((PlayerInventoryAccessor)MeteorClient.mc.player.getInventory()).getSelectedSlot());
    }

    /** Sends the held slot even when the server is already on it: the anticheat never hears the slot restored at login. */
    public boolean forceSlot(int barSlot) {
        if (MeteorClient.mc.getConnection() == null || !Inventory.isHotbarSlot(barSlot)) {
            return false;
        }

        ClientPacketListener connection = MeteorClient.mc.getConnection();
        boolean previous = this.sendingPacket;
        this.sendingPacket = true;

        try {
            connection.send(new ServerboundSetCarriedItemPacket(barSlot));
        } finally {
            this.sendingPacket = previous;
        }

        if (MeteorClient.mc.getConnection() == connection) {
            this.serverSlot = barSlot;
            this.lastSentSlot = barSlot;
            return true;
        } else {
            return false;
        }
    }

    @EventHandler
    public void onDisconnect(GameLeftEvent event) {
        this.serverSlot = -1;
        this.lastSentSlot = -1;
        this.isEating = false;
        this.serverSprinting = false;
        this.serverInput = Input.EMPTY;
        this.lastClick = null;
        this.joinSyncPending = false;
        this.slotGuardUntil.clear();
        this.window.reset();
    }

    public boolean setSlotForced(int barSlot) {
        if (MeteorClient.mc.getConnection() == null || !Inventory.isHotbarSlot(barSlot)) {
            return false;
        } else if (this.serverSlot == barSlot) {
            return true;
        } else if (this.sendingPacket) {
            return false;
        } else {
            ClientPacketListener connection = MeteorClient.mc.getConnection();
            this.sendingPacket = true;

            boolean bounce;
            try {
                if (this.lastSentSlot == barSlot) {
                    int bounceSlotValue = bounceSlot(barSlot, this.serverSlot);
                    connection.send(new ServerboundSetCarriedItemPacket(bounceSlotValue));
                    if (MeteorClient.mc.getConnection() != connection || this.lastSentSlot != bounceSlotValue) {
                        return false;
                    }
                }

                connection.send(new ServerboundSetCarriedItemPacket(barSlot));
                bounce = MeteorClient.mc.getConnection() == connection && this.serverSlot == barSlot;
            } finally {
                this.sendingPacket = false;
            }

            return bounce;
        }
    }

    static int bounceSlot(int barSlot, int serverSlot) {
        return serverSlot >= 0 && serverSlot < 9 && serverSlot != barSlot ? serverSlot : (barSlot + 1) % 9;
    }

    public boolean click(AbstractContainerMenu menu, int slot, int button, ContainerInput input) {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.gameMode != null
            && MeteorClient.mc.getConnection() != null
            && MeteorClient.mc.player.containerMenu == menu
            && this.inventoryClickClean()
            && (ViaProtocolUtil.hidesClickPackets() || !this.slotPending(menu, slot))) {
            ClientPacketListener connection = MeteorClient.mc.getConnection();
            ServerboundContainerClickPacket previous = this.lastClick;
            int revision = menu.getStateId();
            ItemStack[] before = ContainerSession.capture(menu);
            ItemStack offhand = MeteorClient.mc.player.getInventory().getItem(40).copy();
            MeteorClient.mc.gameMode.handleContainerInput(menu.containerId, slot, button, input, MeteorClient.mc.player);
            boolean viaClick = false;
            boolean sent;
            if (this.lastClick == previous) {
                if (ViaProtocolUtil.hidesClickPackets()
                    && MeteorClient.mc.player != null
                    && MeteorClient.mc.player.containerMenu == menu) {
                    // ViaFabricPlus 1.21.4 and older replaces the vanilla click packet with its own,
                    // so the local prediction was made and the click is on its way through Via.
                    viaClick = true;
                    sent = true;
                } else {
                    if (MeteorClient.mc.player != null && MeteorClient.mc.player.containerMenu == menu) {
                        ContainerSession.restore(menu, before);
                        if (input == ContainerInput.SWAP && button == 40) {
                            MeteorClient.mc.player.getInventory().setItem(40, offhand);
                        }
                    }

                    return false;
                }
            } else {
                sent = MeteorClient.mc.getConnection() == connection
                    && this.lastClick != null
                    && this.lastClick.containerId() == menu.containerId
                    && this.lastClick.slotNum() == slot
                    && this.lastClick.buttonNum() == button
                    && this.lastClick.containerInput() == input;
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
    public boolean slotPending(AbstractContainerMenu menu, int slot) {
        long key = key(menu.containerId, slot);
        InventoryManager.PendingClick pending = this.slotGuardUntil.get(key);
        if (pending == null) {
            return false;
        }

        int now = TickPacer.clientTick();
        // The server answers by bumping the menu state id, or the guard runs out.
        if (menu.getStateId() != pending.revision || now - pending.sentTick > pending.maxTicks) {
            this.slotGuardUntil.remove(key);
            return false;
        }

        return true;
    }

    private void armSlotGuard(AbstractContainerMenu menu, int slot, int revision) {
        int ticks = Math.max(2, PingTracker.get().latencyOr(100) / 50 * 2 + 2);
        this.slotGuardUntil.put(key(menu.containerId, slot), new InventoryManager.PendingClick(revision, TickPacer.clientTick(), Math.min(ticks, MAX_GUARD_TICKS)));
    }

    /** Blocks every slot the click changed until the server answers, plus the clicked slot itself. */
    public void armClickGuard(AbstractContainerMenu menu, int slot, int revision, ItemStack[] before) {
        this.armSlotGuard(menu, slot, revision);
        int slots = Math.min(menu.slots.size(), before.length - 1);

        for (int i = 0; i < slots; i++) {
            if (!ItemStack.matches(before[i], menu.getSlot(i).getItem())) {
                this.armSlotGuard(menu, i, revision);
            }
        }
    }

    /** True while a click that changed this inventory slot is still waiting for the server's answer. */
    public boolean slotPendingForInventory(AbstractContainerMenu menu, int invSlot) {
        if (menu == null || MeteorClient.mc.player == null) {
            return false;
        }

        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.getSlot(i);
            if (slot.container == MeteorClient.mc.player.getInventory() && slot.getContainerSlot() == invSlot) {
                return this.slotPending(menu, i);
            }
        }

        return false;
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
            LocalPlayer player = MeteorClient.mc.player;
            return player != null && player.isUsingItem() && player.getUseItem().get(DataComponents.FOOD) != null;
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
