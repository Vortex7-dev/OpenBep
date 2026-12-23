package bep.hax.util;

import net.minecraft.client.multiplayer.ClientPacketListener;

/**
 * 26.3 keeps no client swing packet on the wire: a swing is broadcast from the server
 * (ClientboundSwingAnimationPacket), so a stab has nothing to follow it.
 */
public final class StabSwing {
    private StabSwing() {
    }

    public static void send(ClientPacketListener connection) {
    }
}
