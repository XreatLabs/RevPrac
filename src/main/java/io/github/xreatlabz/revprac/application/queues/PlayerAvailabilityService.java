package io.github.xreatlabz.revprac.application.queues;

import io.github.xreatlabz.revprac.domain.matches.DuelRequest;
import io.github.xreatlabz.revprac.domain.matches.DuelRequestState;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import io.github.xreatlabz.revprac.domain.queues.QueueTicket;
import io.github.xreatlabz.revprac.domain.queues.QueueTicketState;
import io.github.xreatlabz.revprac.ports.matches.DuelRequestRepository;
import io.github.xreatlabz.revprac.ports.matches.MatchRepository;
import io.github.xreatlabz.revprac.ports.queues.QueueTicketRepository;
import java.util.Collection;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

public final class PlayerAvailabilityService {

    private final MatchRepository matchRepository;
    private final DuelRequestRepository duelRequestRepository;
    private final QueueTicketRepository queueTicketRepository;

    private final Set<PlayerId> eventPlayers = new HashSet<>();

    public void reserveForEvent(Collection<PlayerId> players) {
        players.forEach(this::requireAvailableForQueue);
        eventPlayers.addAll(players);
    }

    public void releaseEvent(PlayerId player) {
        eventPlayers.remove(player);
    }

    public boolean inEvent(PlayerId player) {
        return eventPlayers.contains(player);
    }

    public boolean hasEventPlayers() {
        return !eventPlayers.isEmpty();
    }

    public PlayerAvailabilityService(
            MatchRepository matchRepository,
            DuelRequestRepository duelRequestRepository,
            QueueTicketRepository queueTicketRepository) {
        this.matchRepository = Objects.requireNonNull(matchRepository, "matchRepository");
        this.duelRequestRepository = Objects.requireNonNull(duelRequestRepository, "duelRequestRepository");
        this.queueTicketRepository = Objects.requireNonNull(queueTicketRepository, "queueTicketRepository");
    }

    public void requireAvailableForQueue(PlayerId playerId) {
        requireAvailable(playerId, "player");
    }

    public void requireAvailableForDuel(PlayerId playerId, String role) {
        Objects.requireNonNull(role, "role");
        requireAvailable(playerId, role);
    }

    public boolean isQueued(PlayerId playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return queueTicketRepository.findByPlayer(playerId).filter(PlayerAvailabilityService::isActiveTicket).isPresent();
    }

    private void requireAvailable(PlayerId playerId, String role) {
        Objects.requireNonNull(playerId, "playerId");
        if (inEvent(playerId) || hasRetainedMatch(playerId) || hasPendingDuelRequest(playerId) || isQueued(playerId)) {
            throw new IllegalStateException(role + " is already busy");
        }
    }

    private boolean hasRetainedMatch(PlayerId playerId) {
        return matchRepository.findByPlayer(playerId).isPresent()
                || matchRepository.findBySpectator(playerId).isPresent();
    }

    private boolean hasPendingDuelRequest(PlayerId playerId) {
        return duelRequestRepository.findAll().stream()
                .filter(PlayerAvailabilityService::isPending)
                .anyMatch(request -> request.requesterId().equals(playerId) || request.targetId().equals(playerId));
    }

    private static boolean isPending(DuelRequest request) {
        return request.state() == DuelRequestState.PENDING;
    }

    private static boolean isActiveTicket(QueueTicket ticket) {
        return ticket.state() == QueueTicketState.SEARCHING || ticket.state() == QueueTicketState.PAIRING;
    }
}
