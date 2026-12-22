package com.mailboxes.storage;

import com.mailboxes.manager.MailboxManager;
import com.mailboxes.model.BlockLocation;
import com.mailboxes.model.Mailbox;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Handles thread-safe, persistent YAML file storage for mailboxes.
 */
public class MailboxStorage {

    public record StoredData(
            Map<UUID, Mailbox> mailboxes,
            Map<UUID, MailboxManager.RemovalReason> pendingNotices
    ) {}

    private final Plugin plugin;
    private final File dataFile;
    private final File tempFile;
    private final Object saveLock = new Object();
    private long lastSavedRevision = -1L;

    public MailboxStorage(Plugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "mailboxes.yml");
        this.tempFile = new File(plugin.getDataFolder(), "mailboxes.yml.tmp");
    }

    private void ensureParentDirExists() {
        File parent = dataFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
    }

    public StoredData loadData() {
        synchronized (saveLock) {
            Map<UUID, Mailbox> mailboxes = new HashMap<>();
            Map<UUID, MailboxManager.RemovalReason> pendingNotices = new HashMap<>();
            if (!dataFile.exists()) {
                return new StoredData(mailboxes, pendingNotices);
            }
            FileConfiguration config = YamlConfiguration.loadConfiguration(dataFile);

            ConfigurationSection section = config.getConfigurationSection("mailboxes");
            if (section != null) {
                for (String uuidStr : section.getKeys(false)) {
                    try {
                        UUID ownerUuid = UUID.fromString(uuidStr);
                        ConfigurationSection mbSection = section.getConfigurationSection(uuidStr);
                        if (mbSection == null) continue;

                        String world = mbSection.getString("world");
                        int x = mbSection.getInt("x");
                        int y = mbSection.getInt("y");
                        int z = mbSection.getInt("z");
                        long createdAt = mbSection.getLong("created-at", System.currentTimeMillis());

                        if (world == null) continue;

                        BlockLocation primary = new BlockLocation(world, x, y, z);
                        BlockLocation secondary = null;

                        if (mbSection.isConfigurationSection("secondary")) {
                            ConfigurationSection secSection = mbSection.getConfigurationSection("secondary");
                            if (secSection != null) {
                                String secWorld = secSection.getString("world", world);
                                int secX = secSection.getInt("x");
                                int secY = secSection.getInt("y");
                                int secZ = secSection.getInt("z");
                                secondary = new BlockLocation(secWorld, secX, secY, secZ);
                            }
                        }

                        Mailbox mailbox = new Mailbox(ownerUuid, primary, secondary, createdAt);
                        mailboxes.put(ownerUuid, mailbox);
                    } catch (IllegalArgumentException e) {
                        plugin.getLogger().warning("Skipping invalid UUID key in mailboxes.yml: " + uuidStr);
                    }
                }
            }

            ConfigurationSection noticeSection = config.getConfigurationSection("pending-notices");
            if (noticeSection != null) {
                for (String uuidStr : noticeSection.getKeys(false)) {
                    try {
                        UUID ownerUuid = UUID.fromString(uuidStr);
                        String rawReason = noticeSection.getString(uuidStr);
                        if (rawReason == null) continue;
                        pendingNotices.put(ownerUuid, MailboxManager.RemovalReason.valueOf(rawReason.toUpperCase(Locale.ROOT)));
                    } catch (IllegalArgumentException e) {
                        plugin.getLogger().warning("Skipping invalid pending notice in mailboxes.yml: " + uuidStr);
                    }
                }
            }

            plugin.getLogger().info("Loaded " + mailboxes.size() + " mailbox(es) from storage.");
            return new StoredData(mailboxes, pendingNotices);
        }
    }

    public void saveMailboxes(
            Map<UUID, Mailbox> mailboxes,
            Map<UUID, MailboxManager.RemovalReason> pendingNotices,
            long revision
    ) {
        synchronized (saveLock) {
            if (revision <= lastSavedRevision) {
                return;
            }

            ensureParentDirExists();

            YamlConfiguration yaml = new YamlConfiguration();

            for (Map.Entry<UUID, Mailbox> entry : mailboxes.entrySet()) {
                String path = "mailboxes." + entry.getKey().toString();
                Mailbox mb = entry.getValue();

                yaml.set(path + ".world", mb.getPrimaryLocation().getWorldName());
                yaml.set(path + ".x", mb.getPrimaryLocation().getX());
                yaml.set(path + ".y", mb.getPrimaryLocation().getY());
                yaml.set(path + ".z", mb.getPrimaryLocation().getZ());
                yaml.set(path + ".created-at", mb.getCreatedAt());

                BlockLocation sec = mb.getSecondaryLocation();
                if (sec != null) {
                    String secPath = path + ".secondary";
                    yaml.set(secPath + ".world", sec.getWorldName());
                    yaml.set(secPath + ".x", sec.getX());
                    yaml.set(secPath + ".y", sec.getY());
                    yaml.set(secPath + ".z", sec.getZ());
                }
            }

            for (Map.Entry<UUID, MailboxManager.RemovalReason> entry : pendingNotices.entrySet()) {
                yaml.set("pending-notices." + entry.getKey(), entry.getValue().name());
            }

            try {
                yaml.save(tempFile);
                try {
                    Files.move(tempFile.toPath(), dataFile.toPath(),
                            StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException atomicEx) {
                    Files.move(tempFile.toPath(), dataFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                lastSavedRevision = revision;
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to save mailboxes.yml!", e);
                try {
                    Files.deleteIfExists(tempFile.toPath());
                } catch (IOException ignored) {
                }
            }
        }
    }
}
