package bep.hax.commands;

import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.commands.ApiHandler;
import com.google.gson.Gson;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class IsBot2b2t extends Command {
    private static final String API_ENDPOINT = "/bots/month";

    public IsBot2b2t() {
        super("isbot2b2t", "Check if a player is a suspected bot on 2b2t.", new String[]{"isbot", "bot", "bots"});
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(literal("list").executes(ctx -> {
            this.executeBotsList();
            return 1;
        }));
        builder.then(
            argument("player", StringArgumentType.word())
                .suggests(
                    (ctx, suggestionsBuilder) -> mc.getConnection() != null
                        ? net.minecraft.commands.SharedSuggestionProvider.suggest(mc.getConnection().getOnlinePlayers().stream().map(entry -> entry.getProfile().name()), suggestionsBuilder)
                        : suggestionsBuilder.buildFuture()
                )
                .executes(ctx -> {
                    String player = (String)ctx.getArgument("player", String.class);
                    if (player.equalsIgnoreCase("list")) {
                        this.executeBotsList();
                    } else {
                        this.executeIsBot(player);
                    }

                    return 1;
                })
        );
        builder.executes(ctx -> {
            ApiHandler.sendResponse(Lang.tr("\u00a77Usage: \u00a7c/isbot <player> \u00a78or \u00a7c/isbot list"));
            return 1;
        });
    }

    private void executeBotsList() {
        MeteorExecutor.execute(() -> {
            String response = new ApiHandler().fetchResponse("https://api.2b2t.vc/bots/month");
            if (response != null) {
                try {
                    Gson gson = new Gson();
                    IsBot2b2t.BotResponse resp = (IsBot2b2t.BotResponse)gson.fromJson(response, IsBot2b2t.BotResponse.class);
                    if (resp == null || resp.players == null || resp.players.isEmpty()) {
                        ApiHandler.sendResponse(Lang.tr("\u00a77No suspected bots in last 30 days"));
                        return;
                    }

                    StringBuilder sb = new StringBuilder();
                    sb.append(Lang.f("\u00a7cSuspected Bots \u00a78(%s found)", resp.players.size())).append("\n");
                    int count = 0;

                    for (IsBot2b2t.BotEntry b : resp.players) {
                        if (count >= 10) {
                            sb.append(Lang.f("\u00a78+%s more", resp.players.size() - 10));
                            break;
                        }

                        sb.append("\u00a7c").append(b.playerName);
                        if (count < 9 && count < resp.players.size() - 1) {
                            sb.append(" \u00a78| ");
                        }

                        count++;
                    }

                    ApiHandler.sendResponse(sb.toString());
                } catch (Exception var7) {
                    ApiHandler.sendErrorResponse();
                    LogUtil.error("Parse error: " + var7.getMessage(), "IsBot2b2t");
                }
            }
        });
    }

    private void executeIsBot(String playerName) {
        MeteorExecutor.execute(() -> {
            String response = new ApiHandler().fetchResponse("https://api.2b2t.vc/bots/month");
            if (response != null) {
                try {
                    Gson gson = new Gson();
                    IsBot2b2t.BotResponse resp = (IsBot2b2t.BotResponse)gson.fromJson(response, IsBot2b2t.BotResponse.class);
                    if (resp == null || resp.players == null || resp.players.isEmpty()) {
                        ApiHandler.sendResponse(Lang.f("\u00a7a%s \u00a77is \u00a7anot\u00a77 a suspected bot", playerName));
                        return;
                    }

                    IsBot2b2t.BotEntry found = null;

                    for (IsBot2b2t.BotEntry b : resp.players) {
                        if (b.playerName != null && b.playerName.equalsIgnoreCase(playerName)) {
                            found = b;
                            break;
                        }
                    }

                    if (found != null) {
                        ApiHandler.sendResponse(Lang.f("\u00a7c%s \u00a77is a \u00a7csuspected bot", playerName), playerName);
                    } else {
                        ApiHandler.sendResponse(Lang.f("\u00a7a%s \u00a77is \u00a7anot\u00a77 a suspected bot", playerName), playerName);
                    }
                } catch (Exception var7) {
                    ApiHandler.sendErrorResponse();
                    LogUtil.error("Parse error: " + var7.getMessage(), "IsBot2b2t");
                }
            }
        });
    }

    private record BotEntry(String playerName, String uuid) {
    }

    private record BotResponse(List<IsBot2b2t.BotEntry> players) {
    }
}
