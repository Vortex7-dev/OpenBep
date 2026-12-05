package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.util.Lang;
import bep.hax.util.MsgUtil;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BlockPosSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

public class AngleCalculator extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<BlockPos> to = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("to")).description("Target coordinate to travel straight towards."))
                    .defaultValue(new BlockPos(0, 64, 1000)))
                .build()
        );
    private final Setting<Boolean> snapPitch = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("level-pitch"))
                        .description("Also set your pitch to 0 (level) when applying the angle."))
                    .defaultValue(true))
                .build()
        );
    private float targetYaw;

    public AngleCalculator() {
        super(Bep.CATEGORY, "angle-calculator", "Continuously locks your view towards a target coordinate to travel straight along it (highway trails).");
    }

    public void onActivate() {
        if (this.mc.player == null || this.mc.world == null) {
            this.toggle();
        } else if (!this.computeYaw()) {
            MsgUtil.sendModuleMsg(Lang.tr("You are already at the target point - nothing to aim at."), this.name);
            this.toggle();
        } else {
            double dx = ((BlockPos)this.to.get()).getX() + 0.5 - this.mc.player.getX();
            double dz = ((BlockPos)this.to.get()).getZ() + 0.5 - this.mc.player.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            MsgUtil.sendModuleMsg(
                Lang.f("Locking yaw to target: \u00a7a%.2f\u00b0\u00a7r  (distance \u00a7a%.1f\u00a7r blocks).", this.targetYaw, dist), this.name
            );
            this.applyView();
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null) {
            if (this.computeYaw()) {
                this.applyView();
            }
        }
    }

    private boolean computeYaw() {
        if (this.mc.player == null) {
            return false;
        } else {
            double dx = ((BlockPos)this.to.get()).getX() + 0.5 - this.mc.player.getX();
            double dz = ((BlockPos)this.to.get()).getZ() + 0.5 - this.mc.player.getZ();
            if (dx == 0.0 && dz == 0.0) {
                return false;
            } else {
                this.targetYaw = MathHelper.wrapDegrees((float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
                return true;
            }
        }
    }

    private void applyView() {
        if (this.mc.player != null) {
            this.mc.player.setYaw(this.targetYaw);
            if ((Boolean)this.snapPitch.get()) {
                this.mc.player.setPitch(0.0F);
            }

            if (this.mc.player.hasVehicle()) {
                this.mc.player.getVehicle().setYaw(this.targetYaw);
                if ((Boolean)this.snapPitch.get()) {
                    this.mc.player.getVehicle().setPitch(0.0F);
                }
            }
        }
    }
}
