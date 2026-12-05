package bep.hax.modules;

import java.util.IdentityHashMap;
import java.util.Map;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.player.ChatVisiblity;

public final class ChatInteraction {
    private static ChatInteraction instance;
    private final ChatInteraction.Timing timing = new ChatInteraction.Timing();
    private volatile Connection connection;
    private volatile ChatVisiblity sentVisibility;
    private volatile long completedTick = -1L;
    private Object player;
    private Object level;

    private ChatInteraction() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static ChatInteraction get() {
        if (instance == null) {
            instance = new ChatInteraction();
        }

        return instance;
    }

    @EventHandler(
        priority = 200
    )
    private void onTick(Pre event) {
        this.timing.tick();
        if (this.player != MeteorClient.mc.player || this.level != MeteorClient.mc.level) {
            this.timing.clearRequests();
            this.player = MeteorClient.mc.player;
            this.level = MeteorClient.mc.level;
        }
    }

    @EventHandler
    private synchronized void onSent(Sent event) {
        if (event.packet instanceof ServerboundClientInformationPacket || event.packet instanceof ServerboundMovePlayerPacket || event.packet instanceof ServerboundClientTickEndPacket) {
            if (this.connection != event.connection) {
                this.connection = event.connection;
                this.sentVisibility = null;
                this.completedTick = -1L;
            }

            if (event.packet instanceof ServerboundClientInformationPacket packet) {
                this.sentVisibility = packet.information().chatVisibility();
            }

            if (event.packet instanceof ServerboundMovePlayerPacket || event.packet instanceof ServerboundClientTickEndPacket) {
                this.completedTick = this.timing.tick;
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.timing.clearRequests();
        this.completedTick = -1L;
        this.player = null;
        this.level = null;
    }

    public String restriction(boolean command) {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.level != null
            && MeteorClient.mc.getConnection() != null
            && MeteorClient.mc.player.isAlive()) {
            if (MeteorClient.mc.options.chatVisibility().get() != ChatVisiblity.HIDDEN && this.sentVisibility != ChatVisiblity.HIDDEN) {
                if (!MeteorClient.mc.getChatStatus().isChatAllowed(MeteorClient.mc.isLocalServer())) {
                    return command ? "Minecraft does not currently allow commands." : "Minecraft does not currently allow chat messages.";
                } else {
                    return null;
                }
            } else {
                return "Chat is hidden. Enable chat in Minecraft before sending.";
            }
        } else {
            return "Join a world with a living player before sending chat.";
        }
    }

    public boolean request(Object owner) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && this.timing.rateReady(System.nanoTime())) {
            this.timing.request(owner);
            return true;
        } else {
            return false;
        }
    }

    public boolean ready(Object owner) {
        return MeteorClient.mc.player != null
            && MeteorClient.mc.getConnection() != null
            && this.connection == MeteorClient.mc.getConnection().getConnection()
            && this.timing.ready(owner, System.nanoTime(), this.completedTick);
    }

    public boolean expired(Object owner) {
        return this.timing.expired(owner);
    }

    public void forget(Object owner) {
        this.timing.forget(owner);
    }

    public void send(Object owner, String message) {
        String normalized = ChatText.outgoing(message);
        String restriction = this.restriction(normalized.startsWith("/"));
        if (restriction != null) {
            throw new IllegalStateException(restriction);
        } else if (!this.ready(owner)) {
            throw new IllegalStateException("Chat is rate-limited; waiting to send.");
        } else {
            this.timing.sent(System.nanoTime());
            this.dispatch(normalized);
        }
    }

    public boolean sendNow(String message) {
        String normalized = ChatText.outgoing(message);
        String restriction = this.restriction(normalized.startsWith("/"));
        if (restriction != null) {
            throw new IllegalStateException(restriction);
        } else {
            long now = System.nanoTime();
            if (!this.timing.rateReady(now)) {
                return false;
            } else {
                this.timing.sent(now);
                this.dispatch(normalized);
                return true;
            }
        }
    }

    private void dispatch(String normalized) {
        if (normalized.startsWith("/")) {
            MeteorClient.mc.player.connection.sendCommand(normalized.substring(1));
        } else {
            MeteorClient.mc.player.connection.sendChat(normalized);
        }
    }

    static final class Timing {
        private final Map<Object, Long> requests = new IdentityHashMap<>();
        private volatile long tick;
        private long lastSendTick = -20L;
        private long lastSendNanos;
        private boolean sent;

        Timing() {
        }

        void tick() {
            this.tick++;
        }

        void request(Object owner) {
            this.requests.putIfAbsent(owner, this.tick);
        }

        void forget(Object owner) {
            this.requests.remove(owner);
        }

        void clearRequests() {
            this.requests.clear();
        }

        boolean hasRequests() {
            return !this.requests.isEmpty();
        }

        boolean rateReady(long now) {
            return !this.sent || this.tick - this.lastSendTick >= 20L && now - this.lastSendNanos >= 1000000000L;
        }

        boolean ready(Object owner, long now, long completedTick) {
            Long start = this.requests.get(owner);
            return start != null && this.tick > start && completedTick == this.tick && this.rateReady(now);
        }

        boolean expired(Object owner) {
            Long start = this.requests.get(owner);
            return start != null && this.tick - start >= 1200L;
        }

        void sent(long now) {
            this.requests.clear();
            this.sent = true;
            this.lastSendTick = this.tick;
            this.lastSendNanos = now;
        }
    }
}
