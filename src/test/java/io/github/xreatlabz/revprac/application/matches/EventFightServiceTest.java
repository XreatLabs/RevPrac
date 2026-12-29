package io.github.xreatlabz.revprac.application.matches;

import static org.junit.jupiter.api.Assertions.*;

import io.github.xreatlabz.revprac.adapters.storage.*;
import io.github.xreatlabz.revprac.application.arenas.ArenaRegistryService;
import io.github.xreatlabz.revprac.application.parties.PartyQueueService;
import io.github.xreatlabz.revprac.application.parties.PartyService;
import io.github.xreatlabz.revprac.application.players.PlayerSessionService;
import io.github.xreatlabz.revprac.application.queues.PlayerAvailabilityService;
import io.github.xreatlabz.revprac.application.tournaments.BracketService;
import io.github.xreatlabz.revprac.application.tournaments.TournamentService;
import io.github.xreatlabz.revprac.domain.arenas.*;
import io.github.xreatlabz.revprac.domain.kits.*;
import io.github.xreatlabz.revprac.domain.matches.MatchRuleset;
import io.github.xreatlabz.revprac.domain.matches.MatchSide;
import io.github.xreatlabz.revprac.domain.parties.PartyStatus;
import io.github.xreatlabz.revprac.domain.players.*;
import io.github.xreatlabz.revprac.ports.matches.EventPlayerPort;
import io.github.xreatlabz.revprac.ports.matches.PostMatchSummaryPort;
import io.github.xreatlabz.revprac.ports.players.PlayerStatePort;
import java.time.Clock;
import java.util.*;
import org.junit.jupiter.api.Test;

final class EventFightServiceTest implements PlayerStatePort, EventPlayerPort, PostMatchSummaryPort {
    private final PlayerAvailabilityService availability = new PlayerAvailabilityService(
            new InMemoryMatchRepository(), new InMemoryDuelRequestRepository(), new InMemoryQueueTicketRepository());
    private final PartyService parties = new PartyService(new InMemoryPartyRepository());
    private final PlayerSessionService sessions = new PlayerSessionService(new InMemoryPlayerSessionRepository(),
            new InMemoryPendingRestorationRepository(), this);
    private final ArenaRegistryService arenas = new ArenaRegistryService(new InMemoryArenaRegistryRepository(), arena -> {});
    private final EventFightService fights = new EventFightService(arenas, sessions, this, this, new MatchRuleset(2, 3, true));
    private final PartyQueueService queue = new PartyQueueService(availability, fights, this);
    private final BracketService bracket = new BracketService(new TournamentService(new InMemoryTournamentRepository()),
            availability, fights, this, Clock.systemUTC());
    private final PlayerId a = player(), b = player(), c = player(), d = player();
    private final KitDefinition kit = kit("bow");
    private final Set<PlayerId> restored = new HashSet<>();
    private PlayerId fail;

    EventFightServiceTest() {
        var spawn = new ArenaSpawnPoint("world", 0, 1, 0, 0, 0);
        arenas.register(new ArenaDefinition(new ArenaId("ring"), "Ring",
                new ArenaCuboid("world", -5, -5, -5, 5, 5, 5), spawn, spawn, true));
    }

    @Test
    void queuedTeamsRequireEqualSizesAndKitsAndBlockSoloEntry() {
        var first = team(a,b);
        var second = team(c,d);
        queue.enqueue(first, kit);
        assertThrows(IllegalStateException.class, () -> availability.requireAvailableForQueue(b));
        queue.enqueue(second, kit("blade"));
        queue.sweep();
        assertEquals(0, arenas.activeReservationCount());
        queue.dequeue(second.id());
        queue.enqueue(parties.joinParty(second.id(), player()), kit);
        queue.sweep();
        assertEquals(0, arenas.activeReservationCount());
        queue.dequeue(first.id());
        queue.dequeue(second.id());
        assertFalse(availability.hasEventPlayers());
    }

    @Test
    void countdownAndEliminationRespectTeamBoundariesAndRestoreEveryMember() {
        queue.enqueue(team(a,b), kit);
        queue.enqueue(team(c,d), kit);
        queue.sweep();
        assertTrue(fights.frozen(a));
        assertFalse(fights.opponents(a,b));
        assertTrue(fights.opponents(a,c));
        fights.tick();
        fights.tick();
        assertFalse(fights.frozen(a));
        fights.eliminate(c);
        assertFalse(fights.fighting(c));
        assertTrue(fights.fighting(d));
        assertTrue(availability.inEvent(c));
        fights.eliminate(d);
        assertReleased();
    }

    @Test
    void timedOutTeamFightReleasesTheArena() {
        queue.enqueue(team(a,b), kit);
        queue.enqueue(team(c,d), kit);
        queue.sweep();
        for (int i = 0; i < 5; i++) fights.tick();
        assertReleased();
    }

    @Test
    void failedPreparationRollsBackBothTeams() {
        fail = c;
        queue.enqueue(team(a,b), kit);
        queue.enqueue(team(c,d), kit);
        assertThrows(IllegalStateException.class, queue::sweep);
        assertEquals(Set.of(a,b,c), restored);
        assertEquals(0, arenas.activeReservationCount());
        assertFalse(availability.hasEventPlayers());
    }

    @Test
    void oddBracketReplaysDrawsAndAdvancesBye() {
        bracket.create("Cup", kit, 3);
        for (PlayerId p : List.of(a,b,c)) bracket.join(p);
        assertThrows(IllegalStateException.class, () -> bracket.join(d));
        assertFalse(availability.inEvent(d));
        bracket.start();
        bracket.sweep();
        for (int i = 0; i < 5; i++) fights.tick();
        bracket.sweep();
        assertTrue(fights.opponents(a,b));
        bracket.leave(a);
        bracket.sweep();
        assertTrue(fights.opponents(b,c));
        fights.eliminate(b);
        bracket.sweep();
        assertEquals(Optional.of(c.value().toString()), bracket.status().winner());
        assertFalse(availability.hasEventPlayers());
        assertEquals(0, arenas.activeReservationCount());
    }

    @Test
    void cancellationReleasesEntrantsAndAllowsNewRegistration() {
        bracket.create("Cup", kit, 4);
        for (PlayerId p : List.of(a,b,c,d)) bracket.join(p);
        bracket.leave(d);
        bracket.start();
        bracket.sweep();
        bracket.cancel();
        assertFalse(availability.hasEventPlayers());
        assertEquals(0, arenas.activeReservationCount());
        bracket.create("Next", kit, 2);
        bracket.join(a);
        assertEquals(1, bracket.status().event().entrantCount());
        assertEquals(2, bracket.status().event().maxEntrants());
    }

    private void assertReleased() {
        assertFalse(availability.hasEventPlayers());
        assertEquals(0, arenas.activeReservationCount());
        assertEquals(Set.of(a,b,c,d), restored);
    }

    private PartyStatus team(PlayerId leader, PlayerId member) {
        return parties.joinParty(parties.createParty(leader).id(), member);
    }

    private KitDefinition kit(String name) {
        return new KitDefinition(new KitId(name), name, new KitInventory(List.of(), List.of(), List.of(), 0),
                List.of(), new KitRules(false, false, true, false), true);
    }

    private PlayerId player() {
        PlayerId id = new PlayerId(UUID.randomUUID());
        sessions.join(id);
        return id;
    }

    @Override public void prepareEventPlayer(PlayerId p, MatchSide side, ArenaDefinition arena, KitDefinition kit) {
        if (p.equals(fail)) throw new IllegalStateException("teleport failed");
    }
    @Override public void clearMatchState(PlayerId p) {}
    @Override public Optional<String> playerName(PlayerId p) { return Optional.empty(); }
    @Override public void send(PlayerId p, MatchMessage message) {}
    @Override public boolean isOnline(PlayerId p) { return true; }
    @Override public void restore(PlayerId p, PlayerSafetySnapshot snapshot) { restored.add(p); }
    @Override public PlayerSafetySnapshot capture(PlayerId p) {
        return new PlayerSafetySnapshot(new LocationSnapshot("world", 0, 1, 0, 0, 0),
                new InventorySnapshot(List.of(), List.of(), List.of(), List.of(), null, 0),
                new PlayerStatusSnapshot("SURVIVAL", 20, 20, 1, 0, 0, false, false, List.of()));
    }
}
