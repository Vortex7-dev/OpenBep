package bep.hax.util.commands;

import bep.hax.util.BepCompat;
import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.client.toast.Toast;
import net.minecraft.client.toast.ToastManager;
import net.minecraft.text.OrderedText;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.toast.Toast.Visibility;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class PlayerToast implements Toast {
    private static final int TITLE_COLOR = Color.fromRGBA(145, 209, 62, 255);
    private static final int TEXT_COLOR = Color.fromRGBA(220, 220, 220, 255);
    private static final Identifier TEXTURE = Identifier.of("toast/advancement");
    private static final SoundInstance DEFAULT_SOUND = BepCompat.ui((SoundEvent)SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.2F, 1.0F);
    private static final int MAX_WIDTH = 320;
    private static final int RIGHT_PADDING = 12;
    @NotNull
    private final Text title;
    @Nullable
    private final List<OrderedText> textLines;
    @Nullable
    private final PlayerListEntry playerEntry;
    private final long duration;
    private boolean playedSound;
    private long start = -1L;
    private Visibility visibility = Visibility.HIDE;

    private PlayerToast(String title, String text, UUID playerUuid, long duration) {
        String finalTitle = title != null && !title.trim().isEmpty() ? title : Lang.tr("2b2t API");
        this.title = Text.literal(finalTitle);
        this.playerEntry = playerUuid != null && MeteorClient.mc.getNetworkHandler() != null ? MeteorClient.mc.getNetworkHandler().getPlayerListEntry(playerUuid) : null;
        if (text != null && !text.trim().isEmpty()) {
            int wrapWidth = 320 - this.iconWidth() - 12;
            List<OrderedText> lines = new ArrayList<>();

            for (String line : text.split("\n")) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    Text lineText = Text.literal(trimmed);
                    if (MeteorClient.mc.textRenderer != null) {
                        lines.addAll(MeteorClient.mc.textRenderer.wrapLines(lineText, wrapWidth));
                    } else {
                        lines.add(lineText.asOrderedText());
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
        if (MeteorClient.mc.getNetworkHandler() != null && name != null) {
            PlayerListEntry entry = MeteorClient.mc.getNetworkHandler().getPlayerListEntry(name);
            return entry != null ? BepCompat.profileId(entry.getProfile()) : null;
        } else {
            return null;
        }
    }

    private int iconWidth() {
        return this.playerEntry != null ? 28 : 12;
    }

    public int getWidth() {
        if (MeteorClient.mc.textRenderer == null) {
            return 160;
        } else {
            int titleWidth = MeteorClient.mc.textRenderer.getWidth(this.title);
            int maxTextWidth = 0;
            if (this.textLines != null) {
                for (OrderedText line : this.textLines) {
                    int lineWidth = MeteorClient.mc.textRenderer.getWidth(line);
                    maxTextWidth = Math.max(maxTextWidth, lineWidth);
                }
            }

            int requiredWidth = this.iconWidth() + Math.max(titleWidth, maxTextWidth) + 12;
            return Math.min(320, Math.max(160, requiredWidth));
        }
    }

    public int getHeight() {
        int height = 20;
        if (this.textLines != null) {
            height += this.textLines.size() * 11;
        }

        return Math.max(32, height);
    }

    public Visibility getVisibility() {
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

    public void draw(DrawContext context, TextRenderer textRenderer, long startTime) {
        context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, TEXTURE, 0, 0, this.getWidth(), this.getHeight());
        boolean hasIcon = this.playerEntry != null;
        if (hasIcon) {
            PlayerSkinDrawer.draw(context, this.playerEntry.getSkinTextures(), 8, 8, 16);
        }

        int textX = hasIcon ? 28 : 12;
        int titleY;
        if (this.textLines != null) {
            titleY = 7;
        } else {
            titleY = 12;
        }

        context.drawText(textRenderer, this.title, textX, titleY, TITLE_COLOR, false);
        if (this.textLines != null) {
            int lineY = 18;

            for (OrderedText line : this.textLines) {
                context.drawText(textRenderer, line, textX, lineY, TEXT_COLOR, false);
                lineY += 11;
            }
        }
    }
}
