package bep.hax.commands;

import bep.hax.modules.StashMover;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class SetClear extends Command {
    public SetClear() {
        super("setclear", "Clear all StashMover area selections", new String[0]);
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.executes(context -> {
            StashMover module = (StashMover)Modules.get().get(StashMover.class);
            if (module != null) {
                module.clearAreas();
                this.info("\u00a7cAll StashMover areas have been cleared", new Object[0]);
                String prefix = (String)Config.get().prefix.get();
                this.info("\u00a77Use \u00a7f%ssetinput \u00a77and \u00a7f%ssetoutput \u00a77to select new areas", new Object[]{prefix, prefix});
            } else {
                this.error("StashMover module not found!", new Object[0]);
            }

            return 1;
        });
    }
}
