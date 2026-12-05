package bep.hax.mixin;

import bep.hax.config.BepConfig;
import bep.hax.util.Lang;
import bep.hax.util.Utils;
import com.llamalad7.mixinextras.sugar.Local;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.text.Text;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.GridWidget.Adder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({GameMenuScreen.class})
public class GameMenuScreenMixin extends Screen {
    protected GameMenuScreenMixin(Text title) {
        super(title);
    }

    @Inject(
        method = {"initWidgets"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/widget/GridWidget;refreshPositions()V"
        )}
    )
    private void addIllegalDisconnectButton(CallbackInfo ci, @Local Adder adder) {
        if (!MeteorClient.mc.isInSingleplayer() && (Boolean)BepConfig.illegalDisconnectButtonSetting.get()) {
            adder.add(ButtonWidget.builder(Text.literal(Lang.tr("Illegal Disconnect")), button -> {
                button.active = false;
                Utils.illegalDisconnect(false, (Utils.IllegalDisconnectMethod)BepConfig.illegalDisconnectMethodSetting.get());
            }).width(204).build(), 2);
        }
    }
}
