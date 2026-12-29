package io.github.xreatlabz.revprac.adapters.paper.commands;

import io.github.xreatlabz.revprac.adapters.paper.chat.Chat;
import io.github.xreatlabz.revprac.application.kits.KitRegistryService;
import io.github.xreatlabz.revprac.application.matches.EventFightService;
import io.github.xreatlabz.revprac.application.matches.MatchMessage;
import io.github.xreatlabz.revprac.application.parties.PartyQueueService;
import io.github.xreatlabz.revprac.application.parties.PartyService;
import io.github.xreatlabz.revprac.application.queues.PlayerAvailabilityService;
import io.github.xreatlabz.revprac.application.tournaments.BracketService;
import io.github.xreatlabz.revprac.domain.kits.KitDefinition;
import io.github.xreatlabz.revprac.domain.parties.PartyId;
import io.github.xreatlabz.revprac.domain.parties.PartyStatus;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import io.github.xreatlabz.revprac.domain.tournaments.TournamentState;
import io.github.xreatlabz.revprac.ports.matches.PostMatchSummaryPort;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public final class RevPracEventCommand implements CommandExecutor, Listener {
    private final PartyService parties;
    private final PartyQueueService queue;
    private final BracketService bracket;
    private final EventFightService fights;
    private final KitRegistryService kits;
    private final PlayerAvailabilityService availability;
    private final PostMatchSummaryPort messages;
    private final Map<PlayerId, PartyId> invites = new HashMap<>();

    public RevPracEventCommand(PartyService parties, PartyQueueService queue, BracketService bracket,
            EventFightService fights, KitRegistryService kits, PlayerAvailabilityService availability,
            PostMatchSummaryPort messages) {
        this.parties = parties;
        this.queue = queue;
        this.bracket = bracket;
        this.fights = fights;
        this.kits = kits;
        this.availability = availability;
        this.messages = messages;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        try {
            if (command.getName().equals("tournament")) {
                switch (action) {
                    case "status" -> showBracket(sender, "tournament.title");
                    case "create", "start", "cancel" -> {
                        if (!sender.hasPermission("revprac.admin")) throw new IllegalStateException("Only staff can manage tournaments.");
                        if (action.equals("create")) {
                            if (args.length != 4) {
                                Chat.usage(sender, "/tournament create <name> <kit> <capacity>");
                                return true;
                            }
                            bracket.create(args[1], kit(args[2]), Integer.parseInt(args[3]));
                            showBracket(sender, "tournament.opened");
                        } else if (action.equals("start")) {
                            bracket.start();
                            Chat.send(sender, "tournament.start");
                        } else {
                            bracket.cancel();
                            Chat.send(sender, "tournament.cancelled");
                        }
                    }
                    case "join" -> {
                        bracket.join(id(requirePlayer(sender)));
                        showBracket(sender, "tournament.registered");
                    }
                    case "leave" -> {
                        if (!bracket.leave(id(requirePlayer(sender)))) throw new IllegalStateException("Not registered.");
                        Chat.send(sender, "tournament.left");
                    }
                    default -> {
                        if (sender.hasPermission("revprac.admin")) {
                            Chat.usage(sender, "/tournament create <name> <kit> <capacity>", "/tournament start",
                                    "/tournament cancel", "/tournament join", "/tournament status", "/tournament leave");
                        } else {
                            Chat.usage(sender, "/tournament join", "/tournament status", "/tournament leave");
                        }
                    }
                }
                return true;
            }
            Player player = requirePlayer(sender);
            PlayerId id = id(player);
            switch (action) {
                case "create" -> {
                    parties.createParty(id);
                    Chat.send(sender, "party.created");
                }
                case "invite" -> {
                    PartyStatus party = leader(id);
                    if (args.length != 2) {
                        Chat.usage(sender, "/party invite <player>");
                        return true;
                    }
                    Player target = player.getServer().getPlayerExact(args[1]);
                    if (target == null || parties.statusByMember(id(target)).isPresent()) {
                        throw new IllegalArgumentException("That player is offline or already in a party.");
                    }
                    invites.put(id(target), party.id());
                    Chat.send(target, "party.invite", Map.of("player", player.getName(),
                            "join", Chat.action("join", "/party join " + player.getName())));
                    Chat.send(sender, "party.invited", Map.of("player", target.getName()));
                }
                case "join" -> {
                    if (args.length != 2) {
                        Chat.usage(sender, "/party join <leader>");
                        return true;
                    }
                    Player target = player.getServer().getPlayerExact(args[1]);
                    if (target == null) throw new IllegalArgumentException("Leader offline.");
                    PartyStatus party = leader(id(target));
                    if (!party.id().equals(invites.get(id))) throw new IllegalStateException("Ask the leader for a party invite first.");
                    requireIdle(party);
                    if (availability.inEvent(id)) throw new IllegalStateException("Player is busy.");
                    parties.joinParty(party.id(), id);
                    invites.remove(id);
                    Chat.send(sender, "party.joined", Map.of("leader", target.getName()));
                    var notice = new MatchMessage.Notice("party.member-joined", Map.of("player", player.getName()));
                    party.members().forEach(member -> messages.send(member, notice));
                }
                case "leave" -> {
                    PartyStatus party = party(id);
                    queue.dequeue(party.id());
                    requireIdle(party);
                    leaveParty(id, player.getName());
                    Chat.send(sender, "party.left");
                }
                case "disband" -> {
                    PartyStatus party = leader(id);
                    queue.dequeue(party.id());
                    requireIdle(party);
                    party.members().forEach(parties::leaveParty);
                    invites.values().removeIf(party.id()::equals);
                    party.members().stream().filter(member -> !member.equals(id))
                            .forEach(member -> messages.send(member, new MatchMessage.Notice("party.closed")));
                    Chat.send(sender, "party.disbanded");
                }
                case "queue" -> {
                    if (args.length != 2) {
                        Chat.usage(sender, "/party queue <kit>");
                        return true;
                    }
                    queue.enqueue(leader(id), kit(args[1]));
                }
                case "dequeue" -> {
                    if (!queue.dequeue(leader(id).id())) throw new IllegalStateException("Party is not queued.");
                }
                case "forfeit" -> {
                    if (!fights.fighting(id) || bracket.competing(id)) {
                        throw new IllegalStateException("Not in a party fight.");
                    }
                    fights.eliminate(id);
                    Chat.send(sender, "party.forfeit");
                }
                case "status" -> {
                    PartyStatus party = party(id);
                    Chat.send(sender, "party.status", Map.of("leader", name(party.leaderId()), "count", party.memberCount(),
                            "roster", roster(sender, party.members().stream().map(this::name).toList())));
                }
                default -> Chat.usage(sender, "/party create", "/party invite <player>", "/party join <leader>",
                        "/party status", "/party queue <kit>", "/party dequeue", "/party forfeit",
                        "/party leave", "/party disband");
            }
        } catch (NumberFormatException invalid) {
            Chat.error(sender, "Capacity must be an integer.");
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            Chat.error(sender, invalid.getMessage());
        }
        return true;
    }

    private void showBracket(CommandSender sender, String title) {
        BracketService.Status status = bracket.status();
        var event = status.event();
        Component card = Chat.message("tournament.status", Map.of("title", Chat.message(title),
                "name", event.name(), "state", Chat.message("tournament." + event.state().name().toLowerCase(Locale.ROOT)),
                "kit", status.kit(), "count", event.entrantCount(), "capacity", event.maxEntrants()));
        if (!status.round().isEmpty()) {
            card = card.append(Chat.message("tournament.round", Map.of("players", roster(sender, status.round()))));
        }
        if (!status.advancing().isEmpty()) {
            card = card.append(Chat.message("tournament.advancing", Map.of("players", roster(sender, status.advancing()))));
        }
        if (status.winner().isPresent()) {
            card = card.append(Chat.message("tournament.champion", Map.of("player", status.winner().get())));
        } else if (sender instanceof Player player && event.state() == TournamentState.OPEN
                && event.entrantCount() < event.maxEntrants() && !event.entrants().contains(id(player))) {
            card = card.append(Chat.message("tournament.signup", Map.of("join", Chat.action("join", "/tournament join"))));
        }
        Chat.send(sender, card);
    }

    private static Component roster(CommandSender sender, List<String> names) {
        int limit = sender instanceof Player ? Math.min(4, names.size()) : names.size();
        Component visible = Chat.message("common.roster", Map.of("names", String.join(", ", names.subList(0, limit))));
        if (names.size() == limit) return visible;
        return visible.append(Chat.message("common.more", Map.of("count", names.size() - limit))
                .hoverEvent(Chat.message("common.roster", Map.of("names", String.join(", ", names.subList(limit, names.size()))))));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void quit(PlayerQuitEvent event) {
        PlayerId id = id(event.getPlayer());
        invites.remove(id);
        if (!bracket.leave(id)) fights.eliminate(id);
        parties.statusByMember(id).ifPresent(party -> {
            queue.dequeue(party.id());
            leaveParty(id, event.getPlayer().getName());
        });
    }

    private void leaveParty(PlayerId id, String playerName) {
        var outcome = parties.leaveParty(id);
        outcome.statusAfterLeave().ifPresent(party -> {
            var notice = outcome.promotedLeaderId()
                    .map(next -> new MatchMessage.Notice("party.promoted", Map.of("player", playerName, "leader", name(next))))
                    .orElseGet(() -> new MatchMessage.Notice("party.member-left", Map.of("player", playerName)));
            party.members().forEach(member -> messages.send(member, notice));
        });
    }

    private void requireIdle(PartyStatus party) {
        if (party.members().stream().anyMatch(availability::inEvent)) {
            throw new IllegalStateException("Party is busy.");
        }
    }

    private PartyStatus party(PlayerId id) {
        return parties.statusByMember(id).orElseThrow(() -> new IllegalStateException("No party yet. Use /party create to start one."));
    }

    private PartyStatus leader(PlayerId id) {
        PartyStatus party = party(id);
        if (!party.leaderId().equals(id)) throw new IllegalStateException("Only the party leader can do that.");
        return party;
    }

    private KitDefinition kit(String name) {
        return kits.enabledKits().stream().filter(k -> k.id().value().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown kit."));
    }

    private String name(PlayerId id) {
        return messages.playerName(id).orElseGet(() -> PlainTextComponentSerializer.plainText()
                .serialize(Chat.message("common.offline")));
    }

    private static Player requirePlayer(CommandSender sender) {
        if (sender instanceof Player player) return player;
        throw new IllegalArgumentException("Players only.");
    }

    private static PlayerId id(Player player) {
        return new PlayerId(player.getUniqueId());
    }
}
