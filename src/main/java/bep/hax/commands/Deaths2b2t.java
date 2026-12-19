package bep.hax.commands;

import bep.hax.util.Lang;
import java.util.List;

public class Deaths2b2t extends History2b2tCommand<Deaths2b2t.DeathEntry> {
    public Deaths2b2t() {
        super("deaths2b2t", "View death history or most deaths on 2b2t.", new String[]{"deaths"});
    }

    @Override
    protected String endpoint() {
        return "/deaths";
    }

    @Override
    protected String nextCommand() {
        return "/deaths";
    }

    @Override
    protected String usage() {
        return Lang.tr("\u00a74Usage: \u00a7c/deaths <player> [page] \u00a78or \u00a7c/deaths top");
    }

    @Override
    protected String topTitle() {
        return Lang.tr("\u00a74Most Deaths \u00a78(Monthly)");
    }

    @Override
    protected String noTopData() {
        return Lang.tr("\u00a77No death data available");
    }

    @Override
    protected String historyTitle(String playerName, int page, int pageCount) {
        return Lang.f("\u00a7c%s\u00a77's Deaths \u00a78(Page %s/%s)", playerName, page + 1, pageCount);
    }

    @Override
    protected String noHistory(String playerName, int page) {
        return Lang.f("\u00a7c%s \u00a77has no deaths", playerName) + (page > 0 ? Lang.f(" on page %s", page + 1) : "");
    }

    @Override
    protected String formatEntry(DeathEntry d, String playerName) {
        if (d.message != null && !d.message.isEmpty()) {
            return d.message;
        }

        String victim = d.victimName != null && !d.victimName.isEmpty() ? d.victimName : playerName;
        String killer = d.killerName != null && !d.killerName.isEmpty() ? d.killerName : Lang.tr("Unknown");
        return Lang.f("%s killed by %s", victim, killer);
    }

    @Override
    protected Class<? extends HistoryResponse<DeathEntry>> historyType() {
        return DeathsResponse.class;
    }

    public record DeathEntry(String victimName, String killerName, String message, String time) implements Entry {
    }

    public record DeathsResponse(List<DeathEntry> deaths, int total, int pageCount) implements HistoryResponse<DeathEntry> {
        @Override
        public List<DeathEntry> entries() {
            return this.deaths;
        }
    }
}
