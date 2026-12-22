package bep.hax.util;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Items;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.common.CommonPongC2SPacket;
import net.minecraft.network.packet.c2s.common.KeepAliveC2SPacket;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.TeleportConfirmC2SPacket;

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
            || packet instanceof PlayerMoveC2SPacket
            || packet instanceof KeepAliveC2SPacket
            || packet instanceof TeleportConfirmC2SPacket
            || packet instanceof CloseHandledScreenC2SPacket) {
            return false;
        }

        this.lock.lock();
        try {
            long now = System.currentTimeMillis();
            if (packet instanceof HandSwingC2SPacket && PacketRateLimiter.count(this.interactTimes, now) >= this.interactLimit) {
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

    private static boolean isInteractPacket(Packet<?> packet) {
        return packet instanceof PlayerInteractEntityC2SPacket || packet instanceof PlayerActionC2SPacket;
    }

    private static boolean isGlobalPacket(Packet<?> packet) {
        return packet instanceof PlayerInteractEntityC2SPacket
            || packet instanceof PlayerInteractItemC2SPacket
            || packet instanceof PlayerInteractBlockC2SPacket
            || packet instanceof PlayerActionC2SPacket
            || packet instanceof CommonPongC2SPacket;
    }

    private static boolean isImportantPacket(Packet<?> packet) {
        if (packet instanceof PlayerActionC2SPacket action) {
            PlayerActionC2SPacket.Action actionType = action.getAction();
            if (actionType == PlayerActionC2SPacket.Action.START_DESTROY_BLOCK
                || actionType == PlayerActionC2SPacket.Action.ABORT_DESTROY_BLOCK
                || actionType == PlayerActionC2SPacket.Action.SWAP_ITEM_WITH_OFFHAND) {
                return true;
            }
        }

        if (packet instanceof CommonPongC2SPacket) {
            return true;
        }

        if (packet instanceof PlayerInteractBlockC2SPacket || packet instanceof PlayerInteractItemC2SPacket) {
            MinecraftClient mc = MinecraftClient.getInstance();
            return mc.player != null
                && (mc.player.getMainHandStack().isOf(Items.FIREWORK_ROCKET) || mc.player.getOffHandStack().isOf(Items.FIREWORK_ROCKET));
        }

        return false;
    }
}
