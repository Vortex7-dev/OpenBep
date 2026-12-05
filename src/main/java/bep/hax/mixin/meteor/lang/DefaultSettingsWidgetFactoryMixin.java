package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import meteordevelopment.meteorclient.gui.DefaultSettingsWidgetFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(
    value = {DefaultSettingsWidgetFactory.class},
    remap = false
)
public abstract class DefaultSettingsWidgetFactoryMixin {
    public DefaultSettingsWidgetFactoryMixin() {
    }

    @ModifyExpressionValue(
        method = {"group"},
        at = {@At(
            value = "FIELD",
            target = "Lmeteordevelopment/meteorclient/settings/SettingGroup;name:Ljava/lang/String;"
        )}
    )
    private String bephax$groupTitle(String name) {
        return Lang.tr(name);
    }

    @ModifyExpressionValue(
        method = {"group"},
        at = {@At(
            value = "FIELD",
            target = "Lmeteordevelopment/meteorclient/settings/Setting;title:Ljava/lang/String;",
            ordinal = 0
        )}
    )
    private String bephax$filterTitle(String title) {
        String translated = Lang.tr(title);
        return translated == title ? title : title + "\n" + translated;
    }

    @ModifyExpressionValue(
        method = {"group"},
        at = {@At(
            value = "FIELD",
            target = "Lmeteordevelopment/meteorclient/settings/Setting;title:Ljava/lang/String;",
            ordinal = 1
        )}
    )
    private String bephax$title(String title) {
        return Lang.tr(title);
    }
}
