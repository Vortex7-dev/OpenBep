package bep.hax.mixin;

import bep.hax.events.DisconnectedScreenEvent;
import bep.hax.util.Lang;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.AutoLog;
import net.minecraft.util.Formatting;
import net.minecraft.text.Text;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.DirectionalLayoutWidget;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({DisconnectedScreen.class})
public class DisconnectedScreenMixin extends Screen {
    @Shadow
    @Final
    private DirectionalLayoutWidget grid;

    protected DisconnectedScreenMixin(Text title) {
        super(title);
    }

    @Inject(
        method = {"init"},
        at = {@At("HEAD")}
    )
    public void init(CallbackInfo ci) {
        MeteorClient.EVENT_BUS.post(new DisconnectedScreenEvent());
    }

    @Inject(
        method = {"init"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/widget/DirectionalLayoutWidget;refreshPositions()V"
        )}
    )
    private void bephax$addDisableAutoLogButton(CallbackInfo ci) {
        AutoLog autoLog = (AutoLog)Modules.get().get(AutoLog.class);
        if (autoLog != null && autoLog.isActive()) {
            this.grid.add(ButtonWidget.builder(Text.literal(Lang.tr("Disable AutoLog")), button -> {
                if (autoLog.isActive()) {
                    autoLog.toggle();
                }

                button.active = false;
                button.setMessage(Text.literal(Lang.tr("AutoLog Disabled")).formatted(Formatting.GRAY));
            }).width(200).build());
        }
    }
}
