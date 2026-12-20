package bep.hax.mixin;

import bep.hax.modules.WebChat;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ChatScreen.class})
public abstract class ChatScreenMixin extends Screen {
    @Shadow
    protected EditBox input;
    @Shadow
    private CommandSuggestions commandSuggestions;

    protected ChatScreenMixin(Component title) {
        super(title);
    }

    @Inject(
        method = {"extractRenderState"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void onRender(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        Modules modules = Modules.get();
        if (modules != null) {
            WebChat webChat = (WebChat)modules.get(WebChat.class);
            if (webChat != null && webChat.isActive() && webChat.shouldHideInGameChat()) {
                if (this.input != null) {
                    context.fill(
                        2, this.height - 14 - 2, this.width - 2, this.height - 2, this.minecraft.options.getBackgroundColor(Integer.MIN_VALUE)
                    );
                    this.input.extractWidgetRenderState(context, mouseX, mouseY, delta);
                    if (this.commandSuggestions != null) {
                        this.commandSuggestions.extractRenderState(context, mouseX, mouseY);
                    }
                }

                ci.cancel();
            }
        }
    }
}
