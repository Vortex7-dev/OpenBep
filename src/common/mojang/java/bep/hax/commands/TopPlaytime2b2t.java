package bep.hax.commands;

import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.commands.ApiHandler;
import bep.hax.util.commands.ApiTimeFormat;
import com.google.gson.Gson;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class TopPlaytime2b2t extends Command {
    private static final String API_TOP = "/playtime/top";
    private static final String API_TOP_MONTH = "/playtime/top/month";

    public TopPlaytime2b2t() {
        super("topplaytime2b2t", "View playtime leaderboard for 2b2t.", new String[]{"toppt", "leaderboard"});
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(literal("month").executes(ctx -> {
            this.executeTop(true);
            return 1;
        }));
        builder.then(literal("alltime").executes(ctx -> {
            this.executeTop(false);
            return 1;
        }));
        builder.executes(ctx -> {
            this.executeTop(false);
            return 1;
        });
    }

    private void executeTop(boolean monthly) {
        MeteorExecutor.execute(() -> {
            String endpoint = monthly ? API_TOP_MONTH : API_TOP;
            String response = new ApiHandler().fetchResponse("https://api.2b2t.vc" + endpoint);
            if (response != null) {
                try {
                    Gson gson = new Gson();
                    PlaytimeResponse resp = gson.fromJson(response, PlaytimeResponse.class);
                    if (resp == null || resp.players == null || resp.players.isEmpty()) {
                        ApiHandler.sendResponse(Lang.tr("\u00a77No playtime data available"));
                        return;
                    }

                    StringBuilder sb = new StringBuilder();
                    sb.append(monthly ? Lang.tr("\u00a7eTop Playtime \u00a78(Monthly)") : Lang.tr("\u00a7eTop Playtime \u00a78(All-Time)")).append("\n");
                    int rank = 1;

                    for (PlaytimeEntry e : resp.players) {
                        if (rank > 5) {
                            break;
                        }

                        String c = rank == 1 ? "\u00a76" : (rank == 2 ? "\u00a7f" : (rank == 3 ? "\u00a7c" : "\u00a77"));
                        String time = ApiTimeFormat.formatPlaytime(e.playtimeSeconds);
                        sb.append(c).append(rank).append(". \u00a7f").append(e.playerName).append(" \u00a7e").append(time);
                        if (rank < 5) {
                            sb.append(" \u00a78| ");
                        }

                        rank++;
                    }

                    ApiHandler.sendResponse(sb.toString());
                } catch (Exception parseError) {
                    ApiHandler.sendErrorResponse();
                    LogUtil.error("Parse error: " + parseError.getMessage(), "TopPlaytime2b2t");
                }
            }
        });
    }

    private record PlaytimeEntry(String playerName, long playtimeSeconds) {
    }

    private record PlaytimeResponse(List<PlaytimeEntry> players) {
    }
}
