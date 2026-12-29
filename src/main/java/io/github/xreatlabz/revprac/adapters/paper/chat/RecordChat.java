package io.github.xreatlabz.revprac.adapters.paper.chat;

import io.github.xreatlabz.revprac.application.players.PlayerDirectoryEntry;
import io.github.xreatlabz.revprac.application.players.PlayerKitSummaryView;
import io.github.xreatlabz.revprac.application.players.PlayerMatchHistoryLineItem;
import io.github.xreatlabz.revprac.application.players.PlayerMatchHistoryPage;
import io.github.xreatlabz.revprac.application.players.PlayerRecordQueryService;
import io.github.xreatlabz.revprac.domain.matches.MatchEndReason;
import io.github.xreatlabz.revprac.domain.matches.MatchOrigin;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class RecordChat {
    private RecordChat() {}

    public static Component mode(MatchOrigin origin) {
        return Chat.message("mode." + origin.name().toLowerCase(Locale.ROOT));
    }

    public static Component reason(MatchEndReason reason) {
        return Chat.message("reason." + reason.name().toLowerCase(Locale.ROOT));
    }

    private static Component identity(CommandSender sender, PlayerDirectoryEntry entry) {
        String name = sender instanceof Player ? entry.displayName() : entry.displayLabel();
        return Chat.message("records.identity", Map.of("name", name))
                .hoverEvent(Chat.message("records.identity-hover", Map.of("label", entry.displayLabel())));
    }

    private static Component subject(CommandSender sender, PlayerDirectoryEntry entry) {
        return entry == null ? Component.empty() : Chat.message("records.player", Map.of("name", identity(sender, entry)));
    }

    public static void transfer(CommandSender sender, String key, PlayerDirectoryEntry entry, String path) {
        Chat.send(sender, key, Map.of("player", identity(sender, entry), "path", path));
    }

    public static void summary(CommandSender sender, PlayerKitSummaryView stats, PlayerDirectoryEntry entry) {
        Component kit = Chat.message("records.kit", Map.of("name", stats.displayName()))
                .hoverEvent(Chat.message("records.kit-hover", Map.of("id", stats.kitId().value())));
        Component rating = stats.rating().map(value -> Chat.message("records.rating", Map.of("rating", value.rating())))
                .orElse(Component.empty());
        Chat.send(sender, "records.stats", Map.of("player", subject(sender, entry), "kit", kit, "rating", rating,
                "played", stats.matchesPlayed(), "wins", stats.wins(), "losses", stats.losses()));
    }

    public static void history(CommandSender sender, PlayerMatchHistoryPage history, PlayerDirectoryEntry entry) {
        Component result = Chat.message("records.history", Map.of("player", subject(sender, entry)));
        if (history.items().isEmpty()) {
            result = result.append(Chat.message(history.page() == 1 ? "records.empty" : "records.end"));
        }
        for (PlayerMatchHistoryLineItem item : history.items()) {
            Component outcome = Chat.message(item.won().map(win -> win ? "records.win" : "records.loss").orElse("records.draw"));
            Component details = Chat.message("records.details", Map.of(
                    "time", Chat.time(item.completedAt()), "reason", reason(item.endReason())));
            Component line = Chat.message("records.entry", Map.of("result", outcome, "opponent", item.opponentName(),
                    "kit", item.kitId().value(), "mode", mode(item.origin())));
            result = result.append(sender instanceof Player ? line.hoverEvent(details)
                    : Chat.message("records.console-entry", Map.of("entry", line, "details", details)));
        }
        String command = entry == null ? "/stats history " : "/records history " + entry.playerId().value() + " ";
        if (!history.items().isEmpty() || history.page() > 1) {
            result = result.append(Chat.message("records.page", Map.of("page", history.page())));
            if (history.page() > 1) {
                result = result.append(navigation("previous", command + (history.page() - 1)));
            }
            if (history.hasNextPage() && history.page() < PlayerRecordQueryService.MAX_HISTORY_PAGE) {
                result = result.append(navigation("next", command + (history.page() + 1)));
            }
        }
        Chat.send(sender, result);
    }

    private static Component navigation(String key, String command) {
        return Chat.message("records.navigation", Map.of("button", Chat.action(key, command)));
    }
}
