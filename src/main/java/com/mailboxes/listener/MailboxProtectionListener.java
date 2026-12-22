package com.mailboxes.listener;

import com.mailboxes.MailboxPlugin;
import com.mailboxes.config.MailboxConfig;
import com.mailboxes.manager.MailboxManager;
import com.mailboxes.model.BlockLocation;
import com.mailboxes.model.Mailbox;
import com.mailboxes.util.MessageUtils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Enforces protection on mailbox containers.
 */
public class MailboxProtectionListener implements Listener {

    private final MailboxPlugin plugin;
    private final MailboxManager mailboxManager;

    private static final BlockFace[] HORIZONTAL_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    public MailboxProtectionListener(MailboxPlugin plugin) {
        this.plugin = plugin;
        this.mailboxManager = plugin.getMailboxManager();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (mailboxManager.isEmpty()) {
            return;
        }

        Block block = event.getBlock();
        Optional<Mailbox> mailboxOpt = mailboxManager.getMailboxAt(block);

        if (mailboxOpt.isEmpty()) {
            return;
        }

        Mailbox mailbox = mailboxOpt.get();
        Player player = event.getPlayer();
        MailboxConfig cfg = mailboxManager.getConfig();

        if (player.getUniqueId().equals(mailbox.getOwnerUuid())
                || player.hasPermission("mailbox.bypass")
                || player.hasPermission("mailbox.admin")) {
            return;
        }

        if (cfg.preventBreak()) {
            event.setCancelled(true);
            OfflinePlayer owner = Bukkit.getOfflinePlayer(mailbox.getOwnerUuid());
            String ownerName = owner.getName() != null ? owner.getName() : "another player";
            MessageUtils.sendColorized(player, MailboxConfig.CANNOT_BREAK_MAILBOX.replace("%owner%", ownerName));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (mailboxManager.isEmpty()) {
            return;
        }

        Block placed = event.getBlockPlaced();
        Material type = placed.getType();

        if (type != Material.CHEST && type != Material.TRAPPED_CHEST) {
            return;
        }

        Player player = event.getPlayer();

        for (BlockFace face : HORIZONTAL_FACES) {
            Block adjacent = placed.getRelative(face);
            if (adjacent.getType() != type) {
                continue;
            }

            Optional<Mailbox> adjacentMailbox = mailboxManager.getMailboxAt(adjacent);
            if (adjacentMailbox.isEmpty()) {
                continue;
            }

            Mailbox mailbox = adjacentMailbox.get();

            if (mailbox.getSecondaryLocation() != null) {
                continue;
            }

            if (!player.getUniqueId().equals(mailbox.getOwnerUuid()) && !player.hasPermission("mailbox.admin")) {
                if (!player.isSneaking()) {
                    event.setCancelled(true);
                    MessageUtils.sendColorized(player, MailboxConfig.CANNOT_EXPAND_MAILBOX);
                    return;
                }
                continue;
            }

            BlockLocation placedLoc = BlockLocation.fromBlock(placed);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!mailboxManager.isMailboxActive(mailbox) || mailbox.getSecondaryLocation() != null) {
                    return;
                }
                if (placed.getType() == type && placed.getState() instanceof Chest chest) {
                    if (chest.getInventory() instanceof DoubleChestInventory dcInv) {
                        Location leftLoc = dcInv.getLeftSide().getLocation();
                        Location rightLoc = dcInv.getRightSide().getLocation();
                        boolean linksToMailbox = (leftLoc != null && mailbox.containsLocation(leftLoc))
                                || (rightLoc != null && mailbox.containsLocation(rightLoc));
                        if (linksToMailbox) {
                            mailboxManager.linkDoubleChestHalf(mailbox, placedLoc);
                        }
                    }
                }
            });
            break;
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (mailboxManager.isEmpty() || !mailboxManager.getConfig().preventExplosions()) {
            return;
        }

        removeMailboxBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (mailboxManager.isEmpty() || !mailboxManager.getConfig().preventExplosions()) {
            return;
        }

        removeMailboxBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (mailboxManager.isEmpty()) {
            return;
        }

        MailboxConfig cfg = mailboxManager.getConfig();
        if (!cfg.preventExplosions() && !cfg.preventBreak()) {
            return;
        }

        if (mailboxManager.getMailboxAt(event.getBlock()).isPresent()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (mailboxManager.isEmpty() || !mailboxManager.getConfig().preventPistons()) {
            return;
        }

        if (containsMailbox(event.getBlocks())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (mailboxManager.isEmpty() || !mailboxManager.getConfig().preventPistons()) {
            return;
        }

        if (containsMailbox(event.getBlocks())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperMove(InventoryMoveItemEvent event) {
        if (mailboxManager.isEmpty() || !mailboxManager.getConfig().preventHopperExtraction()) {
            return;
        }

        if (event.getDestination().getType() != InventoryType.HOPPER) {
            return;
        }

        Inventory source = event.getSource();
        InventoryType sourceType = source.getType();
        if (sourceType != InventoryType.CHEST && sourceType != InventoryType.BARREL && sourceType != InventoryType.SHULKER_BOX) {
            return;
        }

        if (mailboxManager.getMailboxFromInventory(source).isPresent()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMailboxTheft(InventoryClickEvent event) {
        if (mailboxManager.isEmpty() || !mailboxManager.getConfig().preventMailTheft()) {
            return;
        }

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        Inventory topInventory = event.getView().getTopInventory();
        Optional<Mailbox> mailboxOpt = mailboxManager.getMailboxFromInventory(topInventory);
        if (mailboxOpt.isEmpty()) {
            return;
        }

        Mailbox mailbox = mailboxOpt.get();
        if (player.getUniqueId().equals(mailbox.getOwnerUuid()) || player.hasPermission("mailbox.admin")) {
            return;
        }

        InventoryAction action = event.getAction();
        Inventory clicked = event.getClickedInventory();

        if (action == InventoryAction.COLLECT_TO_CURSOR || action == InventoryAction.UNKNOWN) {
            event.setCancelled(true);
            MessageUtils.sendColorized(player, MailboxConfig.CANNOT_TAKE_MAIL);
            return;
        }

        if (clicked != null && clicked.equals(topInventory)) {
            switch (action) {
                case PLACE_ALL:
                case PLACE_ONE:
                case PLACE_SOME:
                case NOTHING:
                    return;
                default:
                    event.setCancelled(true);
                    MessageUtils.sendColorized(player, MailboxConfig.CANNOT_TAKE_MAIL);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreakMonitor(BlockBreakEvent event) {
        if (mailboxManager.isEmpty()) {
            return;
        }
        Optional<Mailbox> mailboxOpt = mailboxManager.getMailboxAt(event.getBlock());
        if (mailboxOpt.isEmpty()) {
            return;
        }
        Mailbox mailbox = mailboxOpt.get();
        if (!mailboxManager.isMailboxActive(mailbox)) {
            return;
        }

        Player player = event.getPlayer();
        UUID ownerUuid = mailbox.getOwnerUuid();
        if (player.getUniqueId().equals(ownerUuid)) {
            mailboxManager.removeMailbox(ownerUuid);
            MessageUtils.sendColorized(player, MailboxConfig.MAILBOX_BROKEN_OWNER);
            return;
        }
        if (player.hasPermission("mailbox.bypass") || player.hasPermission("mailbox.admin")) {
            OfflinePlayer owner = Bukkit.getOfflinePlayer(ownerUuid);
            String ownerName = owner.getName() != null ? owner.getName() : "Unknown";
            MessageUtils.sendColorized(player, MailboxConfig.MAILBOX_BROKEN_ADMIN.replace("%owner%", ownerName));
            unregisterAndNotify(mailbox, MailboxManager.RemovalReason.REMOVED);
            return;
        }
        unregisterAndNotify(mailbox, MailboxManager.RemovalReason.DESTROYED);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplodeMonitor(EntityExplodeEvent event) {
        scheduleValidationForBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplodeMonitor(BlockExplodeEvent event) {
        scheduleValidationForBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityChangeBlockMonitor(EntityChangeBlockEvent event) {
        if (mailboxManager.isEmpty()) {
            return;
        }
        mailboxManager.getMailboxAt(event.getBlock()).ifPresent(this::scheduleValidation);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtendMonitor(BlockPistonExtendEvent event) {
        unregisterMailboxesInBlocks(event.getBlocks());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetractMonitor(BlockPistonRetractEvent event) {
        unregisterMailboxesInBlocks(event.getBlocks());
    }

    private void unregisterMailboxesInBlocks(List<Block> blocks) {
        if (mailboxManager.isEmpty()) {
            return;
        }
        for (Block block : blocks) {
            mailboxManager.getMailboxAt(block)
                    .ifPresent(mailbox -> unregisterAndNotify(mailbox, MailboxManager.RemovalReason.DESTROYED));
        }
    }

    private void unregisterAndNotify(Mailbox mailbox, MailboxManager.RemovalReason reason) {
        if (!mailboxManager.isMailboxActive(mailbox)) {
            return;
        }
        UUID ownerUuid = mailbox.getOwnerUuid();
        mailboxManager.removeMailbox(ownerUuid);
        mailboxManager.notifyOrQueueRemoval(ownerUuid, reason);
    }

    private void validateAndNotify(Mailbox mailbox) {
        if (mailboxManager.removeMailboxIfInvalid(mailbox)) {
            mailboxManager.notifyOrQueueRemoval(mailbox.getOwnerUuid(), MailboxManager.RemovalReason.DESTROYED);
        }
    }

    private void scheduleValidation(Mailbox mailbox) {
        if (!plugin.isEnabled() || !mailboxManager.isMailboxActive(mailbox)) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> validateAndNotify(mailbox));
    }

    private void scheduleValidationForBlocks(List<Block> blocks) {
        if (mailboxManager.isEmpty() || !plugin.isEnabled()) {
            return;
        }
        Set<Mailbox> affected = null;
        for (Block block : blocks) {
            Optional<Mailbox> mb = mailboxManager.getMailboxAt(block);
            if (mb.isPresent()) {
                if (affected == null) {
                    affected = new HashSet<>();
                }
                affected.add(mb.get());
            }
        }
        if (affected == null) {
            return;
        }
        Set<Mailbox> toValidate = affected;
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Mailbox mailbox : toValidate) {
                validateAndNotify(mailbox);
            }
        });
    }

    private void removeMailboxBlocks(List<Block> blocks) {
        blocks.removeIf(block -> mailboxManager.getMailboxAt(block).isPresent());
    }

    private boolean containsMailbox(List<Block> blocks) {
        for (Block block : blocks) {
            if (mailboxManager.getMailboxAt(block).isPresent()) {
                return true;
            }
        }
        return false;
    }
}
