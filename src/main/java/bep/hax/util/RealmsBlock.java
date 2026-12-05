package bep.hax.util;

import bep.hax.config.BepSettings;
import net.minecraft.text.Text;
import net.minecraft.client.realms.exception.RealmsServiceException;
import net.minecraft.client.realms.RealmsError.SimpleHttpError;

public final class RealmsBlock {
    private RealmsBlock() {
    }

    public static boolean active() {
        return BepSettings.Early.blockRealms();
    }

    public static RealmsServiceException refusal() {
        return new RealmsServiceException(new SimpleHttpError(403, Text.translatable("mco.errorMessage.realmsService.connectivity", new Object[]{"BepHax block-realms"})));
    }

    public static void report(String request) {
        if (BepSettings.Early.debug()) {
            BepSettings.Early.log("block-realms refused " + request + ".");
        }
    }
}
