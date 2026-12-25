package bep.hax.commands;

import bep.hax.util.Lang;
import java.util.List;

public class Kills2b2t extends History2b2tCommand<Kills2b2t.KillEntry> {
    public Kills2b2t() {
        super("kills2b2t", "View kill history or top killers on 2b2t.", new String[]{"kills"});
    }

    @Override
    protected String endpoint() {
        return "/kills";
    }

    @Override
    protected String nextCommand() {
        return "/kills";
    }

    @Override
    protected String usage() {
        return Lang.tr("\u00a74Usage: \u00a7c/kills <player> [page] \u00a78or \u00a7c/kills top");
    }

    @Override
    protected String topTitle() {
        return Lang.tr("\u00a74Top Killers \u00a78(Monthly)");
    }

    @Override
    protected String noTopData() {
        return Lang.tr("\u00a77No kill data available");
    }

    @Override
    protected String historyTitle(String playerName, int page, int pageCount) {
        return Lang.f("\u00a7c%s\u00a77's Kills \u00a78(Page %s/%s)", playerName, page + 1, pageCount);
    }

    @Override
    protected String noHistory(String playerName, int page) {
        return Lang.f("\u00a7c%s \u00a77has no kills", playerName) + (page > 0 ? Lang.f(" on page %s", page + 1) : "");
    }

    @Override
    protected String formatEntry(KillEntry k, String playerName) {
        if (k.message != null && !k.message.isEmpty()) {
            return k.message;
        }

        String killer = k.killerName != null && !k.killerName.isEmpty() ? k.killerName : playerName;
        String victim = k.victimName != null && !k.victimName.isEmpty() ? k.victimName : "?";
        return Lang.f("%s killed %s", killer, victim);
    }

    @Override
    protected Class<? extends HistoryResponse<KillEntry>> historyType() {
        return KillsResponse.class;
    }

    public record KillEntry(String killerName, String victimName, String message, String time) implements Entry {
    }

    public record KillsResponse(List<KillEntry> kills, int total, int pageCount) implements HistoryResponse<KillEntry> {
        @Override
        public List<KillEntry> entries() {
            return this.kills;
        }
    }
}
