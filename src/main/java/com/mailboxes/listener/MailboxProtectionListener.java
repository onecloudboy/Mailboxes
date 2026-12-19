package com.mailboxes.listener;

import com.mailboxes.MailboxPlugin;
import com.mailboxes.manager.MailboxManager;
import com.mailboxes.model.BlockLocation;
import com.mailboxes.model.Mailbox;
import com.mailboxes.util.MessageUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.configuration.file.FileConfiguration;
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

import java.util.Iterator;
import java.util.Optional;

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
        Block block = event.getBlock();
        Optional<Mailbox> mailboxOpt = mailboxManager.getMailboxAt(block);

        if (mailboxOpt.isEmpty()) {
            return;
        }

        Mailbox mailbox = mailboxOpt.get();
        Player player = event.getPlayer();
        FileConfiguration config = plugin.getConfig();

        if (player.getUniqueId().equals(mailbox.getOwnerUuid())) {
            mailboxManager.removeMailbox(mailbox.getOwnerUuid());
            String msg = config.getString("messages.mailbox-broken-owner", "&eYou broke your mailbox. It is no longer registered.");
            MessageUtils.sendMessage(player, msg);
            return;
        }

        if (player.hasPermission("mailbox.bypass") || player.hasPermission("mailbox.admin")) {
            mailboxManager.removeMailbox(mailbox.getOwnerUuid());
            OfflinePlayer owner = Bukkit.getOfflinePlayer(mailbox.getOwnerUuid());
            String ownerName = owner.getName() != null ? owner.getName() : "Unknown";
            String template = config.getString("messages.mailbox-broken-admin", "&eYou broke %owner%'s mailbox (Admin bypass).");
            MessageUtils.sendColorized(player, MessageUtils.colorize(template).replace("%owner%", ownerName));
            return;
        }

        if (config.getBoolean("protection.prevent-break", true)) {
            event.setCancelled(true);
            OfflinePlayer owner = Bukkit.getOfflinePlayer(mailbox.getOwnerUuid());
            String ownerName = owner.getName() != null ? owner.getName() : "another player";
            String template = config.getString("messages.cannot-break-mailbox", "&cThis is %owner%'s mailbox! You cannot break it.");
            MessageUtils.sendColorized(player, MessageUtils.colorize(template).replace("%owner%", ownerName));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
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
                    String msg = plugin.getConfig().getString("messages.cannot-expand-mailbox",
                            "&cYou cannot attach a chest to someone else's mailbox!");
                    MessageUtils.sendMessage(player, msg);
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
                        Inventory left = dcInv.getLeftSide();
                        Inventory right = dcInv.getRightSide();
                        boolean linksToMailbox = (left.getLocation() != null && mailbox.containsLocation(left.getLocation()))
                                || (right.getLocation() != null && mailbox.containsLocation(right.getLocation()));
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
        if (!plugin.getConfig().getBoolean("protection.prevent-explosions", true)) {
            return;
        }

        Iterator<Block> iterator = event.blockList().iterator();
        while (iterator.hasNext()) {
            Block block = iterator.next();
            if (mailboxManager.getMailboxAt(block).isPresent()) {
                iterator.remove();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (!plugin.getConfig().getBoolean("protection.prevent-explosions", true)) {
            return;
        }

        Iterator<Block> iterator = event.blockList().iterator();
        while (iterator.hasNext()) {
            Block block = iterator.next();
            if (mailboxManager.getMailboxAt(block).isPresent()) {
                iterator.remove();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (!plugin.getConfig().getBoolean("protection.prevent-explosions", true)
                && !plugin.getConfig().getBoolean("protection.prevent-break", true)) {
            return;
        }

        if (mailboxManager.getMailboxAt(event.getBlock()).isPresent()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!plugin.getConfig().getBoolean("protection.prevent-pistons", true)) {
            return;
        }

        for (Block block : event.getBlocks()) {
            if (mailboxManager.getMailboxAt(block).isPresent()) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!plugin.getConfig().getBoolean("protection.prevent-pistons", true)) {
            return;
        }

        for (Block block : event.getBlocks()) {
            if (mailboxManager.getMailboxAt(block).isPresent()) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperMove(InventoryMoveItemEvent event) {
        if (mailboxManager.isEmpty() || !plugin.getConfig().getBoolean("protection.prevent-hopper-extraction", true)) {
            return;
        }

        if (event.getDestination().getType() != InventoryType.HOPPER) {
            return;
        }

        InventoryType sourceType = event.getSource().getType();
        if (sourceType != InventoryType.CHEST && sourceType != InventoryType.BARREL && sourceType != InventoryType.SHULKER_BOX) {
            return;
        }

        if (mailboxManager.getMailboxFromInventory(event.getSource()).isPresent()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMailboxTheft(InventoryClickEvent event) {
        if (!plugin.getConfig().getBoolean("protection.prevent-mail-theft", false)) {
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
            sendCannotTakeMail(player);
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
                    sendCannotTakeMail(player);
            }
        }
    }

    private void sendCannotTakeMail(Player player) {
        String msg = plugin.getConfig().getString("messages.cannot-take-mail",
                "&cYou can only deposit mail into this container, not take items out!");
        MessageUtils.sendMessage(player, msg);
    }
}
