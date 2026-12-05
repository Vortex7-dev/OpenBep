package bep.hax.commands;

import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.commands.ApiHandler;
import com.google.gson.Gson;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class Deaths2b2t extends Command {
    private static final String API_ENDPOINT = "/deaths?playerName=";
    private static final String API_TOP = "/deaths/top/month";

    public Deaths2b2t() {
        super("deaths2b2t", "View death history or most deaths on 2b2t.", new String[]{"deaths"});
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(literal("top").executes(ctx -> {
            this.executeTop();
            return 1;
        }));
        builder.then(
            ((RequiredArgumentBuilder)argument("player", StringArgumentType.word())
                    .suggests(
                        (ctx, suggestionsBuilder) -> mc.getConnection() != null
                            ? net.minecraft.commands.SharedSuggestionProvider.suggest(mc.getConnection().getOnlinePlayers().stream().map(entry -> entry.getProfile().name()), suggestionsBuilder)
                            : suggestionsBuilder.buildFuture()
                    )
                    .executes(ctx -> {
                        this.executeDeaths((String)ctx.getArgument("player", String.class), 0);
                        return 1;
                    }))
                .then(argument("page", IntegerArgumentType.integer(1)).executes(ctx -> {
                    this.executeDeaths((String)ctx.getArgument("player", String.class), (Integer)ctx.getArgument("page", Integer.class) - 1);
                    return 1;
                }))
        );
        builder.executes(ctx -> {
            ApiHandler.sendResponse(Lang.tr("\u00a74Usage: \u00a7c/deaths <player> [page] \u00a78or \u00a7c/deaths top"));
            return 1;
        });
    }

    private void executeTop() {
        MeteorExecutor.execute(() -> {
            String response = new ApiHandler().fetchResponse("https://api.2b2t.vc/deaths/top/month");
            if (response != null) {
                try {
                    Gson gson = new Gson();
                    Deaths2b2t.TopResponse resp = (Deaths2b2t.TopResponse)gson.fromJson(response, Deaths2b2t.TopResponse.class);
                    if (resp == null || resp.players == null || resp.players.isEmpty()) {
                        ApiHandler.sendResponse(Lang.tr("\u00a77No death data available"));
                        return;
                    }

                    StringBuilder sb = new StringBuilder();
                    sb.append(Lang.tr("\u00a74Most Deaths \u00a78(Monthly)")).append("\n");
                    int rank = 1;

                    for (Deaths2b2t.TopEntry e : resp.players) {
                        if (rank > 5) {
                            break;
                        }

                        String c = rank == 1 ? "\u00a76" : (rank == 2 ? "\u00a7f" : (rank == 3 ? "\u00a7c" : "\u00a77"));
                        sb.append(c).append(rank).append(". \u00a7f").append(e.playerName).append(" \u00a7c").append(e.count);
                        if (rank < 5) {
                            sb.append(" \u00a78| ");
                        }

                        rank++;
                    }

                    ApiHandler.sendResponse(sb.toString());
                } catch (Exception var8) {
                    ApiHandler.sendErrorResponse();
                    LogUtil.error("Parse error: " + var8.getMessage(), "Deaths2b2t");
                }
            }
        });
    }

    private void executeDeaths(String playerName, int page) {
        MeteorExecutor.execute(() -> {
            String response = new ApiHandler().fetchResponse("https://api.2b2t.vc/deaths?playerName=" + playerName.trim() + "&pageSize=5&page=" + (page + 1));
            if (response != null) {
                if (response.equals("204 Undocumented")) {
                    ApiHandler.sendNotFoundResponse(playerName);
                } else {
                    try {
                        Gson gson = new Gson();
                        Deaths2b2t.DeathsResponse resp = (Deaths2b2t.DeathsResponse)gson.fromJson(response, Deaths2b2t.DeathsResponse.class);
                        if (resp == null || resp.deaths == null || resp.deaths.isEmpty()) {
                            ApiHandler.sendResponse(Lang.f("\u00a7c%s \u00a77has no deaths", playerName) + (page > 0 ? Lang.f(" on page %s", page + 1) : ""));
                            return;
                        }

                        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.US);
                        StringBuilder sb = new StringBuilder();
                        sb.append(Lang.f("\u00a7c%s\u00a77's Deaths \u00a78(Page %s/%s)", playerName, page + 1, resp.pageCount)).append("\n");

                        for (Deaths2b2t.DeathEntry d : resp.deaths) {
                            String time = this.formatTime(d.time, fmt);
                            String displayMessage;
                            if (d.message != null && !d.message.isEmpty()) {
                                displayMessage = d.message;
                            } else {
                                String victim = d.victimName != null && !d.victimName.isEmpty() ? d.victimName : playerName;
                                String killer = d.killerName != null && !d.killerName.isEmpty() ? d.killerName : Lang.tr("Unknown");
                                displayMessage = Lang.f("%s killed by %s", victim, killer);
                            }

                            sb.append("\u00a78[").append(time).append("] \u00a7f").append(displayMessage).append(" \u00a78| ");
                        }

                        String result = sb.toString();
                        if (result.endsWith(" \u00a78| ")) {
                            result = result.substring(0, result.length() - 5);
                        }

                        if (page < resp.pageCount - 1) {
                            result = result + "\n" + Lang.f("\u00a77Next: \u00a7f%s", "/deaths " + playerName + " " + (page + 2));
                        }

                        ApiHandler.sendResponse(result, playerName);
                    } catch (Exception var14) {
                        ApiHandler.sendErrorResponse();
                        LogUtil.error("Parse error: " + var14.getMessage(), "Deaths2b2t");
                    }
                }
            }
        });
    }

    private String formatTime(String iso, DateTimeFormatter fmt) {
        if (iso == null) {
            return "??:??";
        } else {
            try {
                return Instant.parse(iso).atZone(ZoneId.systemDefault()).format(fmt);
            } catch (Exception var4) {
                return "??:??";
            }
        }
    }

    private record DeathEntry(String victimName, String killerName, String message, String time) {
    }

    private record DeathsResponse(List<Deaths2b2t.DeathEntry> deaths, int total, int pageCount) {
    }

    private record TopEntry(String playerName, String uuid, int count) {
    }

    private record TopResponse(List<Deaths2b2t.TopEntry> players) {
    }
}
