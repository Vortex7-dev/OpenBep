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
                    this.info("\u00a76=== StashMover Status ===", new Object[0]);
                    if (module.isActive()) {
                        this.info("\u00a7aModule: \u00a7fACTIVE", new Object[0]);
                        this.info("\u00a77State: \u00a7f%s", new Object[]{module.getCurrentState()});
                        this.info("\u00a77Items moved: \u00a7f%s", new Object[]{module.getItemsTransferred()});
                        this.info("\u00a77Containers processed: \u00a7f%s", new Object[]{module.getContainersProcessed()});
                    } else {
                        this.info("\u00a7cModule: \u00a7fINACTIVE", new Object[0]);
                        this.info("\u00a77Use \u00a7f%sstash-mover \u00a77to activate", new Object[]{prefix});
                    }

                    this.info("", new Object[0]);
                    boolean hasInput = module.hasInputArea();
                    boolean hasOutput = module.hasOutputArea();
                    if (hasInput) {
                        this.info("\u00a7aInput Area: \u00a7fSET", new Object[0]);
                        this.info("\u00a77  Containers: \u00a7f%s", new Object[]{module.getInputContainerCount()});
                    } else {
                        this.info("\u00a7cInput Area: \u00a7fNOT SET", new Object[0]);
                        this.info("\u00a77  Use \u00a7f%ssetinput \u00a77to select", new Object[]{prefix});
                    }

                    if (hasOutput) {
                        this.info("\u00a7bOutput Area: \u00a7fSET", new Object[0]);
                        this.info("\u00a77  Containers: \u00a7f%s", new Object[]{module.getOutputContainerCount()});
                    } else {
                        this.info("\u00a7cOutput Area: \u00a7fNOT SET", new Object[0]);
                        this.info("\u00a77  Use \u00a7f%ssetoutput \u00a77to select", new Object[]{prefix});
                    }

                    if (hasInput && hasOutput) {
                        this.info("", new Object[0]);
                        this.info("\u00a7aReady to use! \u00a77Enable module to start.", new Object[0]);
                    }
                } else {
                    this.error("StashMover module not found!", new Object[0]);
                }

                return 1;
            }
        });
    }
}
