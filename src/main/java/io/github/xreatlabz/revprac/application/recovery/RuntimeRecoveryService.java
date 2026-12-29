package io.github.xreatlabz.revprac.application.recovery;

import io.github.xreatlabz.revprac.domain.matches.Match;
import io.github.xreatlabz.revprac.domain.matches.MatchState;
import io.github.xreatlabz.revprac.domain.players.PendingRestoration;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import io.github.xreatlabz.revprac.domain.players.PlayerSession;
import io.github.xreatlabz.revprac.domain.players.TransitionReason;
import io.github.xreatlabz.revprac.domain.queues.QueueTicket;
import io.github.xreatlabz.revprac.domain.queues.QueueTicketState;
import io.github.xreatlabz.revprac.ports.players.PendingRestorationRepository;
import io.github.xreatlabz.revprac.ports.players.PlayerStatePort;
import io.github.xreatlabz.revprac.ports.recovery.RuntimeRecoveryRepository;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

public final class RuntimeRecoveryService {

    private final RuntimeRecoveryRepository recoveryRepository;
    private final PendingRestorationRepository pendingRestorationRepository;
    private final Consumer<QueueTicket> resumeQueue;
    private final Consumer<Match> resumeMatch;
    private final Predicate<PlayerId> ready;
    private final PlayerStatePort playerStatePort;

    public RuntimeRecoveryService(
            RuntimeRecoveryRepository recoveryRepository,
            PendingRestorationRepository pendingRestorationRepository,
            Consumer<QueueTicket> resumeQueue,
            Consumer<Match> resumeMatch,
            Predicate<PlayerId> ready,
            PlayerStatePort playerStatePort) {
        this.recoveryRepository = Objects.requireNonNull(recoveryRepository, "recoveryRepository");
        this.pendingRestorationRepository = Objects.requireNonNull(pendingRestorationRepository, "pendingRestorationRepository");
        this.resumeQueue = Objects.requireNonNull(resumeQueue);
        this.resumeMatch = Objects.requireNonNull(resumeMatch);
        this.ready = Objects.requireNonNull(ready);
        this.playerStatePort = Objects.requireNonNull(playerStatePort, "playerStatePort");
    }

    public void recoverBootstrapState() {
        for (PendingRestoration restoration : recoveryRepository.pendingRestorations()) {
            pendingRestorationRepository.save(restoration);
        }
        for (PlayerSession session : recoveryRepository.playerSessions()) {
            PendingRestoration restoration = new PendingRestoration(
                    session.playerId(),
                    session.returnSnapshot(),
                    TransitionReason.PLUGIN_DISABLE);
            pendingRestorationRepository.save(restoration);
            recoveryRepository.deletePlayerSession(session.playerId());
        }
        for (QueueTicket ticket : recoveryRepository.queueTickets()) {
            recoverQueueTicketIfOnline(ticket);
        }
        for (Match match : recoveryRepository.matches()) {
            recoverMatchIfSafe(match);
        }
    }

    public void recoverPlayer(PlayerId playerId) {
        Objects.requireNonNull(playerId, "playerId");
        recoveryRepository.queueTicket(playerId).ifPresent(this::recoverQueueTicketIfOnline);
        for (Match match : recoveryRepository.matches()) {
            if (match.participants().contains(playerId)) {
                recoverMatchIfSafe(match);
            }
        }
    }

    private void recoverQueueTicketIfOnline(QueueTicket ticket) {
        if (!playerStatePort.isOnline(ticket.playerId()) || !ready.test(ticket.playerId())) {
            return;
        }
        QueueTicket searchableTicket = ticket.state() == QueueTicketState.PAIRING
                ? new QueueTicket(
                        ticket.id(),
                        ticket.playerId(),
                        ticket.key(),
                        ticket.joinedAtTick(),
                        ticket.searchRating(),
                        QueueTicketState.SEARCHING)
                : ticket;
        if (searchableTicket.state() == QueueTicketState.SEARCHING) {
            resumeQueue.accept(searchableTicket);
        }
    }

    private void recoverMatchIfSafe(Match match) {
        if (match.state() == MatchState.COMPLETED) {
            resumeMatch.accept(match);
            return;
        }
        if (!ready.test(match.participants().playerOne()) || !ready.test(match.participants().playerTwo())
                || !playerStatePort.isOnline(match.participants().playerOne())
                || !playerStatePort.isOnline(match.participants().playerTwo())) {
            return;
        }
        Match freshCountdown = new Match(
                match.id(),
                match.participants(),
                match.arenaId(),
                match.kitId(),
                match.origin(),
                match.arenaReservationId(),
                match.ruleset(),
                MatchState.COUNTDOWN,
                match.ruleset().countdownTicks(),
                0,
                Set.of(),
                java.util.Optional.empty(),
                java.util.Optional.empty());
        resumeMatch.accept(freshCountdown);
    }
}
