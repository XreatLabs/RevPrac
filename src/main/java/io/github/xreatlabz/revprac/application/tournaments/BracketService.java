package io.github.xreatlabz.revprac.application.tournaments;

import io.github.xreatlabz.revprac.application.matches.EventFightService;
import io.github.xreatlabz.revprac.application.matches.MatchMessage;
import io.github.xreatlabz.revprac.application.queues.PlayerAvailabilityService;
import io.github.xreatlabz.revprac.domain.kits.KitDefinition;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import io.github.xreatlabz.revprac.domain.tournaments.Tournament;
import io.github.xreatlabz.revprac.domain.tournaments.TournamentState;
import io.github.xreatlabz.revprac.ports.matches.PostMatchSummaryPort;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** One server-wide bracket, seeded by registration order. Play one pairing at a time. */
public final class BracketService {
    private final TournamentService tournaments;
    private final PlayerAvailabilityService availability;
    private final EventFightService fights;
    private final PostMatchSummaryPort messages;
    private final Clock clock;
    private final List<PlayerId> round = new ArrayList<>();
    private final List<PlayerId> advancing = new ArrayList<>();
    private Tournament event;
    private KitDefinition kit;
    private boolean playing;

    public BracketService(TournamentService tournaments, PlayerAvailabilityService availability,
            EventFightService fights, PostMatchSummaryPort messages, Clock clock) {
        this.tournaments = tournaments;
        this.availability = availability;
        this.fights = fights;
        this.messages = messages;
        this.clock = clock;
    }

    public void create(String name, KitDefinition kit, int limit) {
        if (event != null && event.state() != TournamentState.COMPLETED) {
            throw new IllegalStateException("A tournament already exists.");
        }
        if (limit < 2 || limit > 128) throw new IllegalArgumentException("Choose a capacity from 2 to 128.");
        if (event != null) tournaments.remove(event.id());
        this.kit = kit;
        Tournament draft = tournaments.createTournament(name, limit);
        event = tournaments.openTournament(draft.id(), clock.instant());
    }

    public void join(PlayerId id) {
        requireEvent();
        availability.reserveForEvent(List.of(id));
        try {
            event = tournaments.register(event.id(), id);
        } catch (RuntimeException failure) {
            availability.releaseEvent(id);
            throw failure;
        }
    }

    public void start() {
        requireEvent();
        event = tournaments.startTournament(event.id(), clock.instant());
        round.addAll(event.entrants());
        announce(new MatchMessage.Notice("tournament.announced", Map.of("name", event.name())));
    }

    public void sweep() {
        if (event == null || event.state() != TournamentState.STARTED || playing) return;
        if (round.size() < 2) {
            advancing.addAll(round);
            round.clear();
            round.addAll(advancing);
            advancing.clear();
        }
        if (round.isEmpty()) {
            cancel();
        } else if (round.size() == 1) {
            PlayerId winner = round.removeFirst();
            event = tournaments.completeTournament(event.id(), winner, clock.instant());
            availability.releaseEvent(winner);
            announce(new MatchMessage.Notice("tournament.winner", Map.of("player", name(winner))));
        } else {
            PlayerId a = round.get(0);
            PlayerId b = round.get(1);
            try {
                playing = fights.start(List.of(a), List.of(b), kit, winners -> {
                    playing = false;
                    if (winners.isEmpty()) {
                        announce(new MatchMessage.Notice("tournament.draw"));
                        return;
                    }
                    PlayerId winner = winners.getFirst();
                    availability.releaseEvent(winner.equals(a) ? b : a);
                    round.subList(0, 2).clear();
                    advancing.add(winner);
                    announce(new MatchMessage.Notice("tournament.advances", Map.of("player", name(winner))));
                });
            } catch (RuntimeException failure) {
                cancel();
                throw failure;
            }
        }
    }

    public boolean competing(PlayerId id) {
        return round.contains(id) || advancing.contains(id);
    }

    public boolean leave(PlayerId id) {
        if (event == null) return false;
        if (event.state() == TournamentState.OPEN && event.entrants().contains(id)) {
            event = tournaments.withdraw(event.id(), id);
        } else if (round.contains(id) || advancing.contains(id)) {
            if (fights.fighting(id)) {
                fights.eliminate(id);
                return true;
            }
            round.remove(id);
            advancing.remove(id);
        } else {
            return false;
        }
        availability.releaseEvent(id);
        return true;
    }

    public void cancel() {
        requireEvent();
        if (playing) fights.cancel(round.getFirst());
        if (event.state() == TournamentState.OPEN) event.entrants().forEach(availability::releaseEvent);
        round.forEach(availability::releaseEvent);
        advancing.forEach(availability::releaseEvent);
        playing = false;
        round.clear();
        advancing.clear();
        announce(new MatchMessage.Notice("tournament.closed"));
        tournaments.remove(event.id());
        event = null;
    }

    public record Status(Tournament event, String kit, List<String> round, List<String> advancing,
            Optional<String> winner) {}

    public Status status() {
        requireEvent();
        return new Status(event, kit.displayName(), round.stream().map(this::name).toList(),
                advancing.stream().map(this::name).toList(), event.winnerId().map(this::name));
    }

    private void requireEvent() {
        if (event == null) throw new IllegalStateException("No tournament is open right now.");
    }

    private String name(PlayerId id) {
        return messages.playerName(id).orElse(id.value().toString());
    }

    private void announce(MatchMessage.Notice message) {
        event.entrants().forEach(id -> messages.send(id, message));
    }
}
