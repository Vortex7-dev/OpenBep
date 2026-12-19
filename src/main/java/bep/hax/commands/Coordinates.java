package bep.hax.commands;

import bep.hax.util.Lang;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.render.MeteorToast;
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
                    .add(new MeteorToast(Items.NETHERITE_PICKAXE, Lang.tr("Coordinates"), Lang.tr("Copied to clipboard."), 5000L));
                return 1;
            }
        );
    }
}
