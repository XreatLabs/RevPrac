package io.github.xreatlabz.revprac.application.matches;

import io.github.xreatlabz.revprac.application.ratings.RatingProgression.RatingChange;
import io.github.xreatlabz.revprac.domain.kits.KitId;
import io.github.xreatlabz.revprac.domain.matches.MatchEndReason;
import io.github.xreatlabz.revprac.domain.matches.MatchOrigin;
import java.util.Map;
import java.util.Optional;

/** Participant notifications. Presentation and click actions belong to the receiving adapter. */
public sealed interface MatchMessage {
    enum Result { WIN, LOSS, DRAW }

    record Summary(Optional<String> opponent, KitId kit, MatchOrigin origin, Result result,
            MatchEndReason reason, Optional<RatingChange> rating) implements MatchMessage {}

    record Notice(String key, Map<String, String> values) implements MatchMessage {
        public Notice {
            values = Map.copyOf(values);
        }

        public Notice(String key) {
            this(key, Map.of());
        }
    }

    record PartyResult(Result result) implements MatchMessage {}

    record Countdown(int ticks) implements MatchMessage {}
}
