package bep.hax.commands;

import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.commands.ApiHandler;
import com.google.gson.Gson;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class Chats2b2t extends Command {
    private static final String API_ENDPOINT = "/chats?playerName=";
    private static final String API_SEARCH = "/chats?word=";

    public Chats2b2t() {
        super("chats2b2t", "View chat history for a player on 2b2t.", new String[]{"chats", "chatlog"});
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(literal("search").then(((RequiredArgumentBuilder)argument("word", StringArgumentType.word()).executes(ctx -> {
            this.executeSearch((String)ctx.getArgument("word", String.class), 0);
            return 1;
        })).then(argument("page", IntegerArgumentType.integer(1)).executes(ctx -> {
            this.executeSearch((String)ctx.getArgument("word", String.class), (Integer)ctx.getArgument("page", Integer.class) - 1);
            return 1;
        }))));
        builder.then(
            ((RequiredArgumentBuilder)argument("player", StringArgumentType.word())
                    .suggests(
                        (ctx, suggestionsBuilder) -> mc.getConnection() != null
                            ? net.minecraft.commands.SharedSuggestionProvider.suggest(mc.getConnection().getOnlinePlayers().stream().map(entry -> entry.getProfile().name()), suggestionsBuilder)
                            : suggestionsBuilder.buildFuture()
                    )
                    .executes(ctx -> {
                        this.executePlayerChats((String)ctx.getArgument("player", String.class), 0);
                        return 1;
                    }))
                .then(argument("page", IntegerArgumentType.integer(1)).executes(ctx -> {
                    this.executePlayerChats((String)ctx.getArgument("player", String.class), (Integer)ctx.getArgument("page", Integer.class) - 1);
                    return 1;
                }))
        );
        builder.executes(ctx -> {
            ApiHandler.sendResponse(Lang.tr("\u00a77Usage: \u00a7f/chats <player> [page] \u00a78or \u00a7f/chats search <word> [page]"));
            return 1;
        });
    }

    private void executePlayerChats(String playerName, int page) {
        MeteorExecutor.execute(() -> {
            String response = new ApiHandler().fetchResponse("https://api.2b2t.vc/chats?playerName=" + playerName.trim() + "&pageSize=5&page=" + (page + 1));
            if (response != null) {
                if (response.equals("204 Undocumented")) {
                    ApiHandler.sendNotFoundResponse(playerName);
                } else {
                    try {
                        Gson gson = new Gson();
                        Chats2b2t.ChatsResponse resp = (Chats2b2t.ChatsResponse)gson.fromJson(response, Chats2b2t.ChatsResponse.class);
                        if (resp == null || resp.chats == null || resp.chats.isEmpty()) {
                            ApiHandler.sendResponse(Lang.f("\u00a7f%s \u00a77has no messages", playerName) + (page > 0 ? Lang.f(" on page %s", page + 1) : ""));
                            return;
                        }

                        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.US);
                        StringBuilder sb = new StringBuilder();
                        sb.append(Lang.f("\u00a7fMessages by \u00a77%s \u00a78(Page %s/%s)", playerName, page + 1, resp.pageCount)).append("\n");

                        for (Chats2b2t.ChatEntry c : resp.chats) {
                            String time = this.formatTime(c.time, fmt);
                            String msg = c.chat != null ? c.chat : "";
                            if (msg.length() > 40) {
                                msg = msg.substring(0, 37) + "...";
                            }

                            sb.append("\u00a78[").append(time).append("] \u00a7f").append(msg).append(" \u00a78| ");
                        }

                        String result = sb.toString();
                        if (result.endsWith(" \u00a78| ")) {
                            result = result.substring(0, result.length() - 5);
                        }

                        if (page < resp.pageCount - 1) {
                            result = result + "\n" + Lang.f("\u00a78More: %s", "/chats " + playerName + " " + (page + 2));
                        }

                        ApiHandler.sendResponse(result, playerName);
                    } catch (Exception var12) {
                        ApiHandler.sendErrorResponse();
                        LogUtil.error("Parse error: " + var12.getMessage(), "Chats2b2t");
                    }
                }
            }
        });
    }

    private void executeSearch(String word, int page) {
        MeteorExecutor.execute(
            () -> {
                String encoded = URLEncoder.encode(word, StandardCharsets.UTF_8);
                String response = new ApiHandler().fetchResponse("https://api.2b2t.vc/chats?word=" + encoded + "&pageSize=5&page=" + (page + 1));
                if (response != null) {
                    if (response.equals("204 Undocumented")) {
                        ApiHandler.sendResponse(Lang.f("\u00a77No messages with '\u00a7f%s\u00a77'", word));
                    } else {
                        try {
                            Gson gson = new Gson();
                            Chats2b2t.ChatsResponse resp = (Chats2b2t.ChatsResponse)gson.fromJson(response, Chats2b2t.ChatsResponse.class);
                            if (resp == null || resp.chats == null || resp.chats.isEmpty()) {
                                ApiHandler.sendResponse(
                                    Lang.f("\u00a77No messages with '\u00a7f%s\u00a77'", word) + (page > 0 ? Lang.f(" on page %s", page + 1) : "")
                                );
                                return;
                            }

                            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.US);
                            StringBuilder sb = new StringBuilder();
                            sb.append(Lang.f("\u00a77Search: '\u00a7f%s\u00a77' \u00a78(Page %s/%s)", word, page + 1, resp.pageCount)).append("\n");

                            for (Chats2b2t.ChatEntry c : resp.chats) {
                                String time = this.formatTime(c.time, fmt);
                                String player = c.playerName != null ? c.playerName : "?";
                                String msg = c.chat != null ? c.chat : "";
                                if (msg.length() > 30) {
                                    msg = msg.substring(0, 27) + "...";
                                }

                                sb.append("\u00a78[")
                                    .append(time)
                                    .append("] \u00a7a")
                                    .append(player)
                                    .append("\u00a77: \u00a7f")
                                    .append(msg)
                                    .append(" \u00a78| ");
                            }

                            String result = sb.toString();
                            if (result.endsWith(" \u00a78| ")) {
                                result = result.substring(0, result.length() - 5);
                            }

                            if (page < resp.pageCount - 1) {
                                result = result + "\n" + Lang.f("\u00a78More: %s", "/chats search " + word + " " + (page + 2));
                            }

                            ApiHandler.sendResponse(result);
                        } catch (Exception var14) {
                            ApiHandler.sendErrorResponse();
                            LogUtil.error("Parse error: " + var14.getMessage(), "Chats2b2t");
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

    private record ChatEntry(String playerName, String chat, String time) {
    }

    private record ChatsResponse(List<Chats2b2t.ChatEntry> chats, int total, int pageCount) {
    }
}
