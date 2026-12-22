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
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.Optional;
import java.util.UUID;

/**
 * Listens for player join events and alerts players if their mailbox has items waiting.
 */
public class MailboxJoinListener implements Listener {

    private final MailboxPlugin plugin;
    private final MailboxManager mailboxManager;

    public MailboxJoinListener(MailboxPlugin plugin) {
        this.plugin = plugin;
        this.mailboxManager = plugin.getMailboxManager();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID playerUuid = player.getUniqueId();
        boolean hasNotice = mailboxManager.hasPendingNotice(playerUuid);
        Optional<Mailbox> mailboxOpt = mailboxManager.getMailboxByOwner(playerUuid);

        if (!hasNotice && mailboxOpt.isEmpty()) {
            return;
        }

        long delayTicks = mailboxManager.getConfig().joinDelayTicks();

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player onlinePlayer = Bukkit.getPlayer(playerUuid);
            if (onlinePlayer == null || !onlinePlayer.isOnline()) {
                return;
            }

            MailboxManager.RemovalReason pending = mailboxManager.consumePendingNotice(playerUuid);
            if (pending != null) {
                MessageUtils.sendColorized(onlinePlayer, pending.message());
            }

            if (mailboxOpt.isEmpty()) {
                return;
            }

            Mailbox mailbox = mailboxOpt.get();
            if (!mailboxManager.isMailboxActive(mailbox)) {
                return;
            }

            mailbox.getInventoryAsync(plugin).thenAccept(inventory -> {
                Runnable checkTask = () -> {
                    if (!mailboxManager.isMailboxActive(mailbox)) {
                        return;
                    }
                    Player target = Bukkit.getPlayer(playerUuid);
                    if (target == null || !target.isOnline()) {
                        return;
                    }
                    if (mailboxManager.removeMailboxIfInvalid(mailbox)) {
                        MessageUtils.sendColorized(target, MailboxConfig.MAILBOX_DESTROYED_NOTICE);
                        return;
                    }
                    if (inventory == null || inventory.isEmpty()) {
                        return;
                    }

                    int count = Mailbox.countItemsInInventory(inventory);
                    if (count <= 0) {
                        return;
                    }

                    MailboxConfig cfg = mailboxManager.getConfig();
                    String formatted = MailboxConfig.JOIN_MESSAGE
                            .replace("%count%", String.valueOf(count))
                            .replace("%location%", mailbox.getPrimaryLocation().formatCoordinates());

                    MessageUtils.sendColorized(target, formatted);
                    cfg.playNotificationSound(target);
                };

                if (Bukkit.isPrimaryThread()) {
                    checkTask.run();
                } else if (plugin.isEnabled()) {
                    Bukkit.getScheduler().runTask(plugin, checkTask);
                }
            });
        }, delayTicks);
    }
}
