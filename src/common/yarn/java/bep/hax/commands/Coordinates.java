package bep.hax.commands;

import bep.hax.util.Lang;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.render.MeteorToast.Builder;
import net.minecraft.item.Items;
import net.minecraft.command.CommandSource;

public class Coordinates extends Command {
    public Coordinates() {
        super("coordinates", "Copies your coordinates to the clipboard.", new String[]{"coords"});
    }

    public void build(LiteralArgumentBuilder<CommandSource> builder) {
        builder.executes(
            context -> {
                mc.keyboard
                    .setClipboard(
                        "%d, %d, %d"
                            .formatted(
                                mc.player.getBlockPos().getX(),
                                mc.player.getBlockPos().getY(),
                                mc.player.getBlockPos().getZ()
                            )
                    );
                mc.getToastManager()
                    .add(new Builder(Lang.tr("Coordinates")).text(Lang.tr("Copied to clipboard.")).icon(Items.NETHERITE_PICKAXE).duration(5000L).build());
                return 1;
            }
        );
    }
}
