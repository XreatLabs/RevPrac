package io.github.xreatlabz.revprac.adapters.paper.matches;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.xreatlabz.revprac.application.matches.MatchMessage.Result;
import io.github.xreatlabz.revprac.application.matches.MatchMessage.Summary;
import io.github.xreatlabz.revprac.application.ratings.RatingProgression.RatingChange;
import io.github.xreatlabz.revprac.domain.kits.KitId;
import io.github.xreatlabz.revprac.domain.matches.MatchEndReason;
import io.github.xreatlabz.revprac.domain.matches.MatchOrigin;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.StreamSupport;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentIteratorType;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

final class PaperPostMatchSummaryPortTest {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    @Test
    void rankedWinLinksToOpponentAndPlayedKit() {
        Component card = PaperPostMatchSummaryPort.summary(new Summary(
                Optional.of("Fern"), new KitId("blade"), MatchOrigin.QUEUE_RANKED,
                Result.WIN, MatchEndReason.WIN, rating(16)));

        assertEquals("Victory vs Fern\n  Ranked  •  blade\n  Rating 1016 (+16)\n  [Rematch]  [Stats]", PLAIN.serialize(card));
        assertEquals(TextColor.color(0x87EB99), part(card, " (+16)").color());
        assertEquals(List.of(ClickEvent.runCommand("/duel rematch Fern"), ClickEvent.runCommand("/stats summary blade")),
                actions(card));
    }

    @Test
    void offlineOpponentHasNoRematchAction() {
        Component card = PaperPostMatchSummaryPort.summary(new Summary(
                Optional.empty(), new KitId("blade"), MatchOrigin.QUEUE_RANKED,
                Result.LOSS, MatchEndReason.FORFEIT, rating(-16)));

        assertEquals("Defeat vs Offline player\n  Ranked  •  blade  •  Forfeit\n  Rating 984 (-16)\n  [Stats]",
                PLAIN.serialize(card));
        assertEquals(TextColor.color(0xFF8989), part(card, " (-16)").color());
        assertEquals(List.of(ClickEvent.runCommand("/stats summary blade")), actions(card));
    }

    private static Optional<RatingChange> rating(int delta) {
        return Optional.of(new RatingChange(new PlayerId(UUID.randomUUID()), 1000 + delta, delta));
    }

    private static List<ClickEvent> actions(Component card) {
        return StreamSupport.stream(card.iterable(ComponentIteratorType.DEPTH_FIRST).spliterator(), false)
                .filter(child -> child.clickEvent() != null).map(Component::clickEvent).toList();
    }

    private static Component part(Component card, String text) {
        return StreamSupport.stream(card.iterable(ComponentIteratorType.DEPTH_FIRST).spliterator(), false)
                .filter(child -> text.equals(PLAIN.serialize(child))).findFirst().orElseThrow();
    }
}
