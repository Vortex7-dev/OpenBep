package bep.hax.commands;

import bep.hax.util.EnemyManager;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class EnemyCommand extends Command {
    public EnemyCommand() {
        super("enemy", "Manage friends marked as enemies", new String[0]);
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(literal("add").then(argument("name", StringArgumentType.word()).executes(context -> {
            String name = (String)context.getArgument("name", String.class);
            if (EnemyManager.get().isEnemy(name)) {
                this.error("(highlight)%s(default) is already marked as an enemy.", new Object[]{name});
                return 1;
            } else {
                if (EnemyManager.get().add(name)) {
                    this.info("Marked (highlight)%s(default) as an enemy.", new Object[]{name});
                } else {
                    this.error("Failed to mark (highlight)%s(default) as an enemy.", new Object[]{name});
                }

                return 1;
            }
        })));
        builder.then(literal("remove").then(argument("name", StringArgumentType.word()).executes(context -> {
            String name = (String)context.getArgument("name", String.class);
            if (!EnemyManager.get().isEnemy(name)) {
                this.error("(highlight)%s(default) is not marked as an enemy.", new Object[]{name});
                return 1;
            } else {
                if (EnemyManager.get().remove(name)) {
                    this.info("Removed (highlight)%s(default) from enemies.", new Object[]{name});
                } else {
                    this.error("Failed to remove (highlight)%s(default) from enemies.", new Object[]{name});
                }

                return 1;
            }
        })));
        builder.then(literal("list").executes(context -> {
            if (EnemyManager.get().count() == 0) {
                this.info("No enemies marked.", new Object[0]);
                return 1;
            } else {
                this.info("--- Enemies (highlight)(%d)(default) ---", new Object[]{EnemyManager.get().count()});

                for (String name : EnemyManager.get().getEnemyNames()) {
                    this.info(" - (highlight)%s", new Object[]{name});
                }

                return 1;
            }
        }));
        builder.then(literal("clear").executes(context -> {
            int count = EnemyManager.get().count();
            if (count == 0) {
                this.info("No enemies to clear.", new Object[0]);
                return 1;
            } else {
                EnemyManager.get().clear();
                this.info("Cleared (highlight)%d(default) enemies.", new Object[]{count});
                return 1;
            }
        }));
    }
}
