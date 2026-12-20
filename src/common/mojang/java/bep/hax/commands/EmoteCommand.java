package bep.hax.commands;

import bep.hax.modules.Proximity;
import bep.hax.util.prox.EmoteManager;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import java.util.UUID;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class EmoteCommand extends Command {
    public EmoteCommand() {
        super("emote", "Play an emote, visible to nearby ProxChat users.", new String[]{"e"});
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(literal("list").executes(ctx -> {
            this.list();
            return 1;
        }));
        builder.then(literal("stop").executes(ctx -> {
            UUID uuid = EmoteManager.getInstance().stopLocal();
            Proximity.onLocalEmote(2, uuid, 0);
            this.noticeIfProxOff();
            return 1;
        }));
        builder.then(literal("reload").executes(ctx -> {
            EmoteManager.getInstance().reload();
            this.info("Reloaded (highlight)%d(default) emotes.", new Object[]{EmoteManager.getInstance().count()});
            return 1;
        }));
        builder.then(
            argument("name", StringArgumentType.greedyString())
                .suggests((ctx, suggestionsBuilder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(EmoteManager.getInstance().emoteNames(), suggestionsBuilder))
                .executes(ctx -> {
                    this.play((String)ctx.getArgument("name", String.class));
                    return 1;
                })
        );
        builder.executes(
            ctx -> {
                this.list();
                this.info(
                    "Usage: (highlight)%s <name>(default), (highlight)stop(default), (highlight)list(default) or (highlight)reload(default).",
                    new Object[]{this.toString()}
                );
                return 1;
            }
        );
    }

    private void list() {
        List<String> names = EmoteManager.getInstance().emoteNames();
        if (names.isEmpty()) {
            this.info("No emotes loaded.", new Object[0]);
        } else {
            this.info("Emotes (highlight)(%d)(default): %s", new Object[]{names.size(), String.join(", ", names)});
        }
    }

    private void play(String name) {
        if (mc.player == null) {
            this.error("Not in a world.", new Object[0]);
        } else if (!EmoteManager.getInstance().hasEmote(name)) {
            this.error("Unknown emote (highlight)%s(default). Use %s.", new Object[]{name, this.toString(new String[]{"list"})});
        } else {
            UUID uuid = EmoteManager.getInstance().playLocal(name);
            if (uuid == null) {
                this.error("Could not play emote (highlight)%s(default).", new Object[]{name});
            } else {
                Proximity.onLocalEmote(0, uuid, 0);
                this.noticeIfProxOff();
            }
        }
    }

    private void noticeIfProxOff() {
        Proximity prox = (Proximity)Modules.get().get(Proximity.class);
        if (prox == null || !prox.isActive()) {
            this.info("Proximity is off \u2014 emote played locally only.", new Object[0]);
        }
    }
}
