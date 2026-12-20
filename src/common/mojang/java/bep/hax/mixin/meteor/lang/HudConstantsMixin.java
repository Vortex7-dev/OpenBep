package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import meteordevelopment.meteorclient.systems.hud.elements.ActiveModulesHud;
import meteordevelopment.meteorclient.systems.hud.elements.LagNotifierHud;
import meteordevelopment.meteorclient.systems.hud.elements.ModuleInfosHud;
import meteordevelopment.meteorclient.systems.hud.elements.PlayerRadarHud;
import meteordevelopment.meteorclient.systems.hud.elements.PotionTimersHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(
    value = {ActiveModulesHud.class, LagNotifierHud.class, ModuleInfosHud.class, PlayerRadarHud.class, PotionTimersHud.class},
    remap = false
)
public abstract class HudConstantsMixin {
    public HudConstantsMixin() {
    }

    @ModifyConstant(
        method = {"tick", "render*"},
        constant = {@Constant(
            stringValue = "Active Modules"
        ), @Constant(
            stringValue = "Potion Timers 0:00"
        ), @Constant(
            stringValue = "Players:"
        ), @Constant(
            stringValue = "Module Info"
        ), @Constant(
            stringValue = "ON"
        ), @Constant(
            stringValue = "OFF"
        ), @Constant(
            stringValue = "Time since last tick "
        )}
    )
    private String bephax$translate(String text) {
        return Lang.tr(text);
    }
}
