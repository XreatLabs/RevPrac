package io.github.xreatlabz.revprac.application.parties;

import io.github.xreatlabz.revprac.application.matches.EventFightService;
import io.github.xreatlabz.revprac.application.matches.MatchMessage.Result;
import io.github.xreatlabz.revprac.application.matches.MatchMessage;
import io.github.xreatlabz.revprac.application.queues.PlayerAvailabilityService;
import io.github.xreatlabz.revprac.domain.kits.KitDefinition;
import io.github.xreatlabz.revprac.domain.parties.PartyId;
import io.github.xreatlabz.revprac.domain.parties.PartyStatus;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import io.github.xreatlabz.revprac.ports.matches.PostMatchSummaryPort;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public final class PartyQueueService {
    private record Ticket(PartyStatus party, KitDefinition kit) {}

    private final Map<PartyId, Ticket> queue = new LinkedHashMap<>();
    private final PlayerAvailabilityService availability;
    private final EventFightService fights;
    private final PostMatchSummaryPort messages;

    public PartyQueueService(PlayerAvailabilityService availability, EventFightService fights, PostMatchSummaryPort messages) {
        this.availability = availability;
        this.fights = fights;
        this.messages = messages;
    }

    public int size() {
        return queue.size();
    }

    public void enqueue(PartyStatus party, KitDefinition kit) {
        if (party.memberCount() < 2) throw new IllegalStateException("Team fights require at least two players.");
        availability.reserveForEvent(party.members());
        queue.put(party.id(), new Ticket(party, kit));
        party.members().forEach(p -> messages.send(p, new MatchMessage.Notice("party.queued", Map.of("kit", kit.id().value()))));
    }

    public boolean dequeue(PartyId party) {
        Ticket ticket = queue.remove(party);
        if (ticket == null) return false;
        ticket.party.members().forEach(p -> {
            availability.releaseEvent(p);
            messages.send(p, new MatchMessage.Notice("party.dequeued"));
        });
        return true;
    }

    public void sweep() {
        Map<String, Ticket> waiting = new LinkedHashMap<>();
        for (Ticket ticket : List.copyOf(queue.values())) {
            String key = ticket.kit.id().value() + ":" + ticket.party.memberCount();
            Ticket first = waiting.remove(key);
            if (first == null) {
                waiting.put(key, ticket);
                continue;
            }
            List<PlayerId> one = first.party.members();
            List<PlayerId> two = ticket.party.members();
            try {
                if (!fights.start(one, two, ticket.kit, winners -> {
                    Stream.concat(one.stream(), two.stream()).forEach(p -> {
                        availability.releaseEvent(p);
                        Result result = winners.isEmpty() ? Result.DRAW : winners.contains(p) ? Result.WIN : Result.LOSS;
                        messages.send(p, new MatchMessage.PartyResult(result));
                    });
                })) return;
                queue.remove(first.party.id());
                queue.remove(ticket.party.id());
            } catch (RuntimeException failure) {
                dequeue(first.party.id());
                dequeue(ticket.party.id());
                throw failure;
            }
        }
    }
}
