package bep.hax.mixin;

import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.Notifier;
import net.minecraft.text.Text;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.MutableText;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin({ChatHud.class})
public class ChatMentionMixin {
    @Shadow
    @Final
    private MinecraftClient client;

    public ChatMentionMixin() {
    }

    @ModifyVariable(
        method = {"addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V"},
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0
    )
    private Text modifyMessage(Text message) {
        if (this.client.player == null) {
            return message;
        } else {
            Notifier notifier = (Notifier)Modules.get().get(Notifier.class);
            if (notifier != null && notifier.isActive()) {
                Setting<?> highlightSetting = notifier.settings.get("highlight-mentions");
                if (highlightSetting != null && (Boolean)highlightSetting.get()) {
                    String chatMessage = message.getString();
                    String playerName = this.client.player.getName().getString();
                    if (chatMessage.toLowerCase().contains(playerName.toLowerCase())) {
                        MutableText highlightedMessage = message.copy();
                        highlightedMessage.setStyle(message.getStyle().withBold(true));
                        Setting<?> soundSetting = notifier.settings.get("mention-sound");
                        if (soundSetting != null && (Boolean)soundSetting.get()) {
                            Setting<?> volumeSetting = notifier.settings.get("mention-volume");
                            float volume = volumeSetting != null ? ((Double)volumeSetting.get()).floatValue() : 1.0F;
                            this.client.player.playSound((SoundEvent)SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), volume, 1.0F);
                        }

                        return highlightedMessage;
                    } else {
                        return message;
                    }
                } else {
                    return message;
                }
            } else {
                return message;
            }
        }
    }
}
