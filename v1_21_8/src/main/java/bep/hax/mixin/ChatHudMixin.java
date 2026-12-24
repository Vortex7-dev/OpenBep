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
import net.minecraft.text.Text;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import net.minecraft.network.message.MessageSignatureData;
import net.minecraft.client.gui.hud.MessageIndicator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ChatHud.class})
public class ChatHudMixin {
    public ChatHudMixin() {
    }

    @ModifyExpressionValue(
        method = {"addVisibleMessage"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/util/math/MathHelper;floor(D)I"
        )}
    )
    private int bephax$widenChatWrap(int width) {
        return !BetterChatConfigHolder.useCustomFont() ? width : (int)Math.round(width * ChatFontRenderer.get().chatWrapFactor());
    }

    @WrapOperation(
        method = {"addVisibleMessage"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/util/ChatMessages;breakRenderedChatMessageLines(Lnet/minecraft/text/StringVisitable;ILnet/minecraft/client/font/TextRenderer;)Ljava/util/List;"
        )}
    )
    private List<OrderedText> bephax$filterDisplayedWords(StringVisitable message, int width, TextRenderer font, Operation<List<OrderedText>> original) {
        return (List<OrderedText>)original.call(WordFilterText.chat(message), width, font);
    }

    @Inject(
        method = {"addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void onLivemessageAddMessage(Text message, MessageSignatureData signature, MessageIndicator indicator, CallbackInfo ci) {
        try {
            PearlLoader bephaxPearlLoader = (PearlLoader)Modules.get().get(PearlLoader.class);
            if (bephaxPearlLoader != null) {
                bephaxPearlLoader.tryTriggerFromChat(message.getString());
            }
        } catch (Exception ignored) {
        }

        if (LiveMessage.INSTANCE != null && LiveMessage.INSTANCE.isActive()) {
            MinecraftClient mc = MinecraftClient.getInstance();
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
        method = {"addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V"},
        at = {@At("TAIL")}
    )
    private void bephax$animateVisibleMessage(Text message, MessageSignatureData signature, MessageIndicator indicator, CallbackInfo ci) {
        try {
            ChatFontRenderer.get().onMessageReceived();
        } catch (RuntimeException ignored) {
            // Baritone logs during client startup, before Meteor's event bus can register listeners.
        }
    }
}
