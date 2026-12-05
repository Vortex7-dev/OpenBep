package bep.hax.commands;

import bep.hax.util.Lang;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.render.MeteorToast.Builder;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.world.item.Items;

public class Coordinates extends Command {
    public Coordinates() {
        super("coordinates", "Copies your coordinates to the clipboard.", new String[]{"coords"});
    }

    public void build(LiteralArgumentBuilder<SharedSuggestionProvider> builder) {
        builder.executes(
            context -> {
                mc.keyboardHandler
                    .setClipboard(
                        "%d, %d, %d"
                            .formatted(
                                mc.player.blockPosition().getX(),
                                mc.player.blockPosition().getY(),
                                mc.player.blockPosition().getZ()
                            )
                    );
                mc.getToastManager()
                    .addToast(new Builder(Lang.tr("Coordinates")).text(Lang.tr("Copied to clipboard.")).icon(Items.NETHERITE_PICKAXE).duration(5000L).build());
                return 1;
            }
        );
    }
}
