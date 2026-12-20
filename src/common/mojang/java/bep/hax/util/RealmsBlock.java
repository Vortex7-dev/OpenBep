package bep.hax.util;

import bep.hax.config.BepSettings;
import com.mojang.realmsclient.client.RealmsError.CustomError;
import com.mojang.realmsclient.exception.RealmsServiceException;
import net.minecraft.network.chat.Component;

public final class RealmsBlock {
    private RealmsBlock() {
    }

    public static boolean active() {
        return BepSettings.Early.blockRealms();
    }

    public static RealmsServiceException refusal() {
        return new RealmsServiceException(new CustomError(403, Component.translatable("mco.errorMessage.realmsService.connectivity", new Object[]{"BepHax block-realms"})));
    }

    public static void report(String request) {
        if (BepSettings.Early.debug()) {
            BepSettings.Early.log("block-realms refused " + request + ".");
        }
    }
}
