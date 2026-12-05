package bep.hax.util;

import bep.hax.Bep;
import bep.hax.config.BepSystem;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.render.MeteorToast.Builder;
import meteordevelopment.orbit.EventHandler;

public final class VelocityModeNotice {
    private static final VelocityModeNotice INSTANCE = new VelocityModeNotice();
    private static boolean installed;
    private static final String TOAST_TITLE = "Velocity mode changed";
    private static final String TOAST_TEXT = "GRIM_V3 is gone, now GRIM_SKIP";
    private static final long TOAST_DURATION = 15000L;
    private static final int TOAST_DELAY = 20;
    private static final int CHAT_DELAY = 40;
    private int toastDelay = 20;
    private boolean inGame;
    private int chatDelay;
    private boolean said;

    private VelocityModeNotice() {
    }

    public static void install() {
        if (!installed) {
            installed = true;
            Bep.LOG.warn("Velocity was saved on a removed Grim mode (GRIM/GRIM_V3); it now runs GRIM_SKIP.");
            MeteorClient.EVENT_BUS.subscribe(INSTANCE);
        }
    }

    @EventHandler
    private void onTick(Post event) {
        if (!this.said) {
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
                    ChatUtils.warningPrefix(
                        "BepHax",
                        "Velocity's GRIM and GRIM_V3 modes were removed - yours is now on GRIM_SKIP, the only mode the server forgives.",
                        new Object[0]
                    );
                    ChatUtils.warningPrefix(
                        "BepHax",
                        "It takes knockback in full outside its exemption: read the mode's description in Velocity > Advanced Modes before you fight on it.",
                        new Object[0]
                    );
                    this.said = true;
                    MeteorClient.EVENT_BUS.unsubscribe(this);
                    BepSystem.get().velocityNoticeShown();
                }
            }
        }
    }

    private void showToast() {
        try {
            MeteorClient.mc
                .gui.toastManager()
                .addToast(new Builder(Lang.tr("Velocity mode changed")).text(Lang.tr("GRIM_V3 is gone, now GRIM_SKIP")).duration(15000L).build());
        } catch (Throwable var2) {
            Bep.LOG.warn("Could not show the Velocity mode toast", var2);
        }
    }
}
