package bep.hax.mixin;

import bep.hax.util.BetterTabConfigHolder;
import bep.hax.util.EnemyManager;
import bep.hax.util.TabFontRenderer;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Collection;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.BetterTab;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.OrderedText;
import net.minecraft.client.network.PlayerListEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {PlayerListHud.class},
    priority = 1100
)
public class PlayerListHudMixin {
    public PlayerListHudMixin() {
    }

    @Unique
    private static boolean bephax$customFontActive() {
        return BetterTabConfigHolder.useCustomFont() && TabFontRenderer.get().isAvailable();
    }

    @Inject(
        method = {"renderLatencyIcon"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void onRenderLatencyIcon(DrawContext context, int width, int x, int y, PlayerListEntry entry, CallbackInfo ci) {
        BetterTab betterTab = (BetterTab)Modules.get().get(BetterTab.class);
        if (betterTab != null && betterTab.isActive()) {
            if (BetterTabConfigHolder.shouldHidePing()) {
                ci.cancel();
            }
        }
    }

    @ModifyExpressionValue(
        method = {"collectPlayerEntries"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayNetworkHandler;getListedPlayerListEntries()Ljava/util/Collection;"
        )}
    )
    private Collection<PlayerListEntry> filterPlayerEntries(Collection<PlayerListEntry> entries) {
        BetterTab betterTab = (BetterTab)Modules.get().get(BetterTab.class);
        if (betterTab != null && betterTab.isActive()) {
            boolean hideEnemies = BetterTabConfigHolder.shouldHideEnemies();
            boolean showOnlyFriends = BetterTabConfigHolder.shouldShowOnlyFriends();
            return (Collection<PlayerListEntry>)(!hideEnemies && !showOnlyFriends ? entries : entries.stream().filter(entry -> {
                if (entry != null && entry.getProfile() != null) {
                    String name = entry.getProfile().getName();
                    if (showOnlyFriends) {
                        return Friends.get().get(entry) != null;
                    } else {
                        return hideEnemies ? !EnemyManager.get().isEnemy(name) : true;
                    }
                } else {
                    return true;
                }
            }).toList());
        } else {
            return entries;
        }
    }

    @ModifyExpressionValue(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/MinecraftClient;isInSingleplayer()Z"
        )}
    )
    private boolean bephax$hideHeadColumnSingleplayer(boolean original) {
        return original && !bephax$hideHeads();
    }

    @ModifyExpressionValue(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/ClientConnection;isEncrypted()Z"
        )}
    )
    private boolean bephax$hideHeadColumnEncrypted(boolean original) {
        return original && !bephax$hideHeads();
    }

    @Unique
    private static boolean bephax$hideHeads() {
        BetterTab betterTab = (BetterTab)Modules.get().get(BetterTab.class);
        return betterTab != null && betterTab.isActive() && BetterTabConfigHolder.shouldHideIcons();
    }

    @WrapOperation(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/PlayerSkinDrawer;draw(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/util/Identifier;IIIZZI)V"
        )}
    )
    private void wrapDrawSkin(
        DrawContext context, Identifier texture, int x, int y, int size, boolean hasHatLayer, boolean hasJacketLayer, int alpha, Operation<Void> original
    ) {
        BetterTab betterTab = (BetterTab)Modules.get().get(BetterTab.class);
        if (betterTab == null || !betterTab.isActive() || !BetterTabConfigHolder.shouldHideIcons()) {
            if (BetterTabConfigHolder.isFadeActive()) {
                alpha = BetterTabConfigHolder.applyFadeAlpha(alpha);
            }

            original.call(new Object[]{context, texture, x, y, size, hasHatLayer, hasJacketLayer, alpha});
        }
    }

    @WrapOperation(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;fill(IIIII)V"
        )}
    )
    private void wrapFill(DrawContext context, int x1, int y1, int x2, int y2, int color, Operation<Void> original) {
        if (BetterTabConfigHolder.isFadeActive()) {
            color = BetterTabConfigHolder.applyFadeAlpha(color);
        }

        original.call(new Object[]{context, x1, y1, x2, y2, color});
    }

    @WrapOperation(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawTextWithShadow(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/OrderedText;III)I"
        )}
    )
    private int wrapDrawOrderedText(DrawContext context, TextRenderer textRenderer, OrderedText text, int x, int y, int color, Operation<Integer> original) {
        if (BetterTabConfigHolder.isFadeActive()) {
            color = BetterTabConfigHolder.applyFadeAlpha(color);
        }

        if (bephax$customFontActive()) {
            TabFontRenderer.get().submit(text, x, y, color);
            return (Integer) original.call(new Object[]{context, textRenderer, text, x, y, color & 16777215 | 16777216});
        } else {
            return (Integer) original.call(new Object[]{context, textRenderer, text, x, y, color});
        }
    }

    @WrapOperation(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawTextWithShadow(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/Text;III)I"
        )}
    )
    private int wrapDrawText(DrawContext context, TextRenderer textRenderer, Text text, int x, int y, int color, Operation<Integer> original) {
        if (BetterTabConfigHolder.isFadeActive()) {
            color = BetterTabConfigHolder.applyFadeAlpha(color);
        }

        if (bephax$customFontActive()) {
            TabFontRenderer.get().submit(text.asOrderedText(), x, y, color);
            return (Integer) original.call(new Object[]{context, textRenderer, text, x, y, color & 16777215 | 16777216});
        } else {
            return (Integer) original.call(new Object[]{context, textRenderer, text, x, y, color});
        }
    }

    @WrapOperation(
        method = {"renderLatencyIcon", "renderHearts"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Ljava/util/function/Function;Lnet/minecraft/util/Identifier;IIII)V"
        )}
    )
    private void bephax$fadeSprite(DrawContext context, java.util.function.Function<Identifier, RenderLayer> pipeline, Identifier sprite, int x, int y, int width, int height, Operation<Void> original) {
        if (BetterTabConfigHolder.isFadeActive()) {
            context.drawGuiTexture(RenderLayer::getGuiTextured, sprite, x, y, width, height, BetterTabConfigHolder.applyFadeAlpha(-1));
        } else {
            original.call(new Object[]{context, pipeline, sprite, x, y, width, height});
        }
    }

    @WrapOperation(
        method = {"renderScoreboardObjective", "renderHearts"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawTextWithShadow(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/Text;III)I"
        )}
    )
    private int bephax$fadeScoreText(DrawContext context, TextRenderer textRenderer, Text text, int x, int y, int color, Operation<Integer> original) {
        if (BetterTabConfigHolder.isFadeActive()) {
            color = BetterTabConfigHolder.applyFadeAlpha(color);
        }

        return (Integer) original.call(new Object[]{context, textRenderer, text, x, y, color});
    }

    @WrapOperation(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/font/TextRenderer;getWidth(Lnet/minecraft/text/StringVisitable;)I"
        )}
    )
    private int bephax$visitableWidthWithCustomFont(TextRenderer textRenderer, StringVisitable text, Operation<Integer> original) {
        return bephax$customFontActive() ? TabFontRenderer.get().scaledWidth(text) : (Integer)original.call(new Object[]{textRenderer, text});
    }

    @WrapOperation(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/font/TextRenderer;getWidth(Lnet/minecraft/text/OrderedText;)I"
        )}
    )
    private int bephax$orderedWidthWithCustomFont(TextRenderer textRenderer, OrderedText text, Operation<Integer> original) {
        return bephax$customFontActive() ? TabFontRenderer.get().scaledWidth(text) : (Integer)original.call(new Object[]{textRenderer, text});
    }

    @WrapOperation(
        method = {"render"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/font/TextRenderer;getWidth(Ljava/lang/String;)I"
        )}
    )
    private int bephax$stringWidthWithCustomFont(TextRenderer textRenderer, String text, Operation<Integer> original) {
        return bephax$customFontActive() ? TabFontRenderer.get().scaledWidth(text) : (Integer)original.call(new Object[]{textRenderer, text});
    }

    @ModifyConstant(
        method = {"render"},
        constant = {@Constant(
            intValue = 13
        )}
    )
    private int bephax$columnPadding(int padding) {
        if (!bephax$customFontActive()) {
            return padding;
        } else {
            return BetterTabConfigHolder.shouldHidePing() ? 3 : 10;
        }
    }

    @ModifyVariable(
        method = {"render"},
        at = @At(
            value = "STORE",
            ordinal = 2
        ),
        index = 15
    )
    private int bephax$fixedColumnWidth(int columnWidth) {
        if (!BetterTabConfigHolder.useFixedSectionWidth()) {
            return columnWidth;
        } else {
            int max = MeteorClient.mc.getWindow().getScaledWidth() - 50;
            return Math.min(BetterTabConfigHolder.getSectionWidth(), Math.max(20, max));
        }
    }

    @ModifyArg(
        method = {"render"},
        at = @At(
            value = "INVOKE",
            target = "Ljava/lang/Math;min(II)I"
        ),
        index = 0
    )
    private int bephax$dropLatencyWidth(int width) {
        BetterTab betterTab = (BetterTab)Modules.get().get(BetterTab.class);
        return betterTab != null && betterTab.isActive() && BetterTabConfigHolder.shouldHidePing() && betterTab.accurateLatency.get() ? width - 30 : width;
    }
}
