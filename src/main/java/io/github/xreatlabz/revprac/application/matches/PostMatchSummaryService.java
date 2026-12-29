package io.github.xreatlabz.revprac.application.matches;

import io.github.xreatlabz.revprac.application.matches.MatchMessage.Result;
import io.github.xreatlabz.revprac.domain.matches.Match;
import io.github.xreatlabz.revprac.domain.matches.MatchEndReason;
import io.github.xreatlabz.revprac.domain.matches.MatchOrigin;
import io.github.xreatlabz.revprac.domain.matches.MatchOutcome;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import io.github.xreatlabz.revprac.ports.matches.PostMatchSummaryPort;
import java.util.Objects;
import java.util.Optional;

public final class PostMatchSummaryService {

    private final PostMatchSummaryPort postMatchSummaryPort;
    private final boolean enabled;

    private PostMatchSummaryService() {
        this.postMatchSummaryPort = null;
        this.enabled = false;
    }

    public PostMatchSummaryService(PostMatchSummaryPort postMatchSummaryPort) {
        this.postMatchSummaryPort = Objects.requireNonNull(postMatchSummaryPort, "postMatchSummaryPort");
        this.enabled = true;
    }

    public static PostMatchSummaryService noOp() {
        return new PostMatchSummaryService();
    }

    public void send(Match match, MatchSettlementResult settlementResult) {
        Objects.requireNonNull(match, "match");
        Objects.requireNonNull(settlementResult, "settlementResult");
        if (!enabled || !settlementResult.applied()) {
            return;
        }

        MatchOutcome outcome = match.outcome().orElseThrow(() -> new IllegalArgumentException("match must be completed"));
        if (outcome.reason() == MatchEndReason.SHUTDOWN) {
            return;
        }

        sendToParticipant(match, settlementResult, match.participants().playerOne(), outcome);
        sendToParticipant(match, settlementResult, match.participants().playerTwo(), outcome);
    }

    private void sendToParticipant(
            Match match,
            MatchSettlementResult settlementResult,
            PlayerId recipientId,
            MatchOutcome outcome) {
        try {
            PlayerId opponentId = match.participants().opponentOf(recipientId)
                    .orElseThrow(() -> new IllegalArgumentException("opponent not found"));
            boolean rated = match.origin() == MatchOrigin.QUEUE_RANKED
                    && (outcome.reason() == MatchEndReason.WIN || outcome.reason() == MatchEndReason.FORFEIT);
            postMatchSummaryPort.send(recipientId, new MatchMessage.Summary(
                    postMatchSummaryPort.playerName(opponentId), match.kitId(), match.origin(),
                    resultFor(recipientId, outcome), outcome.reason(),
                    rated ? settlementResult.ratingChangeFor(recipientId) : Optional.empty()));
        } catch (RuntimeException ignored) {
            // Post-match summaries are best-effort and must not block teardown.
        }
    }

    private static Result resultFor(PlayerId recipientId, MatchOutcome outcome) {
        if (outcome.winnerId().filter(recipientId::equals).isPresent()) {
            return Result.WIN;
        }
        if (outcome.loserId().filter(recipientId::equals).isPresent()) {
            return Result.LOSS;
        }
        return Result.DRAW;
    }
}
