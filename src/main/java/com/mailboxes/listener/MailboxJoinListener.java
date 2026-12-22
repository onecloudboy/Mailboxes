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
        Optional<Mailbox> mailboxOpt = mailboxManager.getMailboxByOwner(playerUuid);

        if (mailboxOpt.isEmpty()) {
            return;
        }

        Mailbox mailbox = mailboxOpt.get();
        long delayTicks = mailboxManager.getConfig().joinDelayTicks();

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!mailboxManager.isMailboxActive(mailbox)) {
                return;
            }
            Player onlinePlayer = Bukkit.getPlayer(playerUuid);
            if (onlinePlayer == null || !onlinePlayer.isOnline()) {
                return;
            }

            mailbox.getInventoryAsync(plugin).thenAccept(inventory -> {
                if (inventory == null || !mailboxManager.isMailboxActive(mailbox) || inventory.isEmpty()) {
                    return;
                }

                int count = Mailbox.countItemsInInventory(inventory);
                if (count <= 0) {
                    return;
                }

                Runnable notifyTask = () -> {
                    if (!mailboxManager.isMailboxActive(mailbox)) {
                        return;
                    }
                    Player target = Bukkit.getPlayer(playerUuid);
                    if (target == null || !target.isOnline()) {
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
                    notifyTask.run();
                } else {
                    Bukkit.getScheduler().runTask(plugin, notifyTask);
                }
            });
        }, delayTicks);
    }
}
