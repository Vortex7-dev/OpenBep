package bep.hax.util;

import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.network.PlayerListEntry;

/**
 * One place for the ping the modules use, instead of seven copies of the tab list read.
 *
 * <p>The ping is updated by the keepalive exchange that the server and the client already run.
 * On 1.21.11 the only play-state ping packet is the server one ({@code CommonPingS2CPacket}), and
 * the server does not send our own pings back. So the round trip the server measures stays the raw
 * value, and this class keeps a local average and a local maximum of it. The tab list is still read
 * as the fallback, which keeps the first seconds after a join correct.
 */
public final class PingTracker {
    private static final PingTracker INSTANCE = new PingTracker();
    private static final int WINDOW = 20;

    private final int[] samples = new int[WINDOW];
    private int count;
    private int index;
    private int maxMs;

    private PingTracker() {
    }

    public static PingTracker get() {
        return INSTANCE;
    }

    /** Called for every keepalive packet the server sends. Runs on the client thread. */
    public void onPing() {
        int raw = this.rawMs();
        if (raw <= 0) {
            return;
        }

        this.samples[this.index] = raw;
        this.index = (this.index + 1) % WINDOW;

        if (this.count < WINDOW) {
            this.count++;
        }

        if (raw > this.maxMs) {
            this.maxMs = raw;
        }
    }

    /** Smoothed round trip in milliseconds. 0 when nothing is known yet. */
    public int latencyMs() {
        if (this.count == 0) {
            return Math.max(0, this.rawMs());
        }

        int total = 0;
        for (int i = 0; i < this.count; i++) {
            total += this.samples[i];
        }

        return total / this.count;
    }

    /** Smoothed round trip, or the given value when nothing is known yet. */
    public int latencyOr(int fallback) {
        int ms = this.latencyMs();
        return ms > 0 ? ms : fallback;
    }

    /** Highest round trip seen since the game started. */
    public int maxMs() {
        return this.maxMs;
    }

    private int rawMs() {
        if (MeteorClient.mc.getNetworkHandler() == null || MeteorClient.mc.player == null) {
            return 0;
        }

        PlayerListEntry info = MeteorClient.mc.getNetworkHandler().getPlayerListEntry(MeteorClient.mc.player.getUuid());
        return info == null ? 0 : info.getLatency();
    }
}
