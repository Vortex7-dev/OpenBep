package bep.hax.commands;

import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.commands.ApiHandler;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class LastSeen2b2t extends Command {
    private static final String API_ENDPOINT = "/seen?playerName=";

    public LastSeen2b2t() {
        super("lastseen2b2t", "Check when a player was last seen on 2b2t.", new String[]{"ls", "seen", "lastseen"});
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
                    this.executeLastSeen(ctx.getArgument("player", String.class));
                    return 1;
                })
        );
        builder.executes(ctx -> {
            ApiHandler.sendResponse(Lang.tr("\u00a73Usage: \u00a7b/lastseen <player>"));
            return 1;
        });
    }

    private void executeLastSeen(String playerName) {
        MeteorExecutor.execute(() -> {
            String response = new ApiHandler().fetchResponse(ApiHandler.API_2B2T_URL + API_ENDPOINT + playerName.trim());
            if (response != null) {
                if (!response.equals("204 Undocumented") && !response.contains("\"lastSeen\":null")) {
                    try {
                        JsonElement json = JsonParser.parseString(response);
                        if (!json.getAsJsonObject().has("lastSeen") || json.getAsJsonObject().get("lastSeen").isJsonNull()) {
                            ApiHandler.sendResponse(Lang.f("\u00a73%s \u00a77has never been seen on 2b2t", playerName));
                            return;
                        }

                        String lastSeen = json.getAsJsonObject().get("lastSeen").getAsString();
                        Instant instant = Instant.parse(lastSeen);
                        ZonedDateTime zonedTime = instant.atZone(ZoneId.systemDefault());
                        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);
                        String dateStr = zonedTime.format(fmt);
                        String timeAgo = this.formatTimeAgo(instant);
                        ApiHandler.sendResponse(Lang.f("\u00a73%s \u00a77last seen \u00a7b%s \u00a78(%s ago)", playerName, dateStr, timeAgo), playerName);
                    } catch (Exception parseError) {
                        ApiHandler.sendErrorResponse();
                        LogUtil.error("Parse error: " + parseError.getMessage(), "LastSeen2b2t");
                    }
                } else {
                    ApiHandler.sendResponse(Lang.f("\u00a73%s \u00a77has never been seen on 2b2t", playerName));
                }
            }
        });
    }

    private String formatTimeAgo(Instant instant) {
        long totalMinutes = ChronoUnit.MINUTES.between(instant, Instant.now());
        if (totalMinutes < 1L) {
            return Lang.tr("now");
        } else if (totalMinutes < 60L) {
            return totalMinutes + "m";
        } else {
            long hours = totalMinutes / 60L;
            if (hours < 24L) {
                return hours + "h";
            } else {
                long days = hours / 24L;
                if (days < 30L) {
                    return days + "d";
                } else {
                    long months = days / 30L;
                    if (months < 12L) {
                        return months + "mo";
                    } else {
                        long years = months / 12L;
                        return years + "y " + months % 12L + "mo";
                    }
                }
            }
        }
    }
}
