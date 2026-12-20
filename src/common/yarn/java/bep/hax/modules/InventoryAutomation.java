package bep.hax.modules;

import bep.hax.managers.DeepSwapManager;
import bep.hax.util.GrimUtils;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.TeleportConfirmC2SPacket;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientTickEndC2SPacket;

public final class InventoryAutomation {
    private static final InventoryAutomation INSTANCE = new InventoryAutomation();
    private final InventoryActionState actions = new InventoryActionState();
    private Packet<?> probe;
    private boolean probeSent;

    private InventoryAutomation() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static InventoryAutomation get() {
        return INSTANCE;
    }

    public boolean acquire(Object owner) {
        return this.actions.acquire(owner);
    }

    public void release(Object owner) {
        this.actions.release(owner);
    }

    public boolean owned() {
        return this.actions.owned();
    }

    public boolean sendExact(Packet<?> packet) {
        if (MeteorClient.mc.getNetworkHandler() == null) {
            return false;
        } else {
            this.probe = packet;
            this.probeSent = false;

            try {
                MeteorClient.mc.getNetworkHandler().sendPacket(packet);
            } finally {
                this.probe = null;
            }

            return this.probeSent;
        }
    }

    public boolean clean() {
        return GrimUtils.inventoryClickClean();
    }

    public boolean reserve(Object owner) {
        return this.clean() && this.actions.canClick(owner) && DeepSwapManager.getInstance().reserveInventoryClick(false);
    }

    public boolean clickedBy(Object owner) {
        return this.actions.clickedBy(owner);
    }

    /** ViaFabricPlus replaces the click packet, so the Sent listener never sees it; mark the click locally. */
    public void noteLocalClick() {
        this.actions.click();
    }

    @EventHandler(
        priority = 200
    )
    private void onSent(Sent event) {
        if (MeteorClient.mc.getNetworkHandler() != null && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
            if (this.probe != null && event.packet == this.probe) {
                this.probeSent = true;
            }

            if (event.packet instanceof ClickSlotC2SPacket) {
                this.actions.click();
            } else if (event.packet instanceof PlayerMoveC2SPacket) {
                this.actions.movement();
            } else if (event.packet instanceof ClientTickEndC2SPacket) {
                this.actions.tickEnd();
            } else if (event.packet instanceof TeleportConfirmC2SPacket) {
                this.actions.teleportAccepted();
            }
        }
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        this.actions.reset();
    }
}
