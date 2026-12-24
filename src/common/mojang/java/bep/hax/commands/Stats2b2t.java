package bep.hax.commands;

import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.commands.ApiHandler;
import bep.hax.util.commands.ApiTimeFormat;
import com.google.gson.Gson;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.text.NumberFormat;
import java.util.Locale;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class Stats2b2t extends Command {
    private static final String API_ENDPOINT = "/stats/player?playerName=";

    public Stats2b2t() {
        super("stats2b2t", "View comprehensive stats for a 2b2t player.", new String[]{"stats", "profile"});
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
                    this.executeStats(ctx.getArgument("player", String.class));
                    return 1;
                })
        );
        builder.executes(ctx -> {
            ApiHandler.sendResponse(Lang.tr("\u00a76Usage: \u00a7e/stats <player>"));
            return 1;
        });
    }

    private void executeStats(String playerName) {
        MeteorExecutor.execute(() -> {
            String response = new ApiHandler().fetchResponse(ApiHandler.API_2B2T_URL + API_ENDPOINT + playerName.trim());
            if (response != null) {
                if (response.equals("204 Undocumented")) {
                    ApiHandler.sendNotFoundResponse(playerName);
                } else {
                    try {
                        Gson gson = new Gson();
                        PlayerStats s = gson.fromJson(response, PlayerStats.class);
                        NumberFormat nf = NumberFormat.getNumberInstance(Locale.US);
                        String kd = s.deathCount > 0 ? String.format("%.2f", (double)s.killCount / s.deathCount) : Lang.tr("N/A");
                        String pt = ApiTimeFormat.formatPlaytime(s.playtimeSeconds);
                        StringBuilder sb = new StringBuilder();
                        sb.append(Lang.f("\u00a76%s\u00a7e Stats", playerName)).append("\n");
                        sb.append(Lang.f("\u00a76Joins: \u00a7e%s", nf.format(s.joinCount)));
                        sb.append(" \u00a78| ").append(Lang.f("\u00a76Kills: \u00a7e%s", nf.format(s.killCount)));
                        sb.append(" \u00a78| ").append(Lang.f("\u00a76Deaths: \u00a7e%s", nf.format(s.deathCount)));
                        sb.append(" \u00a78| ").append(Lang.f("\u00a76K/D: \u00a7e%s", kd)).append("\n");
                        sb.append(Lang.f("\u00a76Messages: \u00a7e%s", nf.format(s.chatsCount)));
                        sb.append(" \u00a78| ").append(Lang.f("\u00a76Playtime: \u00a7e%s", pt));
                        sb.append(" \u00a78| ").append(Lang.f("\u00a76Prio: \u00a7e%s", s.prio ? Lang.tr("Yes") : Lang.tr("No")));
                        ApiHandler.sendResponse(sb.toString(), playerName);
                    } catch (Exception parseError) {
                        ApiHandler.sendErrorResponse();
                        LogUtil.error("Parse error: " + parseError.getMessage(), "Stats2b2t");
                    }
                }
            }
        });
    }

    private record PlayerStats(
        int joinCount,
        int leaveCount,
        int deathCount,
        int killCount,
        String firstSeen,
        String lastSeen,
        long playtimeSeconds,
        long playtimeSecondsMonth,
        int chatsCount,
        boolean prio
    ) {
    }
}
