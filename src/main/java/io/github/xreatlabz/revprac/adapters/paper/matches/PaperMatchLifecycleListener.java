package io.github.xreatlabz.revprac.adapters.paper.matches;

import io.github.xreatlabz.revprac.application.matches.EventFightService;
import io.github.xreatlabz.revprac.application.matches.MatchLifecycleService;
import io.github.xreatlabz.revprac.domain.matches.MatchState;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import io.github.xreatlabz.revprac.ports.matches.MatchRepository;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.projectiles.ProjectileSource;

public final class PaperMatchLifecycleListener implements Listener {

    private final MatchLifecycleService matchLifecycleService;
    private final MatchRepository matchRepository;
    private final PaperMatchPlayerAdapter matchPlayerAdapter;

    private final Plugin plugin;
    private final EventFightService fights;
    private final Set<PlayerId> dying = new HashSet<>();

    public PaperMatchLifecycleListener(MatchLifecycleService matchLifecycleService, MatchRepository matchRepository,
            PaperMatchPlayerAdapter matchPlayerAdapter, Plugin plugin, EventFightService fights) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.fights = fights;
        this.matchLifecycleService = Objects.requireNonNull(matchLifecycleService, "matchLifecycleService");
        this.matchRepository = Objects.requireNonNull(matchRepository, "matchRepository");
        this.matchPlayerAdapter = Objects.requireNonNull(matchPlayerAdapter, "matchPlayerAdapter");
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Objects.requireNonNull(event, "event");
        PlayerId playerId = new PlayerId(event.getPlayer().getUniqueId());
        if (!hasActiveMatch(playerId) && !eventFighter(playerId)) {
            return;
        }

        event.getDrops().clear();
        event.setDroppedExp(0);
        event.setShouldDropExperience(false);
        event.setKeepInventory(true);
        event.setKeepLevel(true);
        event.setNewExp(0);
        event.setNewLevel(0);
        event.setNewTotalExp(0);

        // A dying player cannot teleport. Let Paper finish reviving before restoring the snapshot.
        event.setCancelled(true);
        event.setReviveHealth(1);
        if (!dying.add(playerId)) return;
        var original = matchPlayerAdapter.loadout(playerId);
        Runnable finish = () -> {
            if (!dying.remove(playerId) || matchPlayerAdapter.loadout(playerId) != original) return;
            if (eventFighter(playerId)) fights.eliminate(playerId);
            else if (hasActiveMatch(playerId)) matchLifecycleService.completeByDeath(playerId);
        };
        plugin.getServer().getScheduler().runTask(plugin, finish);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerQuit(PlayerQuitEvent event) {
        PlayerId id = new PlayerId(event.getPlayer().getUniqueId());
        dying.remove(id);
        matchLifecycleService.handleQuit(id);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition()) {
            return;
        }
        PlayerId id = new PlayerId(event.getPlayer().getUniqueId());
        var loadout = matchPlayerAdapter.loadout(id);
        if (!frozen(id) && (loadout == null || inside(loadout, event.getTo()))) {
            return;
        }
        event.setTo(event.getFrom());
        event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        PlayerId id = new PlayerId(player.getUniqueId());
        if (matchPlayerAdapter.isSpectator(id) || frozen(id)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        Player attacker = resolveDamagingPlayer(event);
        if (attacker == null) {
            return;
        }
        PlayerId source = new PlayerId(attacker.getUniqueId());
        if (matchPlayerAdapter.isSpectator(source) || frozen(source)) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getEntity() instanceof Player victim)) return;
        PlayerId target = new PlayerId(victim.getUniqueId());
        if (source.equals(target)) return;
        if (eventFighter(source) || eventFighter(target)) {
            if (!fights.opponents(source, target)) event.setCancelled(true);
        } else if (hasActiveMatch(source) || hasActiveMatch(target)) {
            if (matchRepository.findByPlayer(source).filter(m -> m.participants().contains(target)).isEmpty()) {
                event.setCancelled(true);
            }
        }
    }

    private boolean eventFighter(PlayerId id) {
        return fights != null && fights.fighting(id);
    }

    boolean frozen(PlayerId id) {
        return dying.contains(id) || matchPlayerAdapter.isCountdownFrozen(id) || (fights != null && fights.frozen(id));
    }

    static boolean inside(PaperMatchPlayerAdapter.Loadout loadout, org.bukkit.Location location) {
        var bounds = loadout.arena().bounds();
        return location.getWorld().getKey().asString().equals(bounds.worldKey())
                && location.getBlockX() >= bounds.minX() && location.getBlockX() <= bounds.maxX()
                && location.getBlockY() >= bounds.minY() && location.getBlockY() <= bounds.maxY()
                && location.getBlockZ() >= bounds.minZ() && location.getBlockZ() <= bounds.maxZ();
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(org.bukkit.event.player.PlayerTeleportEvent event) {
        var loadout = matchPlayerAdapter.loadout(new PlayerId(event.getPlayer().getUniqueId()));
        if (loadout != null && !inside(loadout, event.getTo())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        PlayerId id = new PlayerId(event.getPlayer().getUniqueId());
        if (matchPlayerAdapter.isSpectator(id) || frozen(id)) {
            event.setCancelled(true);
        }
    }

    private boolean hasActiveMatch(PlayerId playerId) {
        return matchRepository.findByPlayer(playerId)
                .filter(match -> match.state() != MatchState.COMPLETED)
                .isPresent();
    }

    private Player resolveDamagingPlayer(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player) {
            return player;
        }
        if (event.getDamager() instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Player player) {
                return player;
            }
        }
        return null;
    }
}
