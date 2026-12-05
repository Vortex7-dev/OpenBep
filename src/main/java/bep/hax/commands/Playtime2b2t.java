package bep.hax.commands;

import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.commands.ApiHandler;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.concurrent.TimeUnit;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class Playtime2b2t extends Command {
    private static final String API_ENDPOINT = "/playtime?playerName=";

    public Playtime2b2t() {
        super("playtime2b2t", "Check the total playtime of a 2b2t player.", new String[]{"pt", "playtime"});
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(
            argument("player", StringArgumentType.word())
                .suggests(
                    (ctx, suggestionsBuilder) -> mc.getConnection() != null
                        ? net.minecraft.commands.SharedSuggestionProvider.suggest(mc.getConnection().getOnlinePlayers().stream().map(entry -> entry.getProfile().name()), suggestionsBuilder)
                        : suggestionsBuilder.buildFuture()
                )
                .executes(ctx -> {
                    this.executePlaytime((String)ctx.getArgument("player", String.class));
                    return 1;
                })
        );
        builder.executes(ctx -> {
            ApiHandler.sendResponse(Lang.tr("\u00a72Usage: \u00a7a/playtime <player>"));
            return 1;
        });
    }

    private void executePlaytime(String playerName) {
        MeteorExecutor.execute(
            () -> {
                String response = new ApiHandler().fetchResponse("https://api.2b2t.vc/playtime?playerName=" + playerName.trim());
                if (response != null) {
                    if (response.equals("204 Undocumented")) {
                        ApiHandler.sendNotFoundResponse(playerName);
                    } else {
                        try {
                            JsonElement json = JsonParser.parseString(response);
                            if (!json.getAsJsonObject().has("playtimeSeconds")) {
                                ApiHandler.sendErrorResponse();
                                return;
                            }

                            long totalSeconds = json.getAsJsonObject().get("playtimeSeconds").getAsLong();
                            if (totalSeconds <= 0L) {
                                ApiHandler.sendResponse(Lang.f("\u00a72%s \u00a77has no recorded playtime", playerName));
                                return;
                            }

                            long days = TimeUnit.SECONDS.toDays(totalSeconds);
                            long hours = TimeUnit.SECONDS.toHours(totalSeconds) % 24L;
                            long minutes = TimeUnit.SECONDS.toMinutes(totalSeconds) % 60L;
                            StringBuilder time = new StringBuilder();
                            if (days > 0L) {
                                time.append("\u00a7a").append(days).append("\u00a77d ");
                            }

                            if (hours > 0L || days > 0L) {
                                time.append("\u00a7a").append(hours).append("\u00a77h ");
                            }

                            time.append("\u00a7a").append(minutes).append("\u00a77m");
                            double totalHours = totalSeconds / 3600.0;
                            ApiHandler.sendResponse(
                                Lang.f("\u00a72%s\u00a77: %s \u00a78(%sh total)", playerName, time, String.format("%.0f", totalHours)), playerName
                            );
                        } catch (Exception var14) {
                            ApiHandler.sendErrorResponse();
                            LogUtil.error("Parse error: " + var14.getMessage(), "Playtime2b2t");
                        }
                    }
                }
            }
        );
    }
}
