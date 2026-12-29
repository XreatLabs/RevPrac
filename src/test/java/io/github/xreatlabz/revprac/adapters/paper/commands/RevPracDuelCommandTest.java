package io.github.xreatlabz.revprac.adapters.paper.commands;

import static io.github.xreatlabz.revprac.adapters.paper.commands.ChatAssertions.nextText;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.xreatlabz.revprac.adapters.storage.InMemoryArenaRegistryRepository;
import io.github.xreatlabz.revprac.adapters.storage.InMemoryDuelRequestRepository;
import io.github.xreatlabz.revprac.adapters.storage.InMemoryKitRegistryRepository;
import io.github.xreatlabz.revprac.adapters.storage.InMemoryMatchRepository;
import io.github.xreatlabz.revprac.adapters.storage.InMemoryMatchSettlementRepository;
import io.github.xreatlabz.revprac.adapters.storage.InMemoryPendingRestorationRepository;
import io.github.xreatlabz.revprac.adapters.storage.InMemoryPlayerSessionRepository;
import io.github.xreatlabz.revprac.adapters.storage.InMemoryQueueTicketRepository;
import io.github.xreatlabz.revprac.application.arenas.ArenaRegistryService;
import io.github.xreatlabz.revprac.application.kits.KitRegistryService;
import io.github.xreatlabz.revprac.application.matches.DuelRequestService;
import io.github.xreatlabz.revprac.application.matches.MatchLifecycleService;
import io.github.xreatlabz.revprac.application.matches.MatchSettlementService;
import io.github.xreatlabz.revprac.application.matches.RematchService;
import io.github.xreatlabz.revprac.application.players.PlayerSessionService;
import io.github.xreatlabz.revprac.application.queues.PlayerAvailabilityService;
import io.github.xreatlabz.revprac.domain.arenas.ArenaCuboid;
import io.github.xreatlabz.revprac.domain.arenas.ArenaDefinition;
import io.github.xreatlabz.revprac.domain.arenas.ArenaId;
import io.github.xreatlabz.revprac.domain.arenas.ArenaReservationId;
import io.github.xreatlabz.revprac.domain.arenas.ArenaSpawnPoint;
import io.github.xreatlabz.revprac.domain.kits.KitDefinition;
import io.github.xreatlabz.revprac.domain.kits.KitId;
import io.github.xreatlabz.revprac.domain.kits.KitInventory;
import io.github.xreatlabz.revprac.domain.kits.KitRules;
import io.github.xreatlabz.revprac.domain.matches.DuelRequest;
import io.github.xreatlabz.revprac.domain.matches.DuelRequestState;
import io.github.xreatlabz.revprac.domain.matches.Match;
import io.github.xreatlabz.revprac.domain.matches.MatchOrigin;
import io.github.xreatlabz.revprac.domain.matches.MatchOutcome;
import io.github.xreatlabz.revprac.domain.matches.MatchParticipants;
import io.github.xreatlabz.revprac.domain.matches.MatchRuleset;
import io.github.xreatlabz.revprac.domain.matches.MatchState;
import io.github.xreatlabz.revprac.domain.players.InventorySnapshot;
import io.github.xreatlabz.revprac.domain.players.LocationSnapshot;
import io.github.xreatlabz.revprac.domain.players.PlayerContext;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import io.github.xreatlabz.revprac.domain.players.PlayerSafetySnapshot;
import io.github.xreatlabz.revprac.domain.players.PlayerStatusSnapshot;
import io.github.xreatlabz.revprac.ports.arenas.ArenaResetPort;
import io.github.xreatlabz.revprac.ports.matches.MatchPlayerPort;
import io.github.xreatlabz.revprac.ports.players.PlayerStatePort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

final class RevPracDuelCommandTest {

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void commandRequiresPlayerSenderAndDuelPermission() {
        Harness harness = new Harness();

        harness.command.onCommand(harness.server.getConsoleSender(), command(), "duel", new String[] {"forfeit"});
        assertEquals("! Only players can use /duel.", nextText(harness.server.getConsoleSender()));

        harness.command.onCommand(harness.requester, command(), "duel", new String[] {"target", "arena-one", "nodebuff"});
        assertEquals("! You do not have permission to use this command.", nextText(harness.requester));
    }

    @Test
    void duelRequestValidatesUsageLookupArenaAndKit() {
        Harness harness = new Harness();
        harness.requester.setOp(true);

        harness.command.onCommand(harness.requester, command(), "duel", new String[] {"target", "arena-one"});
        assertEquals(
                "RevPrac  ›  Command help\n  /duel <player> <arena> <kit>\n  /duel request <player> <arena> <kit>",
                nextText(harness.requester));

        harness.command.onCommand(harness.requester, command(), "duel", new String[] {"missing", "arena-one", "nodebuff"});
        assertEquals("! Player not found: missing.", nextText(harness.requester));

        harness.command.onCommand(harness.requester, command(), "duel", new String[] {"target", "missing-arena", "nodebuff"});
        assertEquals("! Unknown arena: missing-arena.", nextText(harness.requester));

        harness.command.onCommand(harness.requester, command(), "duel", new String[] {"target", "arena-one", "missing-kit"});
        assertEquals("! Unknown kit: missing-kit.", nextText(harness.requester));
    }

    @Test
    void duelRequestUsesTheApplicationService() {
        Harness harness = new Harness();
        harness.requester.setOp(true);

        harness.command.onCommand(harness.requester, command(), "duel", new String[] {"target", "arena-one", "nodebuff"});

        assertEquals("✓ Sent duel request to target  •  [Cancel]", nextText(harness.requester));
        DuelRequest created = harness.requestRepository.findAll().stream().findFirst().orElseThrow();
        assertEquals(DuelRequestState.PENDING, created.state());
        Component invite = harness.target.nextComponentMessage();
        assertEquals("RevPrac  ›  Duel request\n  requester challenged you  •  30s"
                + "\n  Kit nodebuff  •  Arena arena-one\n  [Accept]  [Decline]",
                PlainTextComponentSerializer.plainText().serialize(invite));
        var buttons = invite.children().stream().filter(child -> child.clickEvent() != null).toList();
        assertEquals(List.of(ClickEvent.runCommand("/duel accept requester"), ClickEvent.runCommand("/duel deny requester")),
                buttons.stream().map(Component::clickEvent).toList());
        assertTrue(buttons.stream().allMatch(button -> button.hoverEvent() != null && button.color() != null));
    }

    @Test
    void knownSubcommandsWithWrongArityShowUsageInsteadOfFallingThroughToRequestHandling() {
        Harness harness = new Harness();
        harness.requester.setOp(true);
        PlayerMock reservedNameTarget = harness.server.addPlayer("accept");
        harness.matchPlayerPort.onlinePlayers.add(new PlayerId(reservedNameTarget.getUniqueId()));

        harness.command.onCommand(
                harness.requester, command(), "duel", new String[] {"accept", "target", "arena-one"});

        assertEquals("RevPrac  ›  Command help\n  /duel accept <player>", nextText(harness.requester));
        assertTrue(harness.requestRepository.findAll().isEmpty());
    }

    @Test
    void duelRequestSupportsReservedPlayerNamesThroughExplicitRequestSubcommand() {
        Harness harness = new Harness();
        harness.requester.setOp(true);
        PlayerMock reservedNameTarget = harness.server.addPlayer("rematch");
        harness.matchPlayerPort.onlinePlayers.add(new PlayerId(reservedNameTarget.getUniqueId()));

        harness.command.onCommand(
                harness.requester,
                command(),
                "duel",
                new String[] {"request", "rematch", "arena-one", "nodebuff"});

        assertEquals("✓ Sent duel request to rematch  •  [Cancel]", nextText(harness.requester));
        DuelRequest created = harness.requestRepository.findAll().stream().findFirst().orElseThrow();
        assertEquals(new PlayerId(reservedNameTarget.getUniqueId()), created.targetId());
    }

    @Test
    void duelRematchValidatesUsageLookupAndMissingHistory() {
        Harness harness = new Harness();
        harness.requester.setOp(true);

        harness.command.onCommand(harness.requester, command(), "duel", new String[] {"rematch"});
        assertEquals("RevPrac  ›  Command help\n  /duel rematch <player>", nextText(harness.requester));

        harness.command.onCommand(harness.requester, command(), "duel", new String[] {"rematch", "missing"});
        assertEquals("! Player not found: missing.", nextText(harness.requester));

        harness.command.onCommand(harness.requester, command(), "duel", new String[] {"rematch", "target"});
        assertEquals("! No recent match together. Send a new duel request.", nextText(harness.requester));
    }

    @Test
    void duelRematchUsesTheApplicationService() {
        Harness harness = new Harness();
        harness.requester.setOp(true);
        harness.recordCompletedMatch(
                "recent-rematch",
                MatchOrigin.QUEUE_RANKED,
                harness.targetId(),
                harness.requesterId(),
                new ArenaId("arena-one"),
                new KitId("nodebuff"),
                Instant.parse("2026-05-01T11:59:50Z"));

        harness.command.onCommand(harness.requester, command(), "duel", new String[] {"rematch", "target"});

        assertEquals("✓ Sent duel request to target  •  [Cancel]", nextText(harness.requester));
        DuelRequest created = harness.requestRepository.findAll().stream().findFirst().orElseThrow();
        assertEquals(new ArenaId("arena-one"), created.arenaId());
        assertEquals(new KitId("nodebuff"), created.kitId());
    }

    @Test
    void duelAcceptUsesTheApplicationService() {
        Harness harness = new Harness();
        harness.requester.setOp(true);
        harness.target.setOp(true);
        harness.duelRequestService.request(harness.requesterId(), harness.targetId(), new ArenaId("arena-one"), new KitId("nodebuff"));

        harness.command.onCommand(harness.target, command(), "duel", new String[] {"accept", "requester"});

        assertEquals("✓ Accepted duel from requester.", nextText(harness.target));
        Match acceptedMatch = harness.matchRepository.findByPlayer(harness.requesterId()).orElseThrow();
        assertEquals("COUNTDOWN", acceptedMatch.state().name());
    }

    @Test
    void duelDenyUsesTheApplicationServiceAndReportsDenyUsage() {
        Harness harness = new Harness();
        harness.requester.setOp(true);
        harness.target.setOp(true);
        harness.duelRequestService.request(harness.requesterId(), harness.targetId(), new ArenaId("arena-one"), new KitId("nodebuff"));

        harness.command.onCommand(harness.target, command(), "duel", new String[] {"deny"});
        assertEquals("RevPrac  ›  Command help\n  /duel deny <player>", nextText(harness.target));

        harness.command.onCommand(harness.target, command(), "duel", new String[] {"deny", "requester"});

        assertEquals("✓ Declined duel from requester.", nextText(harness.target));
        assertTrue(harness.requestRepository.findAll().isEmpty());
    }

    @Test
    void duelCancelUsesTheApplicationService() {
        Harness harness = new Harness();
        harness.requester.setOp(true);
        harness.target.setOp(true);
        harness.duelRequestService.request(harness.requesterId(), harness.targetId(), new ArenaId("arena-one"), new KitId("nodebuff"));

        harness.command.onCommand(harness.requester, command(), "duel", new String[] {"cancel", "target"});

        assertEquals("✓ Cancelled duel with target.", nextText(harness.requester));
        assertTrue(harness.requestRepository.findAll().isEmpty());
    }

    @Test
    void duelSpectateAndForfeitInvokeLifecycleActions() {
        Harness harness = new Harness();
        harness.requester.setOp(true);
        harness.target.setOp(true);
        harness.spectator.setOp(true);
        harness.duelRequestService.request(
                harness.requesterId(), harness.targetId(), new ArenaId("arena-one"), new KitId("nodebuff"));
        harness.duelRequestService.accept(harness.requesterId(), harness.targetId());
        harness.matchLifecycleService.tick();
        harness.matchLifecycleService.tick();
        harness.matchLifecycleService.tick();
        harness.playerSessionService.join(harness.spectatorId());

        harness.command.onCommand(harness.spectator, command(), "duel", new String[] {"spectate", "requester"});
        assertEquals("Spectating requester  •  [Leave]", nextText(harness.spectator));
        assertEquals(PlayerContext.SPECTATOR, harness.sessionRepository.find(harness.spectatorId()).orElseThrow().context());

        harness.command.onCommand(harness.target, command(), "duel", new String[] {"forfeit"});
        assertEquals("✓ Forfeited duel.", nextText(harness.target));
        assertTrue(harness.matchRepository.findAll().isEmpty());
        assertEquals(PlayerContext.LOBBY, harness.sessionRepository.find(harness.requesterId()).orElseThrow().context());
    }

    private static Command command() {
        return new Command("duel") {
            @Override
            public boolean execute(CommandSender sender, String commandLabel, String[] args) {
                return false;
            }
        };
    }

    private static final class Harness {
        private final ServerMock server = MockBukkit.mock();
        @SuppressWarnings("unused")
        private final WorldMock world = addKeyedWorld(server, "match-world");
        private final InMemoryDuelRequestRepository requestRepository = new InMemoryDuelRequestRepository();
        private final InMemoryMatchRepository matchRepository = new InMemoryMatchRepository();
        private final InMemoryMatchSettlementRepository settlementRepository = new InMemoryMatchSettlementRepository();
        private final InMemoryQueueTicketRepository queueTicketRepository = new InMemoryQueueTicketRepository();
        private final InMemoryPlayerSessionRepository sessionRepository = new InMemoryPlayerSessionRepository();
        private final PlayerSessionService playerSessionService =
                new PlayerSessionService(sessionRepository, new InMemoryPendingRestorationRepository(), new SnapshotStatePort());
        private final ArenaRegistryService arenaRegistryService =
                new ArenaRegistryService(new InMemoryArenaRegistryRepository(), new NoOpArenaResetPort());
        private final KitRegistryService kitRegistryService = new KitRegistryService(new InMemoryKitRegistryRepository());
        private final FakeMatchPlayerPort matchPlayerPort = new FakeMatchPlayerPort();
        private final MatchLifecycleService matchLifecycleService = new MatchLifecycleService(
                matchRepository,
                playerSessionService,
                arenaRegistryService,
                kitRegistryService,
                matchPlayerPort,
                new MatchRuleset(3, 200, true),
                event -> {
                });
        private final PlayerAvailabilityService availabilityService =
                new PlayerAvailabilityService(matchRepository, requestRepository, queueTicketRepository);
        private final DuelRequestService duelRequestService = new DuelRequestService(
                requestRepository,
                matchRepository,
                arenaRegistryService,
                kitRegistryService,
                matchPlayerPort,
                matchLifecycleService,
                availabilityService,
                Clock.fixed(Instant.parse("2026-05-01T12:00:00Z"), ZoneOffset.UTC),
                Duration.ofSeconds(30),
                event -> {
                });
        private final RematchService rematchService = new RematchService(
                settlementRepository,
                duelRequestService,
                Clock.fixed(Instant.parse("2026-05-01T12:00:00Z"), ZoneOffset.UTC),
                Duration.ofSeconds(30));
        private final PlayerMock requester = server.addPlayer("requester");
        private final PlayerMock target = server.addPlayer("target");
        private final PlayerMock spectator = server.addPlayer("spectator");
        private final RevPracDuelCommand command =
                new RevPracDuelCommand(server, duelRequestService, rematchService, matchLifecycleService);

        private Harness() {
            arenaRegistryService.register(new ArenaDefinition(
                    new ArenaId("arena-one"),
                    "Arena One",
                    new ArenaCuboid("minecraft:match-world", 0, 60, 0, 20, 90, 20),
                    new ArenaSpawnPoint("minecraft:match-world", 2.0d, 70.0d, 2.0d, 0.0f, 0.0f),
                    new ArenaSpawnPoint("minecraft:match-world", 18.0d, 70.0d, 18.0d, 180.0f, 0.0f),
                    true));
            kitRegistryService.register(new KitDefinition(
                    new KitId("nodebuff"),
                    "Nodebuff",
                    new KitInventory(List.of(), List.of(), List.of(), 0),
                    List.of(),
                    new KitRules(false, false, true, false),
                    true));
            matchPlayerPort.onlinePlayers.addAll(Set.of(requesterId(), targetId(), spectatorId()));
            playerSessionService.join(requesterId());
            playerSessionService.join(targetId());
        }

        private PlayerId requesterId() {
            return new PlayerId(requester.getUniqueId());
        }

        private PlayerId targetId() {
            return new PlayerId(target.getUniqueId());
        }

        private PlayerId spectatorId() {
            return new PlayerId(spectator.getUniqueId());
        }

        private void recordCompletedMatch(
                String seed,
                MatchOrigin origin,
                PlayerId firstPlayer,
                PlayerId secondPlayer,
                ArenaId arenaId,
                KitId kitId,
                Instant completedAt) {
            Match match = new Match(
                    new io.github.xreatlabz.revprac.domain.matches.MatchId(UUID.nameUUIDFromBytes(seed.getBytes())),
                    new MatchParticipants(firstPlayer, secondPlayer),
                    arenaId,
                    kitId,
                    origin,
                    new ArenaReservationId(UUID.nameUUIDFromBytes((seed + "-reservation").getBytes())),
                    new MatchRuleset(1, 200, true),
                    MatchState.COMPLETED,
                    0,
                    10,
                    Set.of(),
                    java.util.Optional.of(MatchOutcome.win(firstPlayer, secondPlayer)),
                    java.util.Optional.of(completedAt));
            new MatchSettlementService(settlementRepository).settle(match);
        }
    }

    private static final class FakeMatchPlayerPort implements MatchPlayerPort {
        private final Set<PlayerId> onlinePlayers = new java.util.HashSet<>();

        @Override
        public boolean isOnline(PlayerId playerId) {
            return onlinePlayers.contains(playerId);
        }

        @Override
        public void prepareCombatant(
                PlayerId playerId,
                Match match,
                io.github.xreatlabz.revprac.domain.matches.MatchSide side,
                ArenaDefinition arenaDefinition,
                KitDefinition kitDefinition) {
        }

        @Override
        public void prepareSpectator(PlayerId playerId, Match match, ArenaDefinition arenaDefinition) {
        }

        @Override
        public void clearMatchState(PlayerId playerId) {
        }
    }

    private static final class SnapshotStatePort implements PlayerStatePort {

        @Override
        public PlayerSafetySnapshot capture(PlayerId playerId) {
            return new PlayerSafetySnapshot(
                    new LocationSnapshot("minecraft:match-world", 10.0d, 70.0d, 10.0d, 0.0f, 0.0f),
                    new InventorySnapshot(List.of(), List.of(), List.of(), List.of(), null, 0),
                    new PlayerStatusSnapshot("SURVIVAL", 20.0d, 20, 5.0f, 0.0f, 0, false, false, List.of()));
        }

        @Override
        public void restore(PlayerId playerId, PlayerSafetySnapshot snapshot) {
        }

        @Override
        public boolean isOnline(PlayerId playerId) {
            return true;
        }
    }

    private static final class NoOpArenaResetPort implements ArenaResetPort {

        @Override
        public void reset(ArenaDefinition arenaDefinition) {
        }
    }

    private static WorldMock addKeyedWorld(ServerMock server, String worldName) {
        WorldMock world = new KeyedWorldMock(worldName);
        server.addWorld(world);
        return world;
    }

    private static final class KeyedWorldMock extends WorldMock {

        private final NamespacedKey key;

        private KeyedWorldMock(String worldName) {
            this.key = NamespacedKey.minecraft(worldName);
            setName(worldName);
        }

        @Override
        public NamespacedKey getKey() {
            return key;
        }
    }
}
