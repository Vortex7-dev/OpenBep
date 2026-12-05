package bep.hax.commands;

import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.commands.ApiHandler;
import com.google.gson.Gson;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class SessionLimit2b2t extends Command {
    private static final String API_ENDPOINT = "/limits/session-time-limit";

    public SessionLimit2b2t() {
        super("sessionlimit2b2t", "Check non-priority session kick time on 2b2t.", new String[]{"sessionlimit", "kicktime", "limit"});
    }

    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.executes(ctx -> {
            this.executeSessionLimit();
            return 1;
        });
    }

    private void executeSessionLimit() {
        MeteorExecutor.execute(() -> {
            String response = new ApiHandler().fetchResponse("https://api.2b2t.vc/limits/session-time-limit");
            if (response != null) {
                try {
                    Gson gson = new Gson();
                    SessionLimit2b2t.LimitResponse limit = (SessionLimit2b2t.LimitResponse)gson.fromJson(response, SessionLimit2b2t.LimitResponse.class);
                    if (limit == null) {
                        ApiHandler.sendResponse(Lang.tr("\u00a77Unable to fetch session limit"));
                        return;
                    }

                    double hours = limit.sessionTimeLimit;
                    int wholeHours = (int)hours;
                    int minutes = (int)((hours - wholeHours) * 60.0);
                    String time;
                    if (wholeHours > 0 && minutes > 0) {
                        time = wholeHours + "h " + minutes + "m";
                    } else if (wholeHours > 0) {
                        time = wholeHours + "h";
                    } else if (minutes > 0) {
                        time = minutes + "m";
                    } else {
                        time = String.format("%.1f", hours) + "h";
                    }

                    ApiHandler.sendResponse(Lang.f("\u00a73Non-prio kick limit: \u00a7b%s \u00a78(players without priority get kicked)", time));
                } catch (Exception var8) {
                    ApiHandler.sendErrorResponse();
                    LogUtil.error("Parse error: " + var8.getMessage(), "SessionLimit2b2t");
                }
            }
        });
    }

    private record LimitResponse(double sessionTimeLimit) {
    }
}
