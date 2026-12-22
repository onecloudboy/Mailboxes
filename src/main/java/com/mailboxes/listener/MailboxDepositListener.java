package com.mailboxes.listener;

import com.mailboxes.MailboxPlugin;
import com.mailboxes.config.MailboxConfig;
import com.mailboxes.manager.MailboxManager;
import com.mailboxes.model.Mailbox;
import com.mailboxes.util.MessageUtils;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;
import java.util.UUID;

/**
 * Listens for items deposited into mailboxes by other players and delivers instant chat notifications.
 */
public class MailboxDepositListener implements Listener {

    private final MailboxPlugin plugin;
    private final MailboxManager mailboxManager;

    public MailboxDepositListener(MailboxPlugin plugin) {
        this.plugin = plugin;
        this.mailboxManager = plugin.getMailboxManager();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (mailboxManager.isEmpty() || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        Inventory topInventory = event.getView().getTopInventory();
        Optional<Mailbox> mailboxOpt = mailboxManager.getMailboxFromInventory(topInventory);
        if (mailboxOpt.isEmpty()) {
            return;
        }

        Mailbox mailbox = mailboxOpt.get();
        if (player.getUniqueId().equals(mailbox.getOwnerUuid())) {
            return;
        }

        MailboxConfig cfg = mailboxManager.getConfig();
        if (getEligibleOnlineOwner(mailbox, cfg) == null) {
            return;
        }

        InventoryAction action = event.getAction();
        Inventory clicked = event.getClickedInventory();

        if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY
                && clicked != null
                && clicked.equals(event.getView().getBottomInventory())) {
            ItemStack currentItem = event.getCurrentItem();
            if (currentItem != null && !currentItem.getType().isAir()) {
                int beforeCount = Mailbox.countItemsInInventory(topInventory);
                scheduleCountVerification(mailbox, player, beforeCount);
            }
            return;
        }

        if (clicked != null && clicked.equals(topInventory)) {
            switch (action) {
                case PLACE_ALL:
                case PLACE_ONE:
                case PLACE_SOME: {
                    int beforeCount = Mailbox.countItemsInInventory(topInventory);
                    scheduleCountVerification(mailbox, player, beforeCount);
                    break;
                }
                case SWAP_WITH_CURSOR: {
                    ItemStack cursor = event.getCursor();
                    if (cursor != null && !cursor.getType().isAir()) {
                        ItemStack current = event.getCurrentItem();
                        ItemStack beforeSlot = (current != null && !current.getType().isAir()) ? current.clone() : null;
                        scheduleSlotSwapVerification(mailbox, player, event.getSlot(), beforeSlot);
                    }
                    break;
                }
                case HOTBAR_SWAP:
                case HOTBAR_MOVE_AND_READD: {
                    int hotbarBtn = event.getHotbarButton();
                    ItemStack hotbarItem = hotbarBtn >= 0
                            ? player.getInventory().getItem(hotbarBtn)
                            : player.getInventory().getItemInOffHand();
                    if (hotbarItem != null && !hotbarItem.getType().isAir()) {
                        ItemStack current = event.getCurrentItem();
                        ItemStack beforeSlot = (current != null && !current.getType().isAir()) ? current.clone() : null;
                        scheduleSlotSwapVerification(mailbox, player, event.getSlot(), beforeSlot);
                    }
                    break;
                }
                default:
                    break;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (mailboxManager.isEmpty() || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        Inventory topInventory = event.getView().getTopInventory();
        Optional<Mailbox> mailboxOpt = mailboxManager.getMailboxFromInventory(topInventory);
        if (mailboxOpt.isEmpty()) {
            return;
        }

        Mailbox mailbox = mailboxOpt.get();
        if (player.getUniqueId().equals(mailbox.getOwnerUuid())) {
            return;
        }

        if (getEligibleOnlineOwner(mailbox, mailboxManager.getConfig()) == null) {
            return;
        }

        int topSize = topInventory.getSize();
        boolean affectsTop = false;
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                affectsTop = true;
                break;
            }
        }

        if (affectsTop) {
            int beforeCount = Mailbox.countItemsInInventory(topInventory);
            scheduleCountVerification(mailbox, player, beforeCount);
        }
    }

    private void scheduleCountVerification(Mailbox mailbox, Player depositor, int beforeCount) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!mailboxManager.isMailboxActive(mailbox)) {
                return;
            }
            Inventory liveInventory = mailbox.getInventoryIfLoaded();
            if (liveInventory == null) {
                return;
            }
            if (Mailbox.countItemsInInventory(liveInventory) > beforeCount) {
                notifyOwner(mailbox, depositor);
            }
        });
    }

    private void scheduleSlotSwapVerification(Mailbox mailbox, Player depositor, int slot, ItemStack beforeSlot) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!mailboxManager.isMailboxActive(mailbox)) {
                return;
            }
            Inventory liveInventory = mailbox.getInventoryIfLoaded();
            if (liveInventory == null || slot < 0 || slot >= liveInventory.getSize()) {
                return;
            }
            ItemStack afterSlot = liveInventory.getItem(slot);
            if (afterSlot != null && !afterSlot.getType().isAir() && !afterSlot.equals(beforeSlot)) {
                notifyOwner(mailbox, depositor);
            }
        });
    }

    private Player getEligibleOnlineOwner(Mailbox mailbox, MailboxConfig cfg) {
        UUID ownerUuid = mailbox.getOwnerUuid();
        Player owner = Bukkit.getPlayer(ownerUuid);
        if (owner == null || !owner.isOnline()) {
            return null;
        }
        if (mailboxManager.isOnCooldown(ownerUuid, cfg.cooldownSeconds())) {
            return null;
        }
        return owner;
    }

    private void notifyOwner(Mailbox mailbox, Player depositor) {
        UUID ownerUuid = mailbox.getOwnerUuid();
        Player owner = Bukkit.getPlayer(ownerUuid);
        if (owner == null || !owner.isOnline()) {
            return;
        }

        MailboxConfig cfg = mailboxManager.getConfig();
        if (!mailboxManager.canNotify(ownerUuid, cfg.cooldownSeconds())) {
            return;
        }

        String template = cfg.showSender() ? MailboxConfig.CHAT_MESSAGE_WITH_SENDER : MailboxConfig.CHAT_MESSAGE;
        String formatted = template
                .replace("%sender%", depositor.getName())
                .replace("%location%", mailbox.getPrimaryLocation().formatCoordinates());
        MessageUtils.sendColorized(owner, formatted);
        cfg.playNotificationSound(owner);
    }
}
