package bep.hax.commands;

import bep.hax.modules.StashMover;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class SetInput extends Command {
    public SetInput() {
        super("setinput", "Start input area selection for StashMover module", new String[0]);
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.executes(context -> {
            if (mc.player == null) {
                this.error("Player is null!");
                return 0;
            } else {
                StashMover module = (StashMover)Modules.get().get(StashMover.class);
                if (module != null) {
                    if (module.isSelecting()) {
                        module.cancelSelection();
                        this.info("Previous selection cancelled");
                    }

                    module.startInputSelection();
                    this.info("\u00a7aInput area selection started!");
                    this.info("\u00a7eLeft-click the first corner block");
                    this.info("\u00a77Press \u00a7cESC \u00a77to cancel selection");
                } else {
                    this.error("StashMover module not found!");
                }

                return 1;
            }
        });
    }
}
