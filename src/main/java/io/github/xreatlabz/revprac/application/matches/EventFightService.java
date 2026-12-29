package io.github.xreatlabz.revprac.application.matches;

import io.github.xreatlabz.revprac.application.arenas.ArenaRegistryService;
import io.github.xreatlabz.revprac.application.players.PlayerSessionService;
import io.github.xreatlabz.revprac.domain.arenas.ArenaDefinition;
import io.github.xreatlabz.revprac.domain.arenas.ArenaReservation;
import io.github.xreatlabz.revprac.domain.kits.KitDefinition;
import io.github.xreatlabz.revprac.domain.matches.MatchRuleset;
import io.github.xreatlabz.revprac.domain.matches.MatchSide;
import io.github.xreatlabz.revprac.domain.players.PlayerContext;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import io.github.xreatlabz.revprac.domain.players.TransitionReason;
import io.github.xreatlabz.revprac.ports.matches.EventPlayerPort;
import io.github.xreatlabz.revprac.ports.matches.PostMatchSummaryPort;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** Main-thread, unranked elimination fights. Empty winning roster denotes a draw. */
public final class EventFightService {
    private final ArenaRegistryService arenas;
    private final PlayerSessionService sessions;
    private final EventPlayerPort players;
    private final PostMatchSummaryPort messages;
    private final MatchRuleset rules;
    private final Map<PlayerId, Fight> live = new HashMap<>();
    private final Set<Fight> fights = new LinkedHashSet<>();

    public EventFightService(ArenaRegistryService arenas, PlayerSessionService sessions, EventPlayerPort players,
            PostMatchSummaryPort messages, MatchRuleset rules) {
        this.arenas = arenas;
        this.sessions = sessions;
        this.players = players;
        this.messages = messages;
        this.rules = rules;
    }

    public int activeCount() {
        return fights.size();
    }

    public boolean frozen(PlayerId id) {
        Fight fight = live.get(id);
        return fight != null && fight.countdown > 0;
    }

    public boolean fighting(PlayerId id) {
        return live.containsKey(id);
    }

    public boolean opponents(PlayerId first, PlayerId second) {
        Fight fight = live.get(first);
        return fight != null && live.get(second) == fight && fight.one.contains(first) != fight.one.contains(second);
    }

    public boolean start(List<PlayerId> one, List<PlayerId> two, KitDefinition kit, Consumer<List<PlayerId>> result) {
        List<PlayerId> roster = Stream.concat(one.stream(), two.stream()).toList();
        if (one.isEmpty() || one.size() != two.size() || roster.stream().distinct().count() != roster.size()
                || roster.stream().anyMatch(p -> !players.isOnline(p) || fighting(p))) {
            throw new IllegalStateException("Unavailable event roster");
        }
        for (ArenaDefinition arena : arenas.arenas()) {
            if (!arena.enabled()) continue;
            ArenaReservation reservation;
            try {
                reservation = arenas.reserve(arena.id(), "event");
            } catch (IllegalStateException busy) {
                continue;
            }
            Fight fight = new Fight(one, two, reservation, result);
            fights.add(fight);
            try {
                for (PlayerId id : roster) {
                    sessions.transitionTo(id, PlayerContext.MATCH, TransitionReason.MATCH_START);
                    live.put(id, fight);
                    players.prepareEventPlayer(id, one.contains(id) ? MatchSide.ONE : MatchSide.TWO, arena, kit);
                    messages.send(id, new MatchMessage.Notice("match.team", Map.of(
                            "team", one.contains(id) ? "1" : "2", "arena", arena.displayName(), "kit", kit.displayName())));
                    messages.send(id, new MatchMessage.Countdown(fight.countdown));
                }
            } catch (RuntimeException failure) {
                fight.abort = true;
                fight.finish(List.of());
                throw failure;
            }
            return true;
        }
        return false;
    }

    public void eliminate(PlayerId id) {
        Fight fight = live.get(id);
        if (fight == null) return;
        restore(id);
        if (fight.one.stream().noneMatch(live::containsKey)) fight.finish(fight.two);
        else if (fight.two.stream().noneMatch(live::containsKey)) fight.finish(fight.one);
    }

    private void restore(PlayerId id) {
        players.clearMatchState(id);
        if (players.isOnline(id)) sessions.returnToLobby(id);
        live.remove(id);
    }

    public void tick() {
        for (Fight fight : List.copyOf(fights)) {
            if (fight.outcome != null) {
                fight.finish(fight.outcome);
            } else if (fight.countdown > 0) {
                if (--fight.countdown % 20 == 0) {
                    fight.roster.stream().filter(live::containsKey)
                            .forEach(p -> messages.send(p, new MatchMessage.Countdown(fight.countdown)));
                }
            } else if (--fight.remaining == 0) {
                fight.finish(List.of());
            }
        }
    }

    public void cancel(PlayerId id) {
        Fight fight = live.get(id);
        if (fight != null) {
            fight.abort = true;
            fight.finish(List.of());
        }
    }

    public void shutdown() {
        for (Fight fight : List.copyOf(fights)) {
            fight.abort = true;
            fight.finish(List.of());
        }
    }

    private final class Fight {
        final List<PlayerId> one;
        final List<PlayerId> two;
        final List<PlayerId> roster;
        final ArenaReservation reservation;
        final Consumer<List<PlayerId>> callback;
        int countdown = rules.countdownTicks();
        int remaining = rules.maxDurationTicks();
        boolean abort;
        List<PlayerId> outcome;

        Fight(List<PlayerId> one, List<PlayerId> two, ArenaReservation reservation, Consumer<List<PlayerId>> callback) {
            this.one = List.copyOf(one);
            this.two = List.copyOf(two);
            this.roster = Stream.concat(one.stream(), two.stream()).toList();
            this.reservation = reservation;
            this.callback = callback;
        }

        void finish(List<PlayerId> winners) {
            outcome = winners;
            for (PlayerId id : roster) {
                if (live.get(id) == this) restore(id);
            }
            arenas.release(reservation.reservationId());
            fights.remove(this);
            if (!abort) callback.accept(winners);
        }
    }
}
