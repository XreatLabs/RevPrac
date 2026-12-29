package io.github.xreatlabz.revprac.adapters.paper.commands;

import io.github.xreatlabz.revprac.adapters.paper.chat.Chat;
import io.github.xreatlabz.revprac.adapters.paper.chat.RecordChat;
import io.github.xreatlabz.revprac.application.players.PlayerKitSummaryView;
import io.github.xreatlabz.revprac.application.players.PlayerMatchHistoryPage;
import io.github.xreatlabz.revprac.application.players.PlayerRecordQueryService;
import io.github.xreatlabz.revprac.domain.kits.KitId;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import java.util.Locale;
import java.util.Objects;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class RevPracStatsCommand implements CommandExecutor {

    static final String STATS_PERMISSION = "revprac.stats";
    private static final int PAGE_SIZE = Math.min(5, PlayerRecordQueryService.MAX_PAGE_SIZE);

    private final PlayerRecordQueryService playerRecordQueryService;

    public RevPracStatsCommand(PlayerRecordQueryService playerRecordQueryService) {
        this.playerRecordQueryService = Objects.requireNonNull(playerRecordQueryService, "playerRecordQueryService");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(args, "args");

        if (!(sender instanceof Player player)) {
            Chat.error(sender, "Only players can use /stats.");
            return true;
        }
        if (!player.hasPermission(STATS_PERMISSION)) {
            Chat.send(player, "error.permission");
            return true;
        }

        try {
            if (args.length == 0) {
                return sendUsage(player);
            }

            return switch (args[0].toLowerCase(Locale.ROOT)) {
                case "summary" -> handleSummary(player, args);
                case "history" -> handleHistory(player, args);
                default -> sendUsage(player);
            };
        } catch (IllegalArgumentException | IllegalStateException exception) {
            Chat.error(player, exception.getMessage());
            return true;
        }
    }

    private boolean handleSummary(Player player, String[] args) {
        if (args.length != 2) {
            return sendUsage(player);
        }

        PlayerKitSummaryView summary =
                playerRecordQueryService.summary(new PlayerId(player.getUniqueId()), parseKitId(args[1]));
        RecordChat.summary(player, summary, null);
        return true;
    }

    private boolean handleHistory(Player player, String[] args) {
        if (args.length > 2) {
            return sendUsage(player);
        }

        int page = args.length == 2 ? parsePositivePage(args[1]) : 1;
        PlayerMatchHistoryPage history =
                playerRecordQueryService.recentHistory(new PlayerId(player.getUniqueId()), page, PAGE_SIZE);
        RecordChat.history(player, history, null);
        return true;
    }

    private boolean sendUsage(Player player) {
        Chat.usage(player, "/stats summary <kit>", "/stats history [page]");
        return true;
    }

    private static KitId parseKitId(String value) {
        try {
            return new KitId(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("unknown kit: " + value);
        }
    }

    private static int parsePositivePage(String value) {
        final int page;
        try {
            page = Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Choose a page from 1 to " + PlayerRecordQueryService.MAX_HISTORY_PAGE + ".");
        }
        if (page < 1 || page > PlayerRecordQueryService.MAX_HISTORY_PAGE) {
            throw new IllegalArgumentException("Choose a page from 1 to " + PlayerRecordQueryService.MAX_HISTORY_PAGE + ".");
        }
        return page;
    }
}
