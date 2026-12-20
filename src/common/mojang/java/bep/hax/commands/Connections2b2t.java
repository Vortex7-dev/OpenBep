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

public class Connections2b2t extends Command {
    private static final String API_ENDPOINT = "/connections?playerName=";

    public Connections2b2t() {
        super("connections2b2t", "View join/leave history for a 2b2t player.", new String[]{"connections", "conn"});
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(
            ((RequiredArgumentBuilder)argument("player", StringArgumentType.word())
                    .suggests(
                        (ctx, suggestionsBuilder) -> mc.getConnection() != null
                            ? net.minecraft.commands.SharedSuggestionProvider.suggest(mc.getConnection().getOnlinePlayers().stream().map(entry -> entry.getProfile().name()), suggestionsBuilder)
                            : suggestionsBuilder.buildFuture()
                    )
                    .executes(ctx -> {
                        this.executeConnections((String)ctx.getArgument("player", String.class), 0);
                        return 1;
                    }))
                .then(argument("page", IntegerArgumentType.integer(1)).executes(ctx -> {
                    this.executeConnections((String)ctx.getArgument("player", String.class), (Integer)ctx.getArgument("page", Integer.class) - 1);
                    return 1;
                }))
        );
        builder.executes(ctx -> {
            ApiHandler.sendResponse(Lang.tr("\u00a7dUsage: \u00a75/connections <player> [page]"));
            return 1;
        });
    }

    private void executeConnections(String playerName, int page) {
        MeteorExecutor.execute(
            () -> {
                String response = new ApiHandler()
                    .fetchResponse("https://api.2b2t.vc/connections?playerName=" + playerName.trim() + "&pageSize=8&page=" + (page + 1));
                if (response != null) {
                    if (response.equals("204 Undocumented")) {
                        ApiHandler.sendNotFoundResponse(playerName);
                    } else {
                        try {
                            Gson gson = new Gson();
                            Connections2b2t.ConnectionsResponse resp = (Connections2b2t.ConnectionsResponse)gson.fromJson(
                                response, Connections2b2t.ConnectionsResponse.class
                            );
                            if (resp == null || resp.connections == null || resp.connections.isEmpty()) {
                                ApiHandler.sendResponse(
                                    Lang.f("\u00a7d%s \u00a77has no connections", playerName) + (page > 0 ? Lang.f(" on page %s", page + 1) : "")
                                );
                                return;
                            }

                            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.US);
                            StringBuilder sb = new StringBuilder();
                            sb.append(Lang.f("\u00a7d%s\u00a77's Activity \u00a78(Page %s/%s)", playerName, page + 1, resp.pageCount)).append("\n");

                            for (Connections2b2t.ConnEntry c : resp.connections) {
                                String time = this.formatTime(c.time, fmt);
                                boolean isJoin = c.connection != null && c.connection.equalsIgnoreCase("JOIN");
                                String action = isJoin ? Lang.tr("\u00a7aJoin") : Lang.tr("\u00a7cLeft");
                                sb.append("\u00a78[").append(time).append("] ").append(action).append(" \u00a78| ");
                            }

                            String result = sb.toString();
                            if (result.endsWith(" \u00a78| ")) {
                                result = result.substring(0, result.length() - 5);
                            }

                            if (page < resp.pageCount - 1) {
                                result = result + "\n" + Lang.f("\u00a78More: %s", "/conn " + playerName + " " + (page + 2));
                            }

                            ApiHandler.sendResponse(result, playerName);
                        } catch (Exception var13) {
                            ApiHandler.sendErrorResponse();
                            LogUtil.error("Parse error: " + var13.getMessage(), "Connections2b2t");
                        }
                    }
                }
            }
        );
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

    private record ConnEntry(String time, String connection) {
    }

    private record ConnectionsResponse(List<Connections2b2t.ConnEntry> connections, int total, int pageCount) {
    }
}
