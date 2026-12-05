package bep.hax.mixin.meteor;

import bep.hax.mixin.meteor.accessor.SettingAccessor;
import bep.hax.util.InventoryLayout;
import bep.hax.util.InventoryTweaksConfigHolder;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.Settings;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.misc.InventoryTweaks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {InventoryTweaks.class},
    remap = false
)
public class InventoryTweaksMixin {
    @Unique
    private SettingGroup bephax$sgBephax;
    @Unique
    private SettingGroup bephax$sgLayout;
    @Unique
    private Setting<Boolean> bephax$hoverEffect;
    @Unique
    private Setting<Double> bephax$hoverEffectScale;
    @Unique
    private Setting<Boolean> bephax$fade;
    @Unique
    private Setting<Double> bephax$fadeDuration;
    @Unique
    private Setting<Boolean> bephax$layoutButtons;
    @Unique
    private Setting<Boolean> bephax$layoutButtonsInInventory;
    @Unique
    private Setting<Integer> bephax$layoutOffsetX;
    @Unique
    private Setting<Integer> bephax$layoutOffsetY;
    @Unique
    private Setting<Boolean> bephax$restockArmor;
    @Unique
    private Setting<Boolean> bephax$restockAutoClose;
    @Unique
    private Setting<InventoryLayout.RestockMode> bephax$restockMode;
    @Unique
    private Setting<Integer> bephax$restockVerify;

    public InventoryTweaksMixin() {
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$addSettings(CallbackInfo ci) {
        Settings settings = ((Module)(Object)this).settings;
        bephax$overrideDefault(settings.get("delay"), 22);
        bephax$overrideDefault(settings.get("initial-delay"), 50);
        bephax$overrideDefault(settings.get("random"), 7);
        this.bephax$sgBephax = settings.createGroup("BepHax");
        this.bephax$hoverEffect = this.bephax$sgBephax
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("hover-effect"))
                            .description("Pops the item under your cursor up in size with a soft glow when hovering slots in containers and inventories."))
                        .defaultValue(false))
                    .build()
            );
        InventoryTweaksConfigHolder.setHoverEffectSetting(this.bephax$hoverEffect);
        this.bephax$hoverEffectScale = this.bephax$sgBephax
            .add(
                ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                                .name("hover-effect-scale"))
                            .description("How much the hovered item grows."))
                        .defaultValue(1.4)
                        .min(1.0)
                        .sliderRange(1.0, 2.5)
                        .visible(() -> (Boolean)this.bephax$hoverEffect.get()))
                    .build()
            );
        InventoryTweaksConfigHolder.setHoverEffectScaleSetting(this.bephax$hoverEffectScale);
        this.bephax$fade = this.bephax$sgBephax
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("container-fade"))
                            .description("Fade container screens in from black when they open. Overlay only; never blocks input or delays closing."))
                        .defaultValue(false))
                    .build()
            );
        InventoryTweaksConfigHolder.setFadeSetting(this.bephax$fade);
        this.bephax$fadeDuration = this.bephax$sgBephax
            .add(
                ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                                .name("container-fade-duration"))
                            .description("How long the fade-in takes, in seconds."))
                        .defaultValue(0.15)
                        .min(0.0)
                        .sliderRange(0.0, 1.0)
                        .visible(() -> (Boolean)this.bephax$fade.get()))
                    .build()
            );
        InventoryTweaksConfigHolder.setFadeDurationSetting(this.bephax$fadeDuration);
        this.bephax$sgLayout = settings.createGroup("Inventory Layout");
        this.bephax$layoutButtons = this.bephax$sgLayout
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("layout-buttons"))
                            .description(
                                "Add Save and Restock buttons to containers. Save stores your current inventory as the layout; Restock pulls what is missing from the container into it."
                            ))
                        .defaultValue(true))
                    .build()
            );
        InventoryTweaksConfigHolder.setLayoutButtonsSetting(this.bephax$layoutButtons);
        this.bephax$layoutButtonsInInventory = this.bephax$sgLayout
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("layout-buttons-in-inventory"))
                                .description(
                                    "Also show the buttons in your regular inventory, where Restock rearranges items into the saved slots and equips saved armor."
                                ))
                            .defaultValue(false))
                        .visible(() -> (Boolean)this.bephax$layoutButtons.get()))
                    .build()
            );
        InventoryTweaksConfigHolder.setLayoutButtonsInInventorySetting(this.bephax$layoutButtonsInInventory);
        this.bephax$layoutOffsetX = this.bephax$sgLayout
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("offset-x"))
                                .description("Horizontal offset of the Save/Restock buttons from their default spot right of the container."))
                            .defaultValue(0))
                        .sliderRange(-200, 200)
                        .visible(() -> (Boolean)this.bephax$layoutButtons.get()))
                    .build()
            );
        InventoryTweaksConfigHolder.setLayoutOffsetXSetting(this.bephax$layoutOffsetX);
        this.bephax$layoutOffsetY = this.bephax$sgLayout
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("offset-y"))
                                .description("Vertical offset of the Save/Restock buttons from their default spot right of the container (negative = up)."))
                            .defaultValue(0))
                        .sliderRange(-200, 200)
                        .visible(() -> (Boolean)this.bephax$layoutButtons.get()))
                    .build()
            );
        InventoryTweaksConfigHolder.setLayoutOffsetYSetting(this.bephax$layoutOffsetY);
        this.bephax$restockArmor = this.bephax$sgLayout
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("restock-armor"))
                                .description(
                                    "Also fetch saved armor from the container and equip it once it closes. Equipping waits for a tick where you stand still and are not sneaking."
                                ))
                            .defaultValue(true))
                        .visible(() -> (Boolean)this.bephax$layoutButtons.get()))
                    .build()
            );
        InventoryTweaksConfigHolder.setRestockArmorSetting(this.bephax$restockArmor);
        this.bephax$restockAutoClose = this.bephax$sgLayout
            .add(
                ((Builder)((Builder)((Builder)((Builder)new Builder().name("auto-close"))
                                .description(
                                    "Close the container automatically when the restock is done so the armor phase can start as soon as you stand still."
                                ))
                            .defaultValue(false))
                        .visible(() -> (Boolean)this.bephax$layoutButtons.get() && (Boolean)this.bephax$restockArmor.get()))
                    .build()
            );
        InventoryTweaksConfigHolder.setRestockAutoCloseSetting(this.bephax$restockAutoClose);
        this.bephax$restockMode = this.bephax$sgLayout
            .add(
                ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                                    .name("restock-mode"))
                                .description(
                                    "Swap: number-key swaps, one packet per move, nothing left on the cursor. Click: pick up and put down like a hand; the only mode that tops up partial stacks."
                                ))
                            .defaultValue(InventoryLayout.RestockMode.CLICK))
                        .visible(() -> (Boolean)this.bephax$layoutButtons.get()))
                    .build()
            );
        InventoryTweaksConfigHolder.setRestockModeSetting(this.bephax$restockMode);
        this.bephax$restockVerify = this.bephax$sgLayout
            .add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("restock-verify"))
                                .description(
                                    "Ticks to wait once nothing is left to do before checking again, to catch moves the server did not accept. Raise on a laggy server."
                                ))
                            .defaultValue(10))
                        .min(1)
                        .max(60)
                        .sliderRange(4, 30)
                        .visible(() -> (Boolean)this.bephax$layoutButtons.get()))
                    .build()
            );
        InventoryTweaksConfigHolder.setRestockVerifySetting(this.bephax$restockVerify);
    }

    @Unique
    private static void bephax$overrideDefault(Setting<?> setting, Object value) {
        if (setting != null) {
            ((SettingAccessor)setting).setDefaultValue(value);
            setting.reset();
        }
    }
}
