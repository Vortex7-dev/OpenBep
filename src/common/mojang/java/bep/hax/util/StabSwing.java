package bep.hax.util;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.world.InteractionHand;

/**
 * The swing that follows a spear stab. On 26.2 the stab carries no swing of its own: MultiPlayerGameMode
 * .piercingAttack sends the STAB, and Minecraft#startAttack sends the swing right after it, which is the packet
 * Grim's PacketOrderB wants before the next attack. 26.3 dropped the client swing packet altogether (the server
 * broadcasts ClientboundSwingAnimationPacket), so the 26.3 copy of this file sends nothing.
 */
public final class StabSwing {
    private StabSwing() {
    }

    public static void send(ClientPacketListener connection) {
        connection.send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
    }
}
