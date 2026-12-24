package bep.hax.commands;

import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.commands.ApiHandler;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class FirstSeen2b2t extends Command {
    private static final String API_ENDPOINT = "/seen?playerName=";

    public FirstSeen2b2t() {
        super("firstseen2b2t", "Check when a player was first seen on 2b2t.", new String[]{"fs", "firstseen"});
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
                    this.executeFirstSeen(ctx.getArgument("player", String.class));
                    return 1;
                })
        );
        builder.executes(ctx -> {
            ApiHandler.sendResponse(Lang.tr("\u00a79Usage: \u00a7b/firstseen <player>"));
            return 1;
        });
    }

    private void executeFirstSeen(String playerName) {
        MeteorExecutor.execute(() -> {
            String response = new ApiHandler().fetchResponse(ApiHandler.API_2B2T_URL + API_ENDPOINT + playerName.trim());
            if (response != null) {
                if (!response.equals("204 Undocumented") && !response.contains("\"firstSeen\":null")) {
                    try {
                        JsonElement json = JsonParser.parseString(response);
                        if (!json.getAsJsonObject().has("firstSeen") || json.getAsJsonObject().get("firstSeen").isJsonNull()) {
                            ApiHandler.sendResponse(Lang.f("\u00a79%s \u00a77has never joined 2b2t", playerName));
                            return;
                        }

                        String firstSeen = json.getAsJsonObject().get("firstSeen").getAsString();
                        Instant instant = Instant.parse(firstSeen);
                        ZonedDateTime zonedTime = instant.atZone(ZoneId.systemDefault());
                        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);
                        String dateStr = zonedTime.format(fmt);
                        String timeAgo = this.formatTimeAgo(instant);
                        ApiHandler.sendResponse(Lang.f("\u00a79%s \u00a77first joined \u00a7b%s \u00a78(%s ago)", playerName, dateStr, timeAgo), playerName);
                    } catch (Exception parseError) {
                        ApiHandler.sendErrorResponse();
                        LogUtil.error("Parse error: " + parseError.getMessage(), "FirstSeen2b2t");
                    }
                } else {
                    ApiHandler.sendResponse(Lang.f("\u00a79%s \u00a77has never joined 2b2t", playerName));
                }
            }
        });
    }

    private String formatTimeAgo(Instant instant) {
        Period age = Period.between(instant.atZone(ZoneOffset.UTC).toLocalDate(), LocalDate.now(ZoneOffset.UTC));
        long years = age.getYears();
        long months = age.getMonths();
        long remainingDays = age.getDays();
        if (years > 0L) {
            return years + "y " + months + "mo";
        } else if (months > 0L) {
            return months + "mo " + remainingDays + "d";
        } else {
            return remainingDays > 0L ? remainingDays + "d" : Lang.tr("today");
        }
    }
}
