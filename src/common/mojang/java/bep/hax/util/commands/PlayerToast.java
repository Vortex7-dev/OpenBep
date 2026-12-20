package bep.hax.util.commands;

import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class PlayerToast implements Toast {
    private static final int TITLE_COLOR = Color.fromRGBA(145, 209, 62, 255);
    private static final int TEXT_COLOR = Color.fromRGBA(220, 220, 220, 255);
    private static final Identifier TEXTURE = Identifier.parse("toast/advancement");
    private static final SoundInstance DEFAULT_SOUND = SimpleSoundInstance.forUI((SoundEvent)SoundEvents.NOTE_BLOCK_CHIME.value(), 1.2F, 1.0F);
    private static final int MAX_WIDTH = 320;
    private static final int RIGHT_PADDING = 12;
    @NotNull
    private final Component title;
    @Nullable
    private final List<FormattedCharSequence> textLines;
    @Nullable
    private final PlayerInfo playerEntry;
    private final long duration;
    private boolean playedSound;
    private long start = -1L;
    private Visibility visibility = Visibility.HIDE;

    private PlayerToast(String title, String text, UUID playerUuid, long duration) {
        String finalTitle = title != null && !title.trim().isEmpty() ? title : Lang.tr("2b2t API");
        this.title = Component.literal(finalTitle);
        this.playerEntry = playerUuid != null && MeteorClient.mc.getConnection() != null ? MeteorClient.mc.getConnection().getPlayerInfo(playerUuid) : null;
        if (text != null && !text.trim().isEmpty()) {
            int wrapWidth = 320 - this.iconWidth() - 12;
            List<FormattedCharSequence> lines = new ArrayList<>();

            for (String line : text.split("\n")) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    Component lineText = Component.literal(trimmed);
                    if (MeteorClient.mc.font != null) {
                        lines.addAll(MeteorClient.mc.font.split(lineText, wrapWidth));
                    } else {
                        lines.add(lineText.getVisualOrderText());
                    }
                }
            }

            this.textLines = lines.isEmpty() ? null : lines;
        } else {
            this.textLines = null;
        }

        this.duration = duration;
    }

    public static PlayerToast create(String title, String text, String playerName, long duration) {
        UUID uuid = getPlayerUuidByName(playerName);
        return new PlayerToast(title, text, uuid, duration);
    }

    private static UUID getPlayerUuidByName(String name) {
        if (MeteorClient.mc.getConnection() != null && name != null) {
            PlayerInfo entry = MeteorClient.mc.getConnection().getPlayerInfo(name);
            return entry != null ? entry.getProfile().id() : null;
        } else {
            return null;
        }
    }

    private int iconWidth() {
        return this.playerEntry != null ? 28 : 12;
    }

    public int width() {
        if (MeteorClient.mc.font == null) {
            return 160;
        } else {
            int titleWidth = MeteorClient.mc.font.width(this.title);
            int maxTextWidth = 0;
            if (this.textLines != null) {
                for (FormattedCharSequence line : this.textLines) {
                    int lineWidth = MeteorClient.mc.font.width(line);
                    maxTextWidth = Math.max(maxTextWidth, lineWidth);
                }
            }

            int requiredWidth = this.iconWidth() + Math.max(titleWidth, maxTextWidth) + 12;
            return Math.min(320, Math.max(160, requiredWidth));
        }
    }

    public int height() {
        int height = 20;
        if (this.textLines != null) {
            height += this.textLines.size() * 11;
        }

        return Math.max(32, height);
    }

    public Visibility getWantedVisibility() {
        return this.visibility;
    }

    public void update(ToastManager manager, long time) {
        if (this.start == -1L) {
            this.start = time;
        }

        this.visibility = time - this.start >= this.duration ? Visibility.HIDE : Visibility.SHOW;
        if (!this.playedSound) {
            MeteorClient.mc.getSoundManager().play(DEFAULT_SOUND);
            this.playedSound = true;
        }
    }

    public void extractRenderState(GuiGraphicsExtractor context, Font textRenderer, long startTime) {
        context.blitSprite(RenderPipelines.GUI_TEXTURED, TEXTURE, 0, 0, this.width(), this.height());
        boolean hasIcon = this.playerEntry != null;
        if (hasIcon) {
            PlayerFaceExtractor.extractRenderState(context, this.playerEntry.getSkin(), 8, 8, 16);
        }

        int textX = hasIcon ? 28 : 12;
        int titleY;
        if (this.textLines != null) {
            titleY = 7;
        } else {
            titleY = 12;
        }

        context.text(textRenderer, this.title, textX, titleY, TITLE_COLOR, false);
        if (this.textLines != null) {
            int lineY = 18;

            for (FormattedCharSequence line : this.textLines) {
                context.text(textRenderer, line, textX, lineY, TEXT_COLOR, false);
                lineY += 11;
            }
        }
    }
}
