package com.mailboxes.listener;

import com.mailboxes.MailboxPlugin;
import com.mailboxes.manager.MailboxManager;
import com.mailboxes.model.Mailbox;
import com.mailboxes.util.MessageUtils;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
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
        FileConfiguration config = plugin.getConfig();
        long delayTicks = config.getLong("notifications.join-delay-ticks", 30L);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player onlinePlayer = Bukkit.getPlayer(playerUuid);
            if (onlinePlayer == null || !onlinePlayer.isOnline()) {
                return;
            }

            mailbox.getInventoryAsync().thenAccept(inventory -> {
                if (inventory == null) {
                    return;
                }

                int count = Mailbox.countItemsInInventory(inventory);
                if (count <= 0) {
                    return;
                }

                Bukkit.getScheduler().runTask(plugin, () -> {
                    Player target = Bukkit.getPlayer(playerUuid);
                    if (target == null || !target.isOnline()) {
                        return;
                    }

                    String template = config.getString("notifications.join-message",
                            "&a&l[Mailbox] &eYou have mail waiting in your mailbox! &7(&f%count%&7 items pending)");
                    String formatted = MessageUtils.colorize(template)
                            .replace("%count%", String.valueOf(count))
                            .replace("%location%", mailbox.getPrimaryLocation().formatCoordinates());

                    MessageUtils.sendColorized(target, formatted);

                    if (config.getBoolean("notifications.sound.enabled", true)) {
                        String soundName = config.getString("notifications.sound.name", "block.note_block.bell");
                        float volume = (float) config.getDouble("notifications.sound.volume", 1.0);
                        float pitch = (float) config.getDouble("notifications.sound.pitch", 1.2);
                        MessageUtils.playSound(target, soundName, volume, pitch);
                    }
                });
            });
        }, delayTicks);
    }
}
