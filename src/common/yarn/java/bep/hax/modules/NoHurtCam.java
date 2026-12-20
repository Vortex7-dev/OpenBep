package bep.hax.modules;

import bep.hax.Bep;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;

public class NoHurtCam extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> disableHurtCam = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("Disable Hurt Cam")).description("Disables the camera shake/tilt when taking damage."))
                    .defaultValue(true))
                .build()
        );

    public NoHurtCam() {
        super(Bep.CATEGORY, "NoHurtCam", "Removes the hurt camera tilt and shake effect when taking damage.");
    }

    public boolean shouldDisableHurtCam() {
        return this.isActive() && (Boolean)this.disableHurtCam.get();
    }
}
