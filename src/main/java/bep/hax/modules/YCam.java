package bep.hax.modules;

import bep.hax.Bep;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.DoubleSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.math.MathHelper;
import net.minecraft.client.option.Perspective;

public class YCam extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    public final Setting<Double> yLevel = this.sgGeneral
        .add(
            ((Builder)((Builder)new Builder().name("y-level")).description("The Y level to lock the camera to."))
                .defaultValue(83.0)
                .range(-64.0, 320.0)
                .sliderRange(-64.0, 320.0)
                .build()
        );
    public final Setting<Boolean> togglePerspective = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("toggle-perspective"))
                        .description("Changes your perspective on toggle."))
                    .defaultValue(true))
                .build()
        );
    public final Setting<Double> sensitivity = this.sgGeneral
        .add(
            ((Builder)((Builder)new Builder().name("sensitivity")).description("Camera rotation sensitivity."))
                .defaultValue(8.0)
                .min(0.1)
                .sliderMax(10.0)
                .build()
        );
    public final Setting<Boolean> syncYaw = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("sync-yaw"))
                        .description("Sync camera yaw with player yaw, allowing you to steer while keeping pitch independent."))
                    .defaultValue(true))
                .build()
        );
    public float cameraYaw;
    public float cameraPitch;
    private Perspective prePers;

    public YCam() {
        super(Bep.HUNT_CATEGORY, "y-cam", "Lock camera Y to a configurable level while following player X/Z. Look around freely with mouse.");
    }

    public void onActivate() {
        if (this.mc.player != null) {
            this.cameraYaw = this.mc.player.getYaw();
            this.cameraPitch = this.mc.player.getPitch();
            this.prePers = this.mc.options.getPerspective();
            if (this.prePers != Perspective.THIRD_PERSON_BACK && (Boolean)this.togglePerspective.get()) {
                this.mc.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            }
        }
    }

    public void onDeactivate() {
        if (this.mc.options.getPerspective() != this.prePers && (Boolean)this.togglePerspective.get()) {
            this.mc.options.setPerspective(this.prePers);
        }
    }

    @EventHandler
    private void onTick(Post event) {
        if (this.mc.player != null) {
            if ((Boolean)this.syncYaw.get()) {
                this.cameraYaw = this.mc.player.getYaw();
            }

            this.cameraPitch = MathHelper.clamp(this.cameraPitch, -90.0F, 90.0F);
        }
    }
}
