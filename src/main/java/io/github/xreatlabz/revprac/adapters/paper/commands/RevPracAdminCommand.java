package io.github.xreatlabz.revprac.adapters.paper.commands;

import io.github.xreatlabz.revprac.adapters.paper.chat.Chat;
import io.github.xreatlabz.revprac.adapters.paper.kits.PaperKitLoadoutAdapter;
import io.github.xreatlabz.revprac.application.operations.AuditEntry;
import io.github.xreatlabz.revprac.application.operations.OperationalMetricsSnapshot;
import io.github.xreatlabz.revprac.application.operations.RegistryReloadResult;
import io.github.xreatlabz.revprac.application.operations.StaffDiagnostics;
import io.github.xreatlabz.revprac.application.operations.StaffOperationsService;
import io.github.xreatlabz.revprac.bootstrap.BootstrapRuntime;
import io.github.xreatlabz.revprac.domain.arenas.ArenaCuboid;
import io.github.xreatlabz.revprac.domain.arenas.ArenaDefinition;
import io.github.xreatlabz.revprac.domain.arenas.ArenaId;
import io.github.xreatlabz.revprac.domain.arenas.ArenaSpawnPoint;
import io.github.xreatlabz.revprac.domain.kits.KitDefinition;
import io.github.xreatlabz.revprac.domain.kits.KitId;
import io.github.xreatlabz.revprac.domain.kits.KitRules;
import io.github.xreatlabz.revprac.domain.seasons.Season;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class RevPracAdminCommand implements CommandExecutor {

    static final String ADMIN_PERMISSION = "revprac.admin";

    private final BootstrapRuntime runtime;
    private final PaperKitLoadoutAdapter kitLoadoutAdapter;
    private final ReentrantLock persistenceLock;
    private final PersistenceHooks persistenceHooks;

    public RevPracAdminCommand(BootstrapRuntime runtime, PaperKitLoadoutAdapter kitLoadoutAdapter) {
        this(runtime, kitLoadoutAdapter, PersistenceHooks.NO_OP);
    }

    RevPracAdminCommand(BootstrapRuntime runtime, PaperKitLoadoutAdapter kitLoadoutAdapter, PersistenceHooks persistenceHooks) {
        this.runtime = Objects.requireNonNull(runtime, "runtime");
        this.kitLoadoutAdapter = Objects.requireNonNull(kitLoadoutAdapter, "kitLoadoutAdapter");
        this.persistenceHooks = Objects.requireNonNull(persistenceHooks, "persistenceHooks");
        this.persistenceLock = new ReentrantLock();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(args, "args");

        if (!sender.hasPermission(ADMIN_PERMISSION)) {
            Chat.send(sender, "error.permission");
            return true;
        }

        try {
            if (args.length == 4 && args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("setspawn")) {
                return setSpawn(requirePlayer(sender, "/revprac arena setspawn"), new ArenaId(args[2]), args[3]);
            }
            if (args.length >= 2 && args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("create")) {
                return handleArenaCreate(sender, args);
            }
            if (args.length >= 2 && args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("save")) {
                return handleKitSave(sender, args);
            }
            if (args.length >= 1 && args[0].equalsIgnoreCase("status")) {
                return handleStatus(sender, args);
            }
            if (args.length >= 1 && args[0].equalsIgnoreCase("metrics")) {
                return handleMetrics(sender, args);
            }
            if (args.length >= 1 && args[0].equalsIgnoreCase("integrations")) {
                return handleIntegrations(sender, args);
            }
            if (args.length >= 1 && args[0].equalsIgnoreCase("audit")) {
                return handleAudit(sender, args);
            }
            if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
                if (args.length == 2 && args[1].equalsIgnoreCase("messages")
                        && command instanceof PluginCommand registered && registered.getPlugin() instanceof JavaPlugin plugin) {
                    Chat.send(sender, Chat.reload(plugin) ? "admin.messages-reloaded" : "admin.messages-invalid");
                    return true;
                }
                return handleReload(sender, args);
            }
            if (args.length >= 1 && (args[0].equalsIgnoreCase("season") || args[0].equalsIgnoreCase("seasons"))) {
                return handleSeason(sender, args);
            }
        } catch (IllegalArgumentException | IllegalStateException exception) {
            Chat.error(sender, exception.getMessage());
            return true;
        }

        Chat.usage(sender, "/revprac arena create <id> <radius>", "/revprac arena setspawn <id> <1|2>",
                "/revprac kit save <id> [flags]", "/revprac status", "/revprac metrics", "/revprac integrations",
                "/revprac audit [limit]", "/revprac reload registries", "/revprac reload messages", "/revprac season list");
        return true;
    }

    private boolean handleArenaCreate(CommandSender sender, String[] args) {
        if (args.length != 4) {
            Chat.usage(sender, "/revprac arena create <id> <radius>");
            return true;
        }

        Player player = requirePlayer(sender, "/revprac arena create");
        int radius = parseRadius(args[3]);
        Location location = player.getLocation();
        String worldKey = player.getWorld().getKey().asString();
        ArenaSpawnPoint spawn = new ArenaSpawnPoint(
                worldKey,
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getYaw(),
                location.getPitch());
        ArenaDefinition arenaDefinition = new ArenaDefinition(
                new ArenaId(args[2]),
                args[2],
                new ArenaCuboid(
                        worldKey,
                        location.getBlockX() - radius,
                        location.getBlockY() - 8,
                        location.getBlockZ() - radius,
                        location.getBlockX() + radius,
                        location.getBlockY() + 8,
                        location.getBlockZ() + radius),
                spawn,
                new ArenaSpawnPoint(worldKey, spawn.x() + Math.min(radius, 2), spawn.y(), spawn.z(), 90, 0),
                true);

        persistenceLock.lock();
        try {
            List<ArenaDefinition> stagedArenas = stageArenaDefinitions(arenaDefinition);
            persistenceHooks.afterArenaStage(arenaDefinition, stagedArenas);
            saveArenas(stagedArenas);
            runtime.arenaRegistryService().register(arenaDefinition);
        } finally {
            persistenceLock.unlock();
        }
        Chat.send(sender, "admin.arena", Map.of("arena", arenaDefinition.id().value()));
        return true;
    }

    private boolean setSpawn(Player player, ArenaId id, String side) {
        if (!side.equals("1") && !side.equals("2")) {
            throw new IllegalArgumentException("Choose spawn 1 or 2.");
        }
        Location location = player.getLocation();
        ArenaSpawnPoint point = new ArenaSpawnPoint(player.getWorld().getKey().asString(),
                location.getX(), location.getY(), location.getZ(), location.getYaw(), location.getPitch());
        persistenceLock.lock();
        try {
            var registry = runtime.arenaRegistryService();
            if (registry.activeReservationCount() > 0) {
                throw new IllegalStateException("Cannot edit spawns during a match.");
            }
            List<ArenaDefinition> arenas = new ArrayList<>(registry.arenas());
            ArenaDefinition arena = arenas.stream().filter(a -> a.id().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown arena."));
            arenas.set(arenas.indexOf(arena), new ArenaDefinition(id, arena.displayName(), arena.bounds(),
                    side.equals("1") ? point : arena.spawnOne(), side.equals("2") ? point : arena.spawnTwo(),
                    arena.enabled()));
            saveArenas(arenas);
            registry.replaceAll(arenas);
        } finally {
            persistenceLock.unlock();
        }
        Chat.send(player, "admin.spawn", Map.of("side", side, "arena", id.value()));
        return true;
    }

    private boolean handleKitSave(CommandSender sender, String[] args) {
        if (args.length < 3) {
            Chat.usage(sender, "/revprac kit save <id> [flags]");
            Chat.send(sender, "admin.flags");
            return true;
        }

        Player player = requirePlayer(sender, "/revprac kit save");
        List<String> flags = List.of(args).subList(3, args.length);
        if (!List.of("build", "ranked", "hunger", "no-regen").containsAll(flags)) {
            throw new IllegalArgumentException("Kit options: build ranked hunger no-regen");
        }
        KitDefinition kitDefinition = kitLoadoutAdapter.capture(
                player,
                new KitId(args[2]),
                args[2],
                new KitRules(flags.contains("build"), flags.contains("hunger"),
                        !flags.contains("no-regen"), flags.contains("ranked")),
                true);

        persistenceLock.lock();
        try {
            List<KitDefinition> stagedKits = stageKitDefinitions(kitDefinition);
            persistenceHooks.afterKitStage(kitDefinition, stagedKits);
            saveKits(stagedKits);
            runtime.kitRegistryService().register(kitDefinition);
        } finally {
            persistenceLock.unlock();
        }
        Chat.send(sender, "admin.kit", Map.of("kit", kitDefinition.id().value()));
        return true;
    }

    private boolean handleStatus(CommandSender sender, String[] args) {
        if (args.length != 1) {
            Chat.usage(sender, "/revprac status");
            return true;
        }

        StaffDiagnostics d = operations().diagnostics();
        Chat.send(sender, "admin.status", Map.of(
                "season", d.activeSeasonId(), "storage", d.storageBackend(), "arenas", d.arenaCount(),
                "kits", d.kitCount(), "reserved", d.arenaReservationCount(), "queued", d.activeQueueTicketCount(),
                "matches", d.activeMatchCount(), "requests", d.pendingDuelRequestCount(), "events", d.metrics().publishedEvents()));
        return true;
    }

    private boolean handleMetrics(CommandSender sender, String[] args) {
        if (args.length != 1) {
            Chat.usage(sender, "/revprac metrics");
            return true;
        }

        OperationalMetricsSnapshot metrics = operations().diagnostics().metrics();
        Chat.send(sender, "admin.metrics", Map.of("events", metrics.publishedEvents(),
                "requests", metrics.duelRequestsCreated(), "completed", metrics.matchesCompleted(),
                "cleaned", metrics.matchesTornDown()));
        return true;
    }

    private boolean handleIntegrations(CommandSender sender, String[] args) {
        if (args.length != 1) {
            Chat.usage(sender, "/revprac integrations");
            return true;
        }

        Component list = Chat.message("admin.integrations");
        for (var status : operations().diagnostics().integrations()) {
            list = list.append(Chat.message("admin.integration", Map.of("plugin", status.pluginName(),
                    "type", status.type().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '),
                    "status", Chat.message(status.present() ? "admin.detected" : "admin.missing"))));
        }
        Chat.send(sender, list);
        return true;
    }

    private boolean handleAudit(CommandSender sender, String[] args) {
        if (args.length > 2) {
            Chat.usage(sender, "/revprac audit [limit]");
            return true;
        }

        int limit = args.length == 2 ? parseLimit(args[1]) : 5;
        List<AuditEntry> entries = operations().recentAudit(limit);
        if (entries.isEmpty()) {
            Chat.send(sender, "admin.audit-empty");
            return true;
        }
        Chat.send(sender, "admin.audit");
        for (AuditEntry entry : entries) {
            Chat.send(sender, "admin.audit-entry", Map.of("action", entry.action().replace('.', ' '),
                    "actor", entry.actor(), "time", Chat.time(entry.occurredAt())));
        }
        return true;
    }

    private boolean handleReload(CommandSender sender, String[] args) {
        if (args.length != 2 || !args[1].equalsIgnoreCase("registries")) {
            Chat.usage(sender, "/revprac reload registries", "/revprac reload messages");
            return true;
        }

        RegistryReloadResult result = operations().reloadRegistries(actor(sender));
        Chat.send(sender, "admin.reloaded", Map.of("arenas", result.arenaCount(), "kits", result.kitCount()));
        return true;
    }

    private boolean handleSeason(CommandSender sender, String[] args) {
        if (args.length == 2 && args[1].equalsIgnoreCase("list")) {
            Component list = Chat.message("admin.seasons");
            for (Season season : operations().seasons()) {
                list = list.append(Chat.message("admin.season", Map.of("season", season.id().value(),
                        "active", season.active() ? Chat.message("admin.active") : Component.empty())));
            }
            Chat.send(sender, list);
            return true;
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("create")) {
            Season created = operations().createSeason(actor(sender), args[2]);
            Chat.send(sender, "admin.created", Map.of("season", created.id().value()));
            return true;
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("activate")) {
            Season activated = operations().activateSeason(actor(sender), args[2]);
            Chat.send(sender, "admin.activated", Map.of("season", activated.id().value()));
            return true;
        }
        Chat.usage(sender, "/revprac season list", "/revprac season create <id>", "/revprac season activate <id>");
        return true;
    }

    private Player requirePlayer(CommandSender sender, String usagePrefix) {
        if (sender instanceof Player player) {
            return player;
        }
        throw new IllegalArgumentException("Only players can use " + usagePrefix + ".");
    }

    private static int parseRadius(String rawRadius) {
        final int radius;
        try {
            radius = Integer.parseInt(rawRadius);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Radius must be an integer from 1 to 256.", exception);
        }

        if (radius < 1 || radius > 256) {
            throw new IllegalArgumentException("Radius must be an integer from 1 to 256.");
        }
        return radius;
    }

    private static int parseLimit(String rawLimit) {
        final int limit;
        try {
            limit = Integer.parseInt(rawLimit);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Limit must be an integer from 1 to 100.", exception);
        }

        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Limit must be an integer from 1 to 100.");
        }
        return limit;
    }

    private StaffOperationsService operations() {
        StaffOperationsService operations = runtime.staffOperationsService();
        if (operations == null) {
            throw new IllegalStateException("staff operations are not available");
        }
        return operations;
    }

    private static String actor(CommandSender sender) {
        return sender.getName();
    }

    private List<ArenaDefinition> stageArenaDefinitions(ArenaDefinition arenaDefinition) {
        List<ArenaDefinition> currentArenas = runtime.arenaRegistryService().arenas();
        if (currentArenas.stream().anyMatch(existingArena -> existingArena.id().equals(arenaDefinition.id()))) {
            throw new IllegalArgumentException("Arena already exists: " + arenaDefinition.id().value());
        }

        List<ArenaDefinition> stagedArenas = new ArrayList<>(currentArenas);
        stagedArenas.add(arenaDefinition);
        return List.copyOf(stagedArenas);
    }

    private List<KitDefinition> stageKitDefinitions(KitDefinition kitDefinition) {
        List<KitDefinition> currentKits = runtime.kitRegistryService().kits();
        if (currentKits.stream().anyMatch(existingKit -> existingKit.id().equals(kitDefinition.id()))) {
            throw new IllegalArgumentException("Kit already exists: " + kitDefinition.id().value());
        }

        List<KitDefinition> stagedKits = new ArrayList<>(currentKits);
        stagedKits.add(kitDefinition);
        return List.copyOf(stagedKits);
    }

    private void saveArenas(List<ArenaDefinition> stagedArenas) {
        try {
            runtime.arenaRegistryFiles().save(stagedArenas);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to save arenas.yml.", exception);
        }
    }

    private void saveKits(List<KitDefinition> stagedKits) {
        try {
            runtime.kitRegistryFiles().save(stagedKits);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to save kits.yml.", exception);
        }
    }

    interface PersistenceHooks {

        PersistenceHooks NO_OP = new PersistenceHooks() {};

        default void afterArenaStage(ArenaDefinition arenaDefinition, List<ArenaDefinition> stagedArenas) {}

        default void afterKitStage(KitDefinition kitDefinition, List<KitDefinition> stagedKits) {}
    }
}
