package bep.hax.mixin.meteor;

import bep.hax.util.TracerRenderer;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.renderer.Renderer3D;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.Settings;
import meteordevelopment.meteorclient.settings.DoubleSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.render.Tracers;
import meteordevelopment.meteorclient.utils.entity.Target;
import meteordevelopment.meteorclient.utils.render.RenderUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {Tracers.class},
    remap = false
)
public class TracersMixin {
    @Unique
    private static final int BEPHAX_FADE_SEGMENTS = 12;
    @Unique
    private Setting<Double> bephax$thickness;
    @Unique
    private Setting<Double> bephax$centerGap;
    @Unique
    private Setting<Boolean> bephax$fade;
    @Unique
    private Setting<Double> bephax$minDistance;
    @Unique
    private Setting<Boolean> bephax$hideBehind;
    @Unique
    private Setting<?> bephax$target;
    @Unique
    private boolean bephax$skipStem;
    @Unique
    private double bephax$endY;

    public TracersMixin() {
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$addSettings(CallbackInfo ci) {
        Settings settings = ((Module)(Object)this).settings;
        this.bephax$target = settings.get("target");
        Setting<?> style = settings.get("style");
        IVisible lines = () -> style == null || "Lines".equals(String.valueOf(style.get()));
        SettingGroup sgBephax = settings.createGroup("BepHax");
        this.bephax$thickness = sgBephax.add(
            ((Builder)((Builder)((Builder)new Builder().name("thickness"))
                        .description("Tracer thickness in GUI pixels. Tracers are drawn as camera-facing quads instead of one-pixel GPU lines."))
                    .defaultValue(1.5)
                    .min(0.5)
                    .sliderRange(0.5, 6.0)
                    .visible(lines))
                .build()
        );
        this.bephax$centerGap = sgBephax.add(
            ((Builder)((Builder)((Builder)new Builder().name("center-gap"))
                        .description("Radius in GUI pixels to leave empty around the crosshair, so tracers don't pile into one point and smear."))
                    .defaultValue(0.0)
                    .min(0.0)
                    .sliderRange(0.0, 120.0)
                    .visible(lines))
                .build()
        );
        this.bephax$fade = sgBephax.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("fade-to-center"))
                            .description("Fades tracers out towards the crosshair."))
                        .defaultValue(false))
                    .visible(lines))
                .build()
        );
        this.bephax$minDistance = sgBephax.add(
            ((Builder)((Builder)((Builder)new Builder().name("min-distance"))
                        .description("Hide tracers to entities closer than this; they sweep across the whole screen as you turn."))
                    .defaultValue(0.0)
                    .min(0.0)
                    .sliderRange(0.0, 32.0)
                    .visible(lines))
                .build()
        );
        this.bephax$hideBehind = sgBephax.add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("hide-behind"))
                            .description("Hide tracers to entities behind you, which otherwise whip across the screen as they cross the view plane."))
                        .defaultValue(true))
                    .visible(lines))
                .build()
        );
    }

    @Redirect(
        method = {"onRender"},
        at = @At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/renderer/Renderer3D;line(DDDDDDLmeteordevelopment/meteorclient/utils/render/color/Color;)V"
        )
    )
    private void bephax$drawAsQuads(Renderer3D renderer, double x1, double y1, double z1, double x2, double y2, double z2, Color color) {
        if (this.bephax$thickness == null) {
            renderer.line(x1, y1, z1, x2, y2, z2, color);
        } else {
            double scale = TracerRenderer.guiScale();
            double width = (Double)this.bephax$thickness.get() * scale;
            Vec3d center = RenderUtils.center;
            if (center != null && x1 == center.x && y1 == center.y && z1 == center.z) {
                this.bephax$endY = y2;
                this.bephax$skipStem = !this.bephax$shouldDraw(x2, y2, z2);
                if (!this.bephax$skipStem) {
                    TracerRenderer.tracer(renderer, x2, y2, z2, color, width, (Double)this.bephax$centerGap.get() * scale, this.bephax$fade.get() ? 12 : 1);
                }
            } else if (!this.bephax$skipStem) {
                double height = y2 - y1;
                double feet = this.bephax$stemFeet(y1, height);
                TracerRenderer.segment(renderer, x1, feet, z1, x2, feet + height, z2, color, color, width);
            }
        }
    }

    @Unique
    private boolean bephax$shouldDraw(double x, double y, double z) {
        if ((Boolean)this.bephax$hideBehind.get() && TracerRenderer.isBehindCamera(x, y, z)) {
            return false;
        } else {
            double min = (Double)this.bephax$minDistance.get();
            return min <= 0.0 ? true : MeteorClient.mc.gameRenderer.getCamera().getCameraPos().squaredDistanceTo(x, y, z) >= min * min;
        }
    }

    @Unique
    private double bephax$stemFeet(double rawFeet, double height) {
        if (!(this.bephax$target != null && this.bephax$target.get() instanceof Target target)) {
            return rawFeet;
        } else if (target == Target.Head) {
            return this.bephax$endY - height;
        } else {
            return target == Target.Body ? this.bephax$endY - height / 2.0 : this.bephax$endY;
        }
    }
}
