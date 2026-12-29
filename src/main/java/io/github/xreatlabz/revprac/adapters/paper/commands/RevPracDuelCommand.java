package io.github.xreatlabz.revprac.adapters.paper.commands;

import io.github.xreatlabz.revprac.adapters.paper.chat.Chat;
import io.github.xreatlabz.revprac.application.matches.DuelRequestService;
import io.github.xreatlabz.revprac.application.matches.MatchLifecycleService;
import io.github.xreatlabz.revprac.application.matches.RematchService;
import io.github.xreatlabz.revprac.domain.arenas.ArenaId;
import io.github.xreatlabz.revprac.domain.kits.KitId;
import io.github.xreatlabz.revprac.domain.matches.DuelRequest;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class RevPracDuelCommand implements CommandExecutor {

    static final String DUEL_PERMISSION = "revprac.duel";
    private final Server server;
    private final DuelRequestService duelRequestService;
    private final RematchService rematchService;
    private final MatchLifecycleService matchLifecycleService;

    public RevPracDuelCommand(
            Server server,
            DuelRequestService duelRequestService,
            RematchService rematchService,
            MatchLifecycleService matchLifecycleService) {
        this.server = Objects.requireNonNull(server, "server");
        this.duelRequestService = Objects.requireNonNull(duelRequestService, "duelRequestService");
        this.rematchService = Objects.requireNonNull(rematchService, "rematchService");
        this.matchLifecycleService = Objects.requireNonNull(matchLifecycleService, "matchLifecycleService");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(args, "args");

        if (!(sender instanceof Player player)) {
            Chat.error(sender, "Only players can use /duel.");
            return true;
        }
        if (!player.hasPermission(DUEL_PERMISSION)) {
            Chat.send(player, "error.permission");
            return true;
        }

        try {
            if (args.length == 0) {
                Chat.usage(player, "/duel <player> <arena> <kit>", "/duel accept <player>", "/duel deny <player>",
                        "/duel cancel <player>", "/duel rematch <player>", "/duel spectate <player>",
                        "/duel leave", "/duel forfeit");
                return true;
            }

            return switch (args[0].toLowerCase(java.util.Locale.ROOT)) {
                case "request" -> handleExplicitRequest(player, args);
                case "rematch" -> handleRematch(player, args);
                case "accept" -> handleAccept(player, args);
                case "deny", "decline" -> handleDeny(player, args);
                case "cancel" -> handleCancel(player, args);
                case "spectate" -> handleSpectate(player, args);
                case "leave" -> {
                    matchLifecycleService.leaveSpectator(new PlayerId(player.getUniqueId()));
                    Chat.send(player, "duel.stopped");
                    yield true;
                }
                case "forfeit" -> handleForfeit(player, args);
                default -> handleRequest(player, args);
            };
        } catch (IllegalArgumentException | IllegalStateException exception) {
            Chat.error(player, exception.getMessage());
            return true;
        }
    }

    private boolean handleRequest(Player sender, String[] args) {
        if (args.length != 3) {
            Chat.usage(sender, "/duel <player> <arena> <kit>", "/duel request <player> <arena> <kit>");
            return true;
        }

        Player target = requireOnlinePlayer(args[0]);
        DuelRequest request = duelRequestService.request(
                new PlayerId(sender.getUniqueId()),
                new PlayerId(target.getUniqueId()),
                new ArenaId(args[1]),
                new KitId(args[2]));
        challenge(sender, target, request, false);
        return true;
    }

    private boolean handleExplicitRequest(Player sender, String[] args) {
        if (args.length != 4) {
            Chat.usage(sender, "/duel request <player> <arena> <kit>");
            return true;
        }

        return handleRequest(sender, new String[] {args[1], args[2], args[3]});
    }

    private boolean handleRematch(Player sender, String[] args) {
        if (args.length != 2) {
            Chat.usage(sender, "/duel rematch <player>");
            return true;
        }

        Player target = requireOnlinePlayer(args[1]);
        DuelRequest request = rematchService.request(new PlayerId(sender.getUniqueId()), new PlayerId(target.getUniqueId()));
        challenge(sender, target, request, true);
        return true;
    }

    private static void challenge(Player sender, Player target, DuelRequest request, boolean rematch) {
        String name = sender.getName();
        long seconds = Duration.between(request.createdAt(), request.expiresAt()).toSeconds();
        Chat.send(target, "duel.invite", Map.of(
                "title", Chat.message(rematch ? "duel.rematch" : "duel.request"),
                "player", name, "seconds", seconds, "kit", request.kitId().value(), "arena", request.arenaId().value(),
                "accept", Chat.action("accept", "/duel accept " + name),
                "decline", Chat.action("decline", "/duel deny " + name)));
        Chat.send(sender, "duel.sent", Map.of("player", target.getName(),
                "cancel", Chat.action("cancel", "/duel cancel " + target.getName())));
    }

    private boolean handleAccept(Player sender, String[] args) {
        if (args.length != 2) {
            Chat.usage(sender, "/duel accept <player>");
            return true;
        }

        Player requester = requireOnlinePlayer(args[1]);
        duelRequestService.accept(new PlayerId(requester.getUniqueId()), new PlayerId(sender.getUniqueId()));
        Chat.send(sender, "duel.accepted", Map.of("player", requester.getName()));
        return true;
    }

    private boolean handleDeny(Player sender, String[] args) {
        if (args.length != 2) {
            Chat.usage(sender, "/duel deny <player>");
            return true;
        }

        Player requester = requireOnlinePlayer(args[1]);
        duelRequestService.decline(new PlayerId(requester.getUniqueId()), new PlayerId(sender.getUniqueId()));
        Chat.send(requester, "duel.declined-by", Map.of("player", sender.getName()));
        Chat.send(sender, "duel.declined", Map.of("player", requester.getName()));
        return true;
    }

    private boolean handleCancel(Player sender, String[] args) {
        if (args.length != 2) {
            Chat.usage(sender, "/duel cancel <player>");
            return true;
        }

        Player target = requireOnlinePlayer(args[1]);
        duelRequestService.cancel(new PlayerId(sender.getUniqueId()), new PlayerId(target.getUniqueId()));
        Chat.send(target, "duel.cancelled-by", Map.of("player", sender.getName()));
        Chat.send(sender, "duel.cancelled", Map.of("player", target.getName()));
        return true;
    }

    private boolean handleSpectate(Player sender, String[] args) {
        if (args.length != 2) {
            Chat.usage(sender, "/duel spectate <player>");
            return true;
        }

        Player target = requireOnlinePlayer(args[1]);
        duelRequestService.requireAvailableToSpectate(new PlayerId(sender.getUniqueId()));
        matchLifecycleService.spectate(new PlayerId(sender.getUniqueId()), new PlayerId(target.getUniqueId()));
        Chat.send(sender, "duel.spectating", Map.of("player", target.getName(),
                "leave", Chat.action("leave", "/duel leave")));
        return true;
    }

    private boolean handleForfeit(Player sender, String[] args) {
        if (args.length != 1) {
            Chat.usage(sender, "/duel forfeit");
            return true;
        }

        matchLifecycleService.forfeit(new PlayerId(sender.getUniqueId()));
        Chat.send(sender, "duel.forfeit");
        return true;
    }

    private Player requireOnlinePlayer(String name) {
        Player player = server.getPlayerExact(name);
        if (player == null || !player.isOnline()) {
            throw new IllegalArgumentException("Player not found: " + name + ".");
        }
        return player;
    }
}
