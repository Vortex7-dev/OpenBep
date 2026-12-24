package bep.hax.mixin.meteor.accessor;

import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(
    value = {Setting.class},
    remap = false
)
public interface SettingAccessor {
    @Mutable
    @Accessor("visible")
    void setVisible(IVisible visible);

    @Mutable
    @Accessor("description")
    void setDescription(String description);

    @Mutable
    @Accessor("title")
    void setTitle(String title);

    @Mutable
    @Accessor("defaultValue")
    <T> void setDefaultValue(T defaultValue);
}
