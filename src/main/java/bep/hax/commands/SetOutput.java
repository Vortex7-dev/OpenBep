package bep.hax.commands;

import bep.hax.modules.StashMover;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class SetOutput extends Command {
    public SetOutput() {
        super("setoutput", "Start output area selection for StashMover module", new String[0]);
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.executes(context -> {
            if (mc.player == null) {
                return 0;
            } else {
                StashMover module = (StashMover)Modules.get().get(StashMover.class);
                if (module != null) {
                    if (module.isSelecting()) {
                        module.cancelSelection();
                        this.info("Previous selection cancelled", new Object[0]);
                    }

                    module.startOutputSelection();
                    this.info("\u00a7bOutput area selection started!", new Object[0]);
                    this.info("\u00a7eLeft-click the first corner block", new Object[0]);
                    this.info("\u00a77Press \u00a7cESC \u00a77to cancel selection", new Object[0]);
                } else {
                    this.error("StashMover module not found!", new Object[0]);
                }

                return 1;
            }
        });
    }
}
