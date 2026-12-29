package io.github.xreatlabz.revprac.adapters.paper.commands;

import io.github.xreatlabz.revprac.adapters.paper.chat.Chat;
import io.github.xreatlabz.revprac.adapters.paper.chat.RecordChat;
import io.github.xreatlabz.revprac.application.players.PlayerDirectoryEntry;
import io.github.xreatlabz.revprac.application.players.PlayerDirectoryService;
import io.github.xreatlabz.revprac.application.players.PlayerKitSummaryView;
import io.github.xreatlabz.revprac.application.players.PlayerMatchHistoryPage;
import io.github.xreatlabz.revprac.application.players.PlayerRecordBundle;
import io.github.xreatlabz.revprac.application.players.PlayerRecordQueryService;
import io.github.xreatlabz.revprac.application.players.PlayerRecordTransferService;
import io.github.xreatlabz.revprac.domain.kits.KitId;
import java.util.Locale;
import java.util.Objects;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

public final class RevPracRecordsCommand implements CommandExecutor {

    public static final String RECORDS_PERMISSION = "revprac.records";
    public static final String RECORDS_LOOKUP_PERMISSION = "revprac.records.lookup";
    public static final String RECORDS_TRANSFER_PERMISSION = "revprac.records.transfer";
    private static final int PAGE_SIZE = Math.min(5, PlayerRecordQueryService.MAX_PAGE_SIZE);

    private final PlayerDirectoryService playerDirectoryService;
    private final PlayerRecordQueryService playerRecordQueryService;
    private final PlayerRecordTransferService playerRecordTransferService;

    public RevPracRecordsCommand(
            PlayerDirectoryService playerDirectoryService,
            PlayerRecordQueryService playerRecordQueryService,
            PlayerRecordTransferService playerRecordTransferService) {
        this.playerDirectoryService = Objects.requireNonNull(playerDirectoryService, "playerDirectoryService");
        this.playerRecordQueryService = Objects.requireNonNull(playerRecordQueryService, "playerRecordQueryService");
        this.playerRecordTransferService = Objects.requireNonNull(playerRecordTransferService, "playerRecordTransferService");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(args, "args");

        if (!sender.hasPermission(RECORDS_PERMISSION)) {
            Chat.send(sender, "error.permission");
            return true;
        }

        try {
            if (args.length == 0) {
                return sendUsage(sender);
            }

            return switch (args[0].toLowerCase(Locale.ROOT)) {
                case "summary" -> handleSummary(sender, args);
                case "history" -> handleHistory(sender, args);
                case "export" -> handleExport(sender, args);
                case "import" -> handleImport(sender, args);
                default -> sendUsage(sender);
            };
        } catch (IllegalArgumentException | IllegalStateException exception) {
            Chat.error(sender, exception.getMessage());
            return true;
        }
    }

    private boolean handleSummary(CommandSender sender, String[] args) {
        requirePermission(sender, RECORDS_LOOKUP_PERMISSION);
        if (args.length != 3) {
            return sendUsage(sender);
        }

        PlayerDirectoryEntry entry = playerDirectoryService.resolve(args[1]);
        PlayerKitSummaryView summary =
                playerRecordQueryService.summary(entry.playerId(), parseKitId(args[2]));
        RecordChat.summary(sender, summary, entry);
        return true;
    }

    private boolean handleHistory(CommandSender sender, String[] args) {
        requirePermission(sender, RECORDS_LOOKUP_PERMISSION);
        if (args.length < 2 || args.length > 3) {
            return sendUsage(sender);
        }

        PlayerDirectoryEntry entry = playerDirectoryService.resolve(args[1]);
        int page = args.length == 3 ? parsePositivePage(args[2]) : 1;
        PlayerMatchHistoryPage history = playerRecordQueryService.recentHistory(entry.playerId(), page, PAGE_SIZE);
        RecordChat.history(sender, history, entry);
        return true;
    }

    private boolean handleExport(CommandSender sender, String[] args) {
        requirePermission(sender, RECORDS_TRANSFER_PERMISSION);
        if (args.length != 2) {
            return sendUsage(sender);
        }

        PlayerDirectoryEntry entry = playerDirectoryService.resolve(args[1]);
        String relativePath = playerRecordTransferService.export(entry.playerId());
        RecordChat.transfer(sender, "records.exported", entry, relativePath);
        return true;
    }

    private boolean handleImport(CommandSender sender, String[] args) {
        requirePermission(sender, RECORDS_TRANSFER_PERMISSION);
        if (args.length != 2) {
            return sendUsage(sender);
        }

        PlayerRecordBundle bundle = playerRecordTransferService.importFromFile(args[1]);
        PlayerDirectoryEntry entry = new PlayerDirectoryEntry(
                bundle.profile().playerId(),
                bundle.profile().lastKnownName().orElse(bundle.profile().playerId().value().toString()));
        RecordChat.transfer(sender, "records.imported", entry, "imports/player-records/" + args[1]);
        return true;
    }

    private static void requirePermission(CommandSender sender, String permission) {
        if (!sender.hasPermission(permission)) {
            throw new IllegalArgumentException("You do not have permission to use this command.");
        }
    }

    private static boolean sendUsage(CommandSender sender) {
        Chat.usage(sender, "/records summary <player> <kit>", "/records history <player> [page]",
                "/records export <player>", "/records import <file>");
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
