package bep.hax.modules;

// Adapted from Musheor-Addon (https://github.com/musheck/Musheor-Addon) by musheck, GPL-3.0-or-later.

import bep.hax.Bep;
import bep.hax.util.Lang;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.AutoReconnect;
import meteordevelopment.meteorclient.utils.world.Dimension;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.s2c.common.DisconnectS2CPacket;
import net.minecraft.text.Text;
import net.minecraft.world.World;

public class LogoutGoal extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();

    private final Setting<Dimension> dimension = this.sgGeneral.add(
        new EnumSetting.Builder<Dimension>()
            .name("dimension")
            .description("Dimension to watch for the goal.")
            .defaultValue(Dimension.Nether)
            .build()
    );
    private final Setting<Integer> xCoord = this.sgGeneral.add(
        new IntSetting.Builder()
            .name("x-coord")
            .description("Goal X coordinate.")
            .defaultValue(0)
            .range(-29999999, 29999999)
            .noSlider()
            .build()
    );
    private final Setting<Integer> zCoord = this.sgGeneral.add(
        new IntSetting.Builder()
            .name("z-coord")
            .description("Goal Z coordinate.")
            .defaultValue(0)
            .range(-29999999, 29999999)
            .noSlider()
            .build()
    );
    private final Setting<Integer> range = this.sgGeneral.add(
        new IntSetting.Builder()
            .name("range")
            .description("Distance from the goal at which to disconnect.")
            .defaultValue(32)
            .range(0, 512)
            .sliderRange(0, 200)
            .build()
    );
    private final Setting<Boolean> disableAutoReconnect = this.sgGeneral.add(
        new BoolSetting.Builder()
            .name("disable-auto-reconnect")
            .description("Turn off AutoReconnect before disconnecting.")
            .defaultValue(true)
            .build()
    );
    private final Setting<Boolean> autoDisable = this.sgGeneral.add(
        new BoolSetting.Builder()
            .name("auto-disable")
            .description("Disable this module after disconnecting.")
            .defaultValue(true)
            .build()
    );
    private final Setting<String> text = this.sgGeneral.add(
        new StringSetting.Builder()
            .name("text")
            .description("Message shown on the disconnect screen.")
            .defaultValue("Arrived at destination.")
            .build()
    );
    private final Setting<Boolean> showCoords = this.sgGeneral.add(
        new BoolSetting.Builder()
            .name("show-coords")
            .description("Append your coordinates to the disconnect message.")
            .defaultValue(true)
            .build()
    );

    public LogoutGoal() {
        super(Bep.CATEGORY, "logout-goal", "Disconnects when you reach a chosen coordinate in a dimension.");
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player == null || this.mc.world == null || this.mc.player.networkHandler == null) {
            return;
        }

        if (this.currentDimension() != this.dimension.get()) {
            return;
        }

        if (Math.abs(this.mc.player.getX() - this.xCoord.get()) > this.range.get()
            || Math.abs(this.mc.player.getZ() - this.zCoord.get()) > this.range.get()) {
            return;
        }

        String message = Lang.tr(this.text.get());
        if (this.showCoords.get()) {
            message += String.format(" X: %d Z: %d", Math.round(this.mc.player.getX()), Math.round(this.mc.player.getZ()));
        }

        if (this.disableAutoReconnect.get()) {
            AutoReconnect autoReconnect = Modules.get().get(AutoReconnect.class);
            if (autoReconnect != null && autoReconnect.isActive()) {
                autoReconnect.toggle();
            }
        }

        if (this.autoDisable.get()) {
            this.toggle();
        }

        this.mc.player.networkHandler.onDisconnect(new DisconnectS2CPacket(Text.literal(message)));
    }

    private Dimension currentDimension() {
        if (this.mc.world.getRegistryKey() == World.NETHER) {
            return Dimension.Nether;
        } else {
            return this.mc.world.getRegistryKey() == World.END ? Dimension.End : Dimension.Overworld;
        }
    }
}
