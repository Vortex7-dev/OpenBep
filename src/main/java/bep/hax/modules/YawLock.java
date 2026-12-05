package bep.hax.modules;

import bep.hax.Bep;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.MathHelper;

public class YawLock extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> bypass2b2t = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("2b2t-bypass")).description("Adds tiny yaw variations to bypass anticheat.")).defaultValue(true))
                .build()
        );
    private final Setting<Double> jitterAmount = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("jitter-amount"))
                        .description("Maximum jitter in degrees."))
                    .defaultValue(0.1)
                    .min(0.01)
                    .max(0.5)
                    .visible(this.bypass2b2t::get))
                .build()
        );
    private final Setting<Integer> jitterInterval = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("jitter-interval"))
                            .description("Ticks between jitter changes."))
                        .defaultValue(10))
                    .min(1)
                    .max(40)
                    .visible(this.bypass2b2t::get))
                .build()
        );
    private float lockedYaw = Float.NaN;
    private boolean leaving;
    private float jitter = 0.0F;
    private int tickCounter = 0;

    public YawLock() {
        super(Bep.HUNT_CATEGORY, "yaw-lock", "Locks your yaw to the closest 45-degree increment.");
    }

    public void onActivate() {
        this.tickCounter = 0;
        this.jitter = 0.0F;
        if (this.mc.player != null && this.mc.player.age != 0) {
            this.lockedYaw = snap(this.mc.player.getYaw());
        }
    }

    public void onDeactivate() {
        if (this.leaving) {
            this.leaving = false;
        } else {
            this.lockedYaw = Float.NaN;
        }
    }

    @EventHandler(
        priority = 200
    )
    private void onGameLeft(GameLeftEvent event) {
        this.leaving = true;
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null) {
            if (Float.isNaN(this.lockedYaw)) {
                if (this.mc.player.age == 0) {
                    return;
                }

                this.lockedYaw = snap(this.mc.player.getYaw());
            }

            float yawToSet = this.lockedYaw;
            if ((Boolean)this.bypass2b2t.get()) {
                this.tickCounter++;
                if (this.tickCounter >= (Integer)this.jitterInterval.get()) {
                    this.tickCounter = 0;
                    this.jitter = (float)((Math.random() * 2.0 - 1.0) * (Double)this.jitterAmount.get());
                }

                yawToSet = this.lockedYaw + this.jitter;
            }

            this.mc.player.setYaw(yawToSet);
            if (this.mc.player.hasVehicle()) {
                this.mc.player.getVehicle().setYaw(yawToSet);
            }
        }
    }

    public boolean isLocking() {
        return this.isActive() && !Float.isNaN(this.lockedYaw);
    }

    public String getInfoString() {
        return Float.isNaN(this.lockedYaw) ? null : String.format("%.0f\u00b0", this.lockedYaw);
    }

    private static float snap(float yaw) {
        return MathHelper.wrapDegrees(Math.round(yaw / 45.0F) * 45.0F);
    }

    public NbtCompound toTag() {
        NbtCompound tag = super.toTag();
        if (!Float.isNaN(this.lockedYaw)) {
            tag.putFloat("lockedYaw", this.lockedYaw);
        }

        return tag;
    }

    public Module fromTag(NbtCompound tag) {
        this.lockedYaw = tag.getFloat("lockedYaw", Float.NaN);
        return super.fromTag(tag);
    }
}
