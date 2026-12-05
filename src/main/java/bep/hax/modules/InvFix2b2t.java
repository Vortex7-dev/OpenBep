package bep.hax.modules;

import bep.hax.Bep;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;

public class InvFix2b2t extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    public final Setting<Boolean> fixGhostItems = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("fix-ghost-items"))
                        .description("Prevents ghost items from appearing when dragging items like shulker boxes, bundles, and filled maps."))
                    .defaultValue(true))
                .build()
        );
    public final Setting<Boolean> fixBundles = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("fix-bundles"))
                        .description("Reverse the visible bundle preview without changing its contents or selection."))
                    .defaultValue(true))
                .build()
        );

    public InvFix2b2t() {
        super(Bep.CATEGORY, "2b2tInvFix", "Fixes ghost items and provides a reversed bundle preview. Credit: Enderkill98");
    }
}
