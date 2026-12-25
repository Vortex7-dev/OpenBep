package bep.hax.commands;

import bep.hax.modules.StashMover;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class StashStatus extends Command {
    public StashStatus() {
        super("stashstatus", "Check StashMover areas and configuration", new String[0]);
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.executes(context -> {
            if (mc.player == null) {
                return 0;
            } else {
                StashMover module = (StashMover)Modules.get().get(StashMover.class);
                if (module != null) {
                    String prefix = (String)Config.get().prefix.get();
                    this.info("\u00a76=== StashMover Status ===");
                    if (module.isActive()) {
                        this.info("\u00a7aModule: \u00a7fACTIVE");
                        this.info("\u00a77State: \u00a7f%s", module.getCurrentState());
                        this.info("\u00a77Items moved: \u00a7f%s", module.getItemsTransferred());
                        this.info("\u00a77Containers processed: \u00a7f%s", module.getContainersProcessed());
                    } else {
                        this.info("\u00a7cModule: \u00a7fINACTIVE");
                        this.info("\u00a77Use \u00a7f%sstash-mover \u00a77to activate", prefix);
                    }

                    this.info("");
                    boolean hasInput = module.hasInputArea();
                    boolean hasOutput = module.hasOutputArea();
                    if (hasInput) {
                        this.info("\u00a7aInput Area: \u00a7fSET");
                        this.info("\u00a77  Containers: \u00a7f%s", module.getInputContainerCount());
                    } else {
                        this.info("\u00a7cInput Area: \u00a7fNOT SET");
                        this.info("\u00a77  Use \u00a7f%ssetinput \u00a77to select", prefix);
                    }

                    if (hasOutput) {
                        this.info("\u00a7bOutput Area: \u00a7fSET");
                        this.info("\u00a77  Containers: \u00a7f%s", module.getOutputContainerCount());
                    } else {
                        this.info("\u00a7cOutput Area: \u00a7fNOT SET");
                        this.info("\u00a77  Use \u00a7f%ssetoutput \u00a77to select", prefix);
                    }

                    if (hasInput && hasOutput) {
                        this.info("");
                        this.info("\u00a7aReady to use! \u00a77Enable module to start.");
                    }
                } else {
                    this.error("StashMover module not found!");
                }

                return 1;
            }
        });
    }
}
