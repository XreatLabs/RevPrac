package io.github.xreatlabz.revprac.adapters.paper.chat;

import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;

/** Translate existing service failures at the Paper boundary. */
final class MessageErrors {
    private record Detail(String prefix, String key, String parameter) {}

    private static final List<Detail> DETAILS = List.of(
            new Detail("ranked queue is disabled for kit: ", "ranked-disabled", "kit"),
            new Detail("unknown kit: ", "unknown-kit", "kit"),
            new Detail("unknown arena: ", "unknown-arena", "arena"),
            new Detail("Arena already exists: ", "arena-exists", "arena"),
            new Detail("Arena is disabled: ", "arena-disabled", "arena"),
            new Detail("Arena is resetting: ", "arena-reset", "arena"),
            new Detail("Arena is already reserved: ", "arena-reserved", "arena"),
            new Detail("Blocked spawn in ", "blocked", "arena"),
            new Detail("Kit already exists: ", "kit-exists", "kit"),
            new Detail("Player not found: ", "player-missing", "player"),
            new Detail("Unknown player: ", "unknown-player", "player"),
            new Detail("Player name is ambiguous; use UUID: ", "ambiguous", "player"),
            new Detail("Only players can use ", "command", "command"),
            new Detail("Choose a page from 1 to ", "page", "max"),
            new Detail("Unknown season: ", "unknown-season", "season"),
            new Detail("Failed to create season ", "season-create", "season"),
            new Detail("Failed to activate season ", "season-activate", "season"),
            new Detail("Import file is invalid: ", "import", "detail"),
            new Detail("Failed to load ", "load", "file"));

    private MessageErrors() {}

    static Component describe(String reason) {
        if (reason == null || reason.isBlank()) return Chat.message("error.unknown");
        if (reason.startsWith("kit id must match") || reason.startsWith("arena id must match")) {
            return Chat.message("error.invalid-id");
        }
        if (reason.endsWith("must be contained within arena bounds") || reason.endsWith("world must match arena world")) {
            return Chat.message("error.spawn-outside");
        }
        String key = switch (reason) {
            case "You do not have permission to use this command." -> "permission";
            case "player is not queued" -> "not-queued";
            case "player is not in a match" -> "not-playing";
            case "target is not in a match" -> "no-match";
            case "only active matches can accept new spectators" -> "wait-spectate";
            case "requester and target must be different players" -> "self-duel";
            case "pending duel request not found" -> "no-request";
            case "no recent match found for rematch" -> "no-rematch";
            case "a pending duel request already exists for these players" -> "duplicate-request";
            case "player is already busy", "requester is already busy", "spectator is already busy", "Player is busy." -> "busy";
            case "target is already busy" -> "target-busy";
            case "player is already in a party" -> "in-party";
            case "tournament requires at least two entrants to start" -> "too-few";
            case "season activation requires no active queue tickets, matches, or pending duel requests" -> "season-busy";
            case "player records are temporarily unavailable" -> "stats";
            case "registry reload requires no active queue tickets, matches, or arena reservations" -> "reload-busy";
            case "Choose a capacity from 2 to 128." -> "capacity";
            case "Capacity must be an integer." -> "capacity-number";
            case "A tournament already exists." -> "existing-tournament";
            case "Ask the leader for a party invite first." -> "invite-first";
            case "Cannot edit spawns during a match." -> "spawn-busy";
            case "Choose spawn 1 or 2." -> "spawn-side";
            case "Failed to export player records." -> "export";
            case "Failed to save arenas.yml." -> "save-arenas";
            case "Failed to save kits.yml." -> "save-kits";
            case "Kit options: build ranked hunger no-regen" -> "flags";
            case "Leader offline." -> "leader-offline";
            case "Limit must be an integer from 1 to 100." -> "audit-limit";
            case "No party yet. Use /party create to start one.", "player is not in a party", "party not found" -> "no-party";
            case "No tournament is open right now.", "tournament not found" -> "no-tournament";
            case "Not in a party fight." -> "no-party-fight";
            case "Not registered.", "player is not registered" -> "not-registered";
            case "Only staff can manage tournaments." -> "staff-only";
            case "Only the party leader can do that." -> "leader-only";
            case "Party is busy." -> "party-busy";
            case "Party is not queued." -> "party-not-queued";
            case "Players only." -> "players-only";
            case "Radius must be an integer from 1 to 256." -> "radius";
            case "Team fights require at least two players." -> "small-team";
            case "That player is offline or already in a party." -> "invite-failed";
            case "Unknown arena." -> "arena";
            case "Unknown kit." -> "kit";
            case "You are not spectating." -> "not-spectating";
            case "Import file must be a simple .yml filename." -> "import-name";
            case "tournament is full" -> "full";
            case "player is already registered" -> "already-registered";
            case "tournament must be open before this operation" -> "registration-closed";
            case "participants cannot become spectators in their own match" -> "spectate-self";
            case "player already has an active queue ticket" -> "already-queued";
            case "player is offline", "spectator is offline", "requester is offline", "target is offline" -> "offline";
            case "queue intake is closed" -> "queue-closed";
            case "duel request intake is closed", "duel request could not be created" -> "duel-closed";
            case "match intake is closed", "match could not be created" -> "match-closed";
            case "match is already completed" -> "finished";
            case "Unavailable event roster" -> "roster";
            case "staff operations are not available" -> "staff";
            case "season id must not be blank" -> "season-name";
            case "Failed to load seasons" -> "season-load";
            case "Failed to load active season" -> "season-current";
            default -> null;
        };
        if (key != null) return Chat.message("error." + key);
        for (Detail detail : DETAILS) {
            if (reason.startsWith(detail.prefix())) {
                String value = reason.substring(detail.prefix().length());
                if (value.endsWith(".")) value = value.substring(0, value.length() - 1);
                return Chat.message("error." + detail.key(), Map.of(detail.parameter(), value));
            }
        }
        String sentence = Character.toUpperCase(reason.charAt(0)) + reason.substring(1);
        if (!sentence.endsWith(".") && !sentence.endsWith("!")) sentence += ".";
        return Chat.message("error.fallback", Map.of("detail", sentence));
    }
}
