package bep.hax.hud;

import bep.hax.Bep;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.world.Timer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;

public class TimerSpeedHud extends HudElement {
    public static final HudElementInfo<TimerSpeedHud> INFO = new HudElementInfo(
        Bep.HUD_GROUP, "TimerSpeed", "Displays the current Timer module multiplier.", TimerSpeedHud::new
    );
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> showTitle = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("show-title")).description("Display the HUD title.")).defaultValue(true)).build());
    private final Setting<Integer> decimalPlaces = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("decimal-places"))
                        .description("Number of decimal places to show."))
                    .defaultValue(2))
                .min(0)
                .max(3)
                .sliderRange(0, 3)
                .build()
        );
    private final Setting<Double> textScale = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("text-scale"))
                    .description("Scale of the text."))
                .defaultValue(1.0)
                .min(0.1)
                .sliderRange(0.1, 3.0)
                .build()
        );
    private final Setting<Boolean> textShadow = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("text-shadow")).description("Render shadow behind the text.")).defaultValue(true)).build());
    private final Setting<SettingColor> titleColor = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("title-color"))
                    .description("Color for the title text."))
                .defaultValue(new SettingColor(255, 255, 255, 255))
                .build()
        );
    private final Setting<SettingColor> speedColor = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("speed-color"))
                    .description("Color for the timer speed text."))
                .defaultValue(new SettingColor(0, 255, 255, 255))
                .build()
        );

    public TimerSpeedHud() {
        super(INFO);
    }

    public void render(HudRenderer renderer) {
        double multiplier = this.getTimerMultiplier();
        if (MeteorClient.mc.world != null && MeteorClient.mc.player != null) {
            double curX = this.x;
            double curY = this.y;
            double maxWidth = 0.0;
            double height = 0.0;
            double textHeight = renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get());
            double spacing = 2.0;
            if ((Boolean)this.showTitle.get()) {
                String title = "Timer";
                double titleWidth = renderer.textWidth(title, (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                renderer.text(title, curX, curY, (Color)this.titleColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                curY += textHeight + spacing;
                height += textHeight + spacing;
                maxWidth = Math.max(maxWidth, titleWidth);
            }

            String speedText = String.format("%." + this.decimalPlaces.get() + "fx", multiplier);
            double speedWidth = renderer.textWidth(speedText, (Boolean)this.textShadow.get(), (Double)this.textScale.get());
            renderer.text(speedText, curX, curY, (Color)this.speedColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
            height += textHeight;
            maxWidth = Math.max(maxWidth, speedWidth);
            this.setSize(maxWidth, height);
        } else {
            if (this.isInEditor()) {
                double textHeight = renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get());
                double spacing = 2.0;
                double width = renderer.textWidth("1.00x", (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                double height = textHeight;
                double speedY = this.y;
                if ((Boolean)this.showTitle.get()) {
                    renderer.text("Timer", this.x, this.y, (Color)this.titleColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                    width = Math.max(width, renderer.textWidth("Timer", (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
                    height = textHeight + (textHeight + spacing);
                    speedY += textHeight + spacing;
                }

                renderer.text("1.00x", this.x, speedY, (Color)this.speedColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                this.setSize(width, height);
            } else {
                this.setSize(0.0, 0.0);
            }
        }
    }

    private double getTimerMultiplier() {
        Timer timer = (Timer)Modules.get().get(Timer.class);
        return timer == null ? 1.0 : timer.getMultiplier();
    }
}
