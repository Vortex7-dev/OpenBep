package bep.hax.mixin;

import bep.hax.modules.PearlLoader;
import bep.hax.modules.livemessage.LiveMessage;
import bep.hax.modules.livemessage.gui.LivemessageGui;
import bep.hax.modules.livemessage.util.LivemessageUtil;
import bep.hax.util.BetterChatConfigHolder;
import bep.hax.util.ChatFontRenderer;
import bep.hax.util.WordFilterText;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ChatComponent.class})
public class ChatHudMixin {
    public ChatHudMixin() {
    }

    @ModifyExpressionValue(
        method = {"addMessageToDisplayQueue"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/util/Mth;floor(D)I"
        )}
    )
    private int bephax$widenChatWrap(int width) {
        return !BetterChatConfigHolder.useCustomFont() ? width : (int)Math.round(width * ChatFontRenderer.get().chatWrapFactor());
    }

    @WrapOperation(
        method = {"addMessageToDisplayQueue"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"
        )}
    )
    private List<FormattedCharSequence> bephax$filterDisplayedWords(GuiMessage message, Font font, int width, Operation<List<FormattedCharSequence>> original) {
        return (List<FormattedCharSequence>)original.call(WordFilterText.chat(message), font, width);
    }

    @Inject(
        method = {"addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void onLivemessageAddMessage(Component message, MessageSignature signature, GuiMessageSource source, GuiMessageTag indicator, CallbackInfo ci) {
        try {
            PearlLoader bephaxPearlLoader = (PearlLoader)Modules.get().get(PearlLoader.class);
            if (bephaxPearlLoader != null) {
                bephaxPearlLoader.tryTriggerFromChat(message.getString());
            }
        } catch (Exception ignored) {
        }

        if (LiveMessage.INSTANCE != null && LiveMessage.INSTANCE.isActive()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                String messageText = message.getString();

                for (Pattern pattern : LivemessageUtil.FROM_PATTERNS) {
                    Matcher matcher = pattern.matcher(messageText);
                    if (matcher.find()) {
                        String username = matcher.group(1);
                        String msg = matcher.group(2);
                        boolean shouldHide = LivemessageGui.newMessage(username, msg, false);
                        if (shouldHide) {
                            ci.cancel();
                        }

                        return;
                    }
                }

                for (Pattern patternx : LivemessageUtil.TO_PATTERNS) {
                    Matcher matcher = patternx.matcher(messageText);
                    if (matcher.find()) {
                        String username = matcher.group(1);
                        String msg = matcher.group(2);
                        boolean shouldHide = LivemessageGui.newMessage(username, msg, true);
                        if (shouldHide) {
                            ci.cancel();
                        }

                        return;
                    }
                }
            }
        }
    }

    @Inject(
        method = {"addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V"},
        at = {@At("TAIL")}
    )
    private void bephax$animateVisibleMessage(Component message, MessageSignature signature, GuiMessageSource source, GuiMessageTag indicator, CallbackInfo ci) {
        try {
            ChatFontRenderer.get().onMessageReceived();
        } catch (RuntimeException ignored) {
            // Baritone logs during client startup, before Meteor's event bus can register listeners.
        }
    }
}
