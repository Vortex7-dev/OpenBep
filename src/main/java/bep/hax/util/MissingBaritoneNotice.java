package bep.hax.util;

import bep.hax.Bep;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.render.MeteorToast.Builder;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;

public final class MissingBaritoneNotice {
    private static final MissingBaritoneNotice INSTANCE = new MissingBaritoneNotice();
    private static final String TOAST_TITLE = "BepHax is disabled";
    private static final String TOAST_TEXT = "Baritone is missing";
    private static final long TOAST_DURATION = 15000L;
    private static final int TOAST_DELAY = 20;
    private static final int CHAT_DELAY = 40;
    private int toastDelay = 20;
    private boolean inGame;
    private int chatDelay;

    private MissingBaritoneNotice() {
    }

    public static void install() {
        Bep.LOG.error("################ BEPHAX DID NOT START ################");
        Bep.LOG.error("# Baritone is not installed.");
        Bep.LOG.error("# {}", installLine());
        Bep.LOG.error("#####################################################");
        MeteorClient.EVENT_BUS.subscribe(INSTANCE);
    }

    private static String installLine() {
        String mcVersion = FabricLoader.getInstance()
            .getModContainer("minecraft")
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
            .orElse("your Minecraft version");
        return "Install Baritone for " + mcVersion + " into your mods folder, then restart the game. Guide: meteorclient.com/faq/baritone";
    }

    @EventHandler
    private void onTick(Post event) {
        if (this.toastDelay > 0 && --this.toastDelay == 0) {
            this.showToast();
        }

        if (MeteorClient.mc.player == null) {
            this.inGame = false;
        } else {
            if (!this.inGame) {
                this.inGame = true;
                this.chatDelay = 40;
            }

            if (this.chatDelay > 0 && --this.chatDelay == 0) {
                ChatUtils.errorPrefix("BepHax", "BepHax did not start: Baritone is not installed.", new Object[0]);
                ChatUtils.errorPrefix("BepHax", installLine(), new Object[0]);
            }
        }
    }

    private void showToast() {
        try {
            MeteorClient.mc.gui.toastManager().addToast(new Builder("BepHax is disabled").text("Baritone is missing").duration(15000L).build());
        } catch (Throwable var2) {
            Bep.LOG.warn("Could not show the missing Baritone toast", var2);
        }
    }
}
