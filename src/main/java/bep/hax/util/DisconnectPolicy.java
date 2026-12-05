package bep.hax.util;

final class DisconnectPolicy {
    static final long KICK_WAIT_MILLIS = 3000L;

    private DisconnectPolicy() {
    }

    static long closeDelayMillis(Utils.IllegalDisconnectMethod method, boolean waitForKick) {
        return method != null && waitForKick ? 3000L : 0L;
    }
}
