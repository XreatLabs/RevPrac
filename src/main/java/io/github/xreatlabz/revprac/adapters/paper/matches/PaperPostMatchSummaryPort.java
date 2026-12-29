package io.github.xreatlabz.revprac.adapters.paper.matches;

import io.github.xreatlabz.revprac.adapters.paper.chat.Chat;
import io.github.xreatlabz.revprac.adapters.paper.chat.RecordChat;
import io.github.xreatlabz.revprac.application.matches.MatchMessage.Result;
import io.github.xreatlabz.revprac.application.matches.MatchMessage;
import io.github.xreatlabz.revprac.domain.matches.MatchEndReason;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import io.github.xreatlabz.revprac.ports.matches.PostMatchSummaryPort;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.Server;
import org.bukkit.entity.Player;

public final class PaperPostMatchSummaryPort implements PostMatchSummaryPort {

    private final Server server;

    public PaperPostMatchSummaryPort(Server server) {
        this.server = Objects.requireNonNull(server, "server");
    }

    @Override
    public Optional<String> playerName(PlayerId playerId) {
        return Optional.ofNullable(server.getPlayer(playerId.value())).filter(Player::isOnline).map(Player::getName);
    }

    @Override
    public void send(PlayerId playerId, MatchMessage message) {
        Player player = server.getPlayer(playerId.value());
        if (player == null || !player.isOnline()) return;
        switch (message) {
            case MatchMessage.Countdown countdown -> Chat.countdown(player, countdown.ticks());
            case MatchMessage.Notice notice -> Chat.send(player, notice.key(), notice.values());
            case MatchMessage.PartyResult party -> Chat.send(player, "match.party", Map.of("result", result(party.result())));
            case MatchMessage.Summary summary -> Chat.send(player, summary(summary));
        }
    }

    private static Component result(Result result) {
        return Chat.message("match." + result.name().toLowerCase(Locale.ROOT));
    }

    static Component summary(MatchMessage.Summary summary) {
        Component reason = summary.reason() == MatchEndReason.WIN ? Component.empty()
                : Chat.message("match.reason", Map.of("reason", RecordChat.reason(summary.reason())));
        Component rating = summary.rating().map(change -> {
            String sign = change.delta() > 0 ? "+" : "";
            Component delta = Chat.message(change.delta() < 0 ? "match.loss-points" : "match.gain",
                    Map.of("delta", sign + change.delta()));
            return Chat.message("match.rating", Map.of("rating", change.newRating(), "change", delta));
        }).orElse(Component.empty());
        Component rematch = summary.opponent().map(name -> Chat.message("match.rematch",
                Map.of("button", Chat.action("rematch", "/duel rematch " + name)))).orElse(Component.empty());
        return Chat.message("match.summary", Map.of(
                "result", result(summary.result()), "mode", RecordChat.mode(summary.origin()),
                "opponent", summary.opponent().<Component>map(Component::text).orElseGet(() -> Chat.message("match.offline")),
                "kit", summary.kit().value(), "reason", reason, "rating", rating,
                "rematch", rematch, "stats", Chat.action("stats", "/stats summary " + summary.kit().value())));
    }
}
