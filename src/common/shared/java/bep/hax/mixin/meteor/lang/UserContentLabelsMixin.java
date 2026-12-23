package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    targets = {"meteordevelopment/meteorclient/systems/modules/render/WaypointsModule", "meteordevelopment/meteorclient/gui/tabs/builtin/ProfilesTab$ProfilesScreen", "meteordevelopment/meteorclient/gui/tabs/builtin/FriendsTab$FriendsScreen", "meteordevelopment/meteorclient/gui/tabs/builtin/MacrosTab$MacrosScreen", "meteordevelopment/meteorclient/gui/screens/ProxiesScreen", "meteordevelopment/meteorclient/gui/widgets/WAccount", "meteordevelopment/meteorclient/systems/modules/render/marker/Marker", "meteordevelopment/meteorclient/systems/modules/player/FakePlayer"},
    remap = false
)
public abstract class UserContentLabelsMixin {
    public UserContentLabelsMixin() {
    }

    @WrapOperation(
        method = {"initTable", "init", "fillList", "fillTable"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/gui/GuiTheme;label(Ljava/lang/String;)Lmeteordevelopment/meteorclient/gui/widgets/WLabel;"
        )}
    )
    private WLabel bephax$verbatim(GuiTheme theme, String text, Operation<WLabel> original) {
        return Lang.verbatim(() -> (WLabel)original.call(new Object[]{theme, text}));
    }
}
