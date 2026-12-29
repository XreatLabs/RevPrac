package io.github.xreatlabz.revprac.adapters.paper.matches;

import io.github.xreatlabz.revprac.adapters.paper.arenas.PaperArenaResetAdapter;
import io.github.xreatlabz.revprac.domain.players.PlayerId;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;

public final class PaperKitRulesListener implements Listener {
    private final PaperMatchPlayerAdapter players;
    private final PaperMatchLifecycleListener lifecycle;
    private final PaperArenaResetAdapter reset;

    public PaperKitRulesListener(PaperMatchPlayerAdapter players, PaperMatchLifecycleListener lifecycle,
            PaperArenaResetAdapter reset) {
        this.players = players;
        this.lifecycle = lifecycle;
        this.reset = reset;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void place(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (loadout(player) == null) return;
        var type = event.getBlockPlaced().getType();
        if (event instanceof BlockMultiPlaceEvent || event.getBlockPlaced().getState() instanceof TileState
                || !type.isOccluding() || type.hasGravity() || type == org.bukkit.Material.TNT) {
            event.setCancelled(true);
            return;
        }
        edit(player, event.getBlockReplacedState(), event);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void destroy(BlockBreakEvent event) {
        if (loadout(event.getPlayer()) == null) return;
        event.setDropItems(false);
        event.setExpToDrop(0);
        edit(event.getPlayer(), event.getBlock().getState(), event);
    }

    private void edit(Player player, BlockState original, Cancellable event) {
        var loadout = loadout(player);
        if (!loadout.kit().rules().allowBuilding() || original instanceof TileState
                || lifecycle.frozen(new PlayerId(player.getUniqueId()))
                || !PaperMatchLifecycleListener.inside(loadout, original.getLocation())) {
            event.setCancelled(true);
            return;
        }
        try {
            reset.remember(loadout.arena(), original);
        } catch (RuntimeException failure) {
            event.setCancelled(true);
            throw failure;
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void hunger(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && loadout(player) != null
                && !loadout(player).kit().rules().allowHunger() && event.getFoodLevel() < player.getFoodLevel()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void regeneration(EntityRegainHealthEvent event) {
        if (event.getEntity() instanceof Player player && loadout(player) != null
                && !loadout(player).kit().rules().allowNaturalRegeneration()
                && (event.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED
                    || event.getRegainReason() == EntityRegainHealthEvent.RegainReason.REGEN)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void drop(PlayerDropItemEvent event) {
        if (loadout(event.getPlayer()) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void pickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && loadout(player) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void open(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && loadout(player) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void emptyBucket(PlayerBucketEmptyEvent event) {
        if (loadout(event.getPlayer()) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void fillBucket(PlayerBucketFillEvent event) {
        if (loadout(event.getPlayer()) != null) event.setCancelled(true);
    }

    @EventHandler
    public void interact(PlayerInteractEvent event) {
        if (loadout(event.getPlayer()) == null) return;
        switch (event.getMaterial()) {
            case FIRE_CHARGE, FLINT_AND_STEEL, BONE_MEAL, END_CRYSTAL, ARMOR_STAND -> event.setCancelled(true);
            default -> { }
        }
    }

    private PaperMatchPlayerAdapter.Loadout loadout(Player player) {
        return players.loadout(new PlayerId(player.getUniqueId()));
    }
}
