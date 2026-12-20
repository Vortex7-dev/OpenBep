package bep.hax.modules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Queue;

final class WebChatSession {
    static final int CAPACITY = 32;
    static final int MAX_BODY_BYTES = 4096;
    private final Queue<WebChatSession.Pending> queue = new ArrayDeque<>();
    private final String host;
    private final String token;
    private Object connection;
    private Object level;
    private String chatRestriction = "Minecraft is not ready to send chat.";
    private String commandRestriction = this.chatRestriction;

    WebChatSession(int port, String token) {
        this.host = "localhost:" + port;
        this.token = token;
    }

    static String newToken() {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    }

    String url() {
        return "http://" + this.host + "/#" + this.token;
    }

    boolean acceptsHost(String value) {
        return this.host.equals(value);
    }

    boolean authorized(String host, String origin, String suppliedToken, boolean write) {
        return this.acceptsHost(host)
            && (origin == null && !write || ("http://" + this.host).equals(origin))
            && suppliedToken != null
            && MessageDigest.isEqual(this.token.getBytes(StandardCharsets.UTF_8), suppliedToken.getBytes(StandardCharsets.UTF_8));
    }

    synchronized int update(Object connection, Object level, String chatRestriction, String commandRestriction) {
        int dropped = 0;
        if (this.connection != connection || this.level != level) {
            dropped = this.queue.size();
            this.queue.clear();
        }

        this.connection = connection;
        this.level = level;
        this.chatRestriction = chatRestriction;
        this.commandRestriction = commandRestriction;
        return dropped;
    }

    synchronized void admit(String text, long now) {
        String message = ChatText.outgoing(text);
        String restriction = message.startsWith("/") ? this.commandRestriction : this.chatRestriction;
        if (restriction != null) {
            throw new WebChatSession.Rejected(409, restriction);
        } else if (this.connection != null && this.level != null) {
            if (this.queue.size() >= 32) {
                throw new WebChatSession.Rejected(429, "Chat queue is full. Wait before sending more messages.");
            } else {
                this.queue.add(new WebChatSession.Pending(message, this.connection, this.level, now));
            }
        } else {
            throw new WebChatSession.Rejected(409, "Minecraft is disconnected.");
        }
    }

    synchronized WebChatSession.Pending peek() {
        return this.queue.peek();
    }

    synchronized WebChatSession.Pending poll() {
        return this.queue.poll();
    }

    record Pending(String message, Object connection, Object level, long queuedAt) {
        boolean expired(long now) {
            return now - this.queuedAt >= 60000000000L;
        }

        boolean belongsTo(Object connection, Object level) {
            return this.connection == connection && this.level == level;
        }
    }

    static final class Rejected extends IllegalArgumentException {
        final int status;

        Rejected(int status, String message) {
            super(message);
            this.status = status;
        }
    }
}
