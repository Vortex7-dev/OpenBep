package bep.hax.mixin.meteor;

import bep.hax.util.BetterChatConfigHolder;
import bep.hax.util.EmojiShortcodes;
import bep.hax.util.EnemyColorManager;
import bep.hax.util.EnemyManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.events.game.SendMessageEvent;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.misc.BetterChat;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {BetterChat.class},
    remap = false
)
public class BetterChatMixin {
    @Shadow
    private SettingGroup sgGeneral;
    @Unique
    private static final Pattern bephax$PLAYER_NAME_PATTERN = Pattern.compile("<([a-zA-Z0-9_]{1,16})>");
    @Unique
    private Setting<Boolean> bephax$colorFriendNames;
    @Unique
    private Setting<Boolean> bephax$colorEnemyNames;
    @Unique
    private Setting<Boolean> bephax$customFont;
    @Unique
    private Setting<BetterChatConfigHolder.ChatAnimation> bephax$chatAnimation;
    @Unique
    private Setting<Double> bephax$animationDuration;
    @Unique
    private Setting<Boolean> bephax$noChatBackground;
    @Unique
    private Setting<Boolean> bephax$emojiToShortcode;

    public BetterChatMixin() {
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void addSettings(CallbackInfo ci) {
        this.bephax$colorFriendNames = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("color-friend-names")).description("Colors friend player names in chat messages."))
                        .defaultValue(true))
                    .build()
            );
        this.bephax$colorEnemyNames = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("color-enemy-names")).description("Colors enemy player names in chat messages."))
                        .defaultValue(true))
                    .build()
            );
        this.bephax$customFont = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("custom-font"))
                            .description("Renders the chat message history with Meteor's custom font instead of the vanilla font."))
                        .defaultValue(false))
                    .build()
            );
        BetterChatConfigHolder.setCustomFontSetting(this.bephax$customFont);
        this.bephax$chatAnimation = this.sgGeneral
            .add(
                ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                                    .name("receive-animation"))
                                .description("Animates incoming messages when using the custom font."))
                            .defaultValue(BetterChatConfigHolder.ChatAnimation.None))
                        .visible(() -> (Boolean)this.bephax$customFont.get()))
                    .build()
            );
        BetterChatConfigHolder.setAnimationSetting(this.bephax$chatAnimation);
        this.bephax$animationDuration = this.sgGeneral
            .add(
                ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                                .name("animation-duration"))
                            .description("How long the receive animation takes, in seconds."))
                        .defaultValue(0.25)
                        .min(0.0)
                        .sliderRange(0.0, 1.0)
                        .visible(() -> (Boolean)this.bephax$customFont.get() && this.bephax$chatAnimation.get() != BetterChatConfigHolder.ChatAnimation.None))
                    .build()
            );
        BetterChatConfigHolder.setAnimationDurationSetting(this.bephax$animationDuration);
        this.bephax$noChatBackground = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("no-chat-background"))
                            .description("Removes the translucent background box behind chat lines (stops it covering custom-font text)."))
                        .defaultValue(false))
                    .build()
            );
        BetterChatConfigHolder.setNoChatBackgroundSetting(this.bephax$noChatBackground);
        this.bephax$emojiToShortcode = this.sgGeneral
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("emoji-to-shortcode"))
                            .description("Converts emoji in sent messages to :shortcode: text (\ud83d\uddff -> :moai:) so they can be sent in vanilla chat."))
                        .defaultValue(false))
                    .build()
            );
    }

    @Inject(
        method = {"onMessageSend"},
        at = {@At("HEAD")}
    )
    private void convertEmojiOnSend(SendMessageEvent event, CallbackInfo ci) {
        if (this.bephax$emojiToShortcode != null && (Boolean)this.bephax$emojiToShortcode.get() && !event.isCancelled()) {
            event.message = EmojiShortcodes.toShortcodes(event.message);
        }
    }

    @Inject(
        method = {"onMessageReceive"},
        at = {@At("TAIL")}
    )
    private void colorPlayerNames(ReceiveMessageEvent event, CallbackInfo ci) {
        if (!event.isCancelled()) {
            if ((Boolean)this.bephax$colorFriendNames.get() || (Boolean)this.bephax$colorEnemyNames.get()) {
                Component message = event.getMessage();
                String fullText = message.getString();
                Matcher matcher = bephax$PLAYER_NAME_PATTERN.matcher(fullText);
                if (matcher.find()) {
                    String playerName = matcher.group(1);
                    boolean isFriend = (Boolean)this.bephax$colorFriendNames.get() && Friends.get().get(playerName) != null;
                    boolean isEnemy = !isFriend
                        && (Boolean)this.bephax$colorEnemyNames.get()
                        && EnemyColorManager.getEnemyColorSetting() != null
                        && EnemyManager.get().isEnemy(playerName);
                    if (isFriend || isEnemy) {
                        int color = isFriend
                            ? ((SettingColor)Config.get().friendColor.get()).getPacked()
                            : ((SettingColor)EnemyColorManager.getEnemyColorSetting().get()).getPacked();
                        MutableComponent newMessage = Component.empty();
                        message.visit(
                            (style, text) -> {
                                int emitted = 0;
                                int search = 0;

                                int idx;
                                while ((idx = text.indexOf(playerName, search)) != -1) {
                                    int after = idx + playerName.length();
                                    if ((idx <= 0 || !bephax$isNameChar(text.charAt(idx - 1)))
                                        && (after >= text.length() || !bephax$isNameChar(text.charAt(after)))) {
                                        if (idx > emitted) {
                                            newMessage.append(Component.literal(text.substring(emitted, idx)).setStyle(style));
                                        }

                                        newMessage.append(
                                            Component.literal(playerName).setStyle(style.withColor(TextColor.fromRgb(color)))
                                        );
                                        emitted = after;
                                        search = after;
                                    } else {
                                        search = idx + 1;
                                    }
                                }

                                if (emitted < text.length()) {
                                    newMessage.append(Component.literal(text.substring(emitted)).setStyle(style));
                                }

                                return Optional.empty();
                            },
                            Style.EMPTY
                        );
                        event.setMessage(newMessage);
                    }
                }
            }
        }
    }

    @WrapOperation(
        method = {"appendAntiSpam"},
        at = {@At(
            value = "INVOKE",
            target = "Ljava/util/List;remove(I)Ljava/lang/Object;"
        )}
    )
    private Object bephax$boundedRemove(List<?> list, int index, Operation<Object> original) {
        return index >= 0 && index < list.size() ? original.call(new Object[]{list, index}) : null;
    }

    @WrapOperation(
        method = {"appendAntiSpam"},
        at = {@At(
            value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/ints/IntList;getInt(I)I"
        )}
    )
    private int bephax$boundedGetInt(IntList list, int index, Operation<Integer> original) {
        return index >= 0 && index < list.size() ? (Integer)original.call(new Object[]{list, index}) : 0;
    }

    @WrapOperation(
        method = {"appendAntiSpam"},
        at = {@At(
            value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/ints/IntList;removeInt(I)I"
        )}
    )
    private int bephax$boundedRemoveInt(IntList list, int index, Operation<Integer> original) {
        return index >= 0 && index < list.size() ? (Integer)original.call(new Object[]{list, index}) : 0;
    }

    @Unique
    private static boolean bephax$isNameChar(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_';
    }
}
