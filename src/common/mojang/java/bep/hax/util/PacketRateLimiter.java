package bep.hax.util;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.item.Items;

/**
 * Sliding one-second outgoing packet windows.
 * Interaction-heavy packets (attacks, block actions, use item) are capped while
 * movement, keepalive, teleport acknowledgement and container close are never
 * dropped. Destroy actions, offhand swaps, pong replies and firework uses get a
 * higher important limit so control modules keep working.
 */
public final class PacketRateLimiter {
    public volatile int globalLimit = 280;
    public volatile int globalImportantLimit = 320;
    public volatile int interactLimit = 90;
    public volatile int interactImportantLimit = 100;

    private final Lock lock = new ReentrantLock();
    private final Deque<Long> globalTimes = new ArrayDeque<>();
    private final Deque<Long> interactTimes = new ArrayDeque<>();

    public void reset() {
        this.lock.lock();
        try {
            this.globalTimes.clear();
            this.interactTimes.clear();
        } finally {
            this.lock.unlock();
        }
    }

    public boolean shouldCancelPacket(Packet<?> packet) {
        if (packet == null
            || packet instanceof ServerboundMovePlayerPacket
            || packet instanceof ServerboundKeepAlivePacket
            || packet instanceof ServerboundAcceptTeleportationPacket
            || packet instanceof ServerboundContainerClosePacket) {
            return false;
        }

        this.lock.lock();
        try {
            long now = System.currentTimeMillis();
            if (PacketRateLimiter.isSwingPacket(packet) && PacketRateLimiter.count(this.interactTimes, now) >= this.interactLimit) {
                return true;
            }

            boolean globalMatch = PacketRateLimiter.isGlobalPacket(packet);
            boolean interactMatch = PacketRateLimiter.isInteractPacket(packet);
            boolean important = PacketRateLimiter.isImportantPacket(packet);
            if (globalMatch && PacketRateLimiter.count(this.globalTimes, now) >= (important ? this.globalImportantLimit : this.globalLimit)) {
                return true;
            }

            if (interactMatch && PacketRateLimiter.count(this.interactTimes, now) >= (important ? this.interactImportantLimit : this.interactLimit)) {
                return true;
            }

            if (globalMatch) {
                this.globalTimes.addLast(now);
            }

            if (interactMatch) {
                this.interactTimes.addLast(now);
            }

            return false;
        } finally {
            this.lock.unlock();
        }
    }

    private static int count(Deque<Long> times, long now) {
        while (!times.isEmpty() && now - times.peekFirst() > 1000L) {
            times.pollFirst();
        }

        return times.size();
    }

    public static boolean isSwingPacket(Object packet) {
        String name = packet.getClass().getSimpleName();
        return name.equals("ServerboundSwingPacket") || name.equals("ServerboundPunchPacket");
    }

    public static boolean isAttackPacket(Object packet) {
        if (packet instanceof ServerboundInteractPacket interact) {
            return ((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)interact).isAttackPacket();
        }

        return packet.getClass().getSimpleName().equals("ServerboundAttackPacket");
    }

    private static boolean isInteractPacket(Packet<?> packet) {
        return packet instanceof ServerboundInteractPacket
            || PacketRateLimiter.isAttackPacket(packet)
            || packet instanceof ServerboundPlayerActionPacket;
    }

    private static boolean isGlobalPacket(Packet<?> packet) {
        return packet instanceof ServerboundInteractPacket
            || PacketRateLimiter.isAttackPacket(packet)
            || packet instanceof ServerboundUseItemPacket
            || packet instanceof ServerboundUseItemOnPacket
            || packet instanceof ServerboundPlayerActionPacket
            || packet instanceof ServerboundPongPacket;
    }

    private static boolean isImportantPacket(Packet<?> packet) {
        if (packet instanceof ServerboundPlayerActionPacket action) {
            Action actionType = action.getAction();
            if (actionType == Action.START_DESTROY_BLOCK
                || actionType == Action.ABORT_DESTROY_BLOCK
                || actionType == Action.SWAP_ITEM_WITH_OFFHAND) {
                return true;
            }
        }

        if (packet instanceof ServerboundPongPacket) {
            return true;
        }

        if (packet instanceof ServerboundUseItemOnPacket || packet instanceof ServerboundUseItemPacket) {
            Minecraft mc = Minecraft.getInstance();
            return mc.player != null
                && (mc.player.getMainHandItem().is(Items.FIREWORK_ROCKET) || mc.player.getOffhandItem().is(Items.FIREWORK_ROCKET));
        }

        return false;
    }
}
