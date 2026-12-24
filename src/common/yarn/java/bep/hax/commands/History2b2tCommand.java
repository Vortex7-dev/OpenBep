package bep.hax.commands;

import bep.hax.util.BepCompat;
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
import net.minecraft.command.CommandSource;

/**
 * Shared plumbing for the 2b2t history commands (deaths, kills): the same paginated
 * player history and the same monthly top list, only the endpoint and the wording differ.
 * Subclasses keep passing the English texts through {@link Lang}, so the existing
 * translation keys stay valid.
 */
abstract class History2b2tCommand<E extends History2b2tCommand.Entry> extends Command {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.US);
    private static final String API_HOST = "https://api.2b2t.vc";

    protected History2b2tCommand(String name, String description, String[] aliases) {
        super(name, description, aliases);
    }

    /** Endpoint path on the API host, without a trailing slash, e.g. {@code "/deaths"}. */
    protected abstract String endpoint();

    /** Command as typed for the "next page" hint, e.g. {@code "/deaths"}. */
    protected abstract String nextCommand();

    protected abstract String usage();

    protected abstract String topTitle();

    protected abstract String noTopData();

    protected abstract String historyTitle(String playerName, int page, int pageCount);

    protected abstract String noHistory(String playerName, int page);

    /** One history line: the sentence shown between the timestamp and the separator. */
    protected abstract String formatEntry(E entry, String playerName);

    /** Concrete record type Gson fills for the paginated history response. */
    protected abstract Class<? extends HistoryResponse<E>> historyType();

    public void build(LiteralArgumentBuilder<CommandSource> builder) {
        builder.then(literal("top").executes(ctx -> {
            this.executeTop();
            return 1;
        }));
        builder.then(
            ((RequiredArgumentBuilder)argument("player", StringArgumentType.word())
                    .suggests(
                        (ctx, suggestionsBuilder) -> mc.getNetworkHandler() != null
                            ? CommandSource.suggestMatching(mc.getNetworkHandler().getPlayerList().stream().map(entry -> BepCompat.profileName(entry.getProfile())), suggestionsBuilder)
                            : suggestionsBuilder.buildFuture()
                    )
                    .executes(ctx -> {
                        this.executeHistory(ctx.getArgument("player", String.class), 0);
                        return 1;
                    }))
                .then(argument("page", IntegerArgumentType.integer(1)).executes(ctx -> {
                    this.executeHistory(ctx.getArgument("player", String.class), ctx.getArgument("page", Integer.class) - 1);
                    return 1;
                }))
        );
        builder.executes(ctx -> {
            ApiHandler.sendResponse(this.usage());
            return 1;
        });
    }

    private void executeTop() {
        MeteorExecutor.execute(() -> {
            String response = new ApiHandler().fetchResponse(API_HOST + this.endpoint() + "/top/month");
            if (response == null) {
                return;
            }

            try {
                TopResponse resp = new Gson().fromJson(response, TopResponse.class);
                if (resp == null || resp.players == null || resp.players.isEmpty()) {
                    ApiHandler.sendResponse(this.noTopData());
                    return;
                }

                StringBuilder sb = new StringBuilder();
                sb.append(this.topTitle()).append("\n");
                int rank = 1;

                for (TopPlayer e : resp.players) {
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
            } catch (Exception ex) {
                ApiHandler.sendErrorResponse();
                LogUtil.error("Parse error: " + ex.getMessage(), this.getClass().getSimpleName());
            }
        });
    }

    private void executeHistory(String playerName, int page) {
        MeteorExecutor.execute(() -> {
            String response = new ApiHandler()
                .fetchResponse(API_HOST + this.endpoint() + "?playerName=" + playerName.trim() + "&pageSize=5&page=" + (page + 1));
            if (response == null) {
                return;
            }

            if (response.equals("204 Undocumented")) {
                ApiHandler.sendNotFoundResponse(playerName);
                return;
            }

            try {
                HistoryResponse<E> resp = new Gson().fromJson(response, this.historyType());
                if (resp == null || resp.entries() == null || resp.entries().isEmpty()) {
                    ApiHandler.sendResponse(this.noHistory(playerName, page));
                    return;
                }

                StringBuilder sb = new StringBuilder();
                sb.append(this.historyTitle(playerName, page, resp.pageCount())).append("\n");

                for (E entry : resp.entries()) {
                    String time = formatTime(entry.time());
                    sb.append("\u00a78[").append(time).append("] \u00a7f").append(this.formatEntry(entry, playerName)).append(" \u00a78| ");
                }

                String result = sb.toString();
                if (result.endsWith(" \u00a78| ")) {
                    result = result.substring(0, result.length() - 5);
                }

                if (page < resp.pageCount() - 1) {
                    result = result + "\n" + Lang.f("\u00a77Next: \u00a7f%s", this.nextCommand() + " " + playerName + " " + (page + 2));
                }

                ApiHandler.sendResponse(result, playerName);
            } catch (Exception ex) {
                ApiHandler.sendErrorResponse();
                LogUtil.error("Parse error: " + ex.getMessage(), this.getClass().getSimpleName());
            }
        });
    }

    private static String formatTime(String iso) {
        if (iso == null) {
            return "??:??";
        }

        try {
            return Instant.parse(iso).atZone(ZoneId.systemDefault()).format(TIME);
        } catch (Exception ex) {
            return "??:??";
        }
    }

    protected interface Entry {
        String message();

        String time();
    }

    protected interface HistoryResponse<E> {
        List<E> entries();

        int pageCount();
    }

    protected record TopPlayer(String playerName, String uuid, int count) {
    }

    protected record TopResponse(List<TopPlayer> players) {
    }
}
