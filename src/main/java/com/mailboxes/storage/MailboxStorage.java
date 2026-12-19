package com.mailboxes.storage;

import com.mailboxes.model.BlockLocation;
import com.mailboxes.model.Mailbox;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Handles thread-safe, persistent YAML file storage for mailboxes.
 */
public class MailboxStorage {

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

    private void ensureFileExists() {
        if (!dataFile.exists()) {
            try {
                File parent = dataFile.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                dataFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Could not create mailboxes.yml file!", e);
            }
        }
    }

    public Map<UUID, Mailbox> loadMailboxes() {
        synchronized (saveLock) {
            ensureFileExists();
            FileConfiguration config = YamlConfiguration.loadConfiguration(dataFile);
            Map<UUID, Mailbox> mailboxes = new HashMap<>();

            ConfigurationSection section = config.getConfigurationSection("mailboxes");
            if (section == null) {
                return mailboxes;
            }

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

            plugin.getLogger().info("Loaded " + mailboxes.size() + " mailbox(es) from storage.");
            return mailboxes;
        }
    }

    public void saveMailboxes(Map<UUID, Mailbox> mailboxes, long revision) {
        synchronized (saveLock) {
            if (revision < lastSavedRevision) {
                return;
            }

            ensureFileExists();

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

            try {
                yaml.save(tempFile);
                Files.move(tempFile.toPath(), dataFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                lastSavedRevision = revision;
            } catch (IOException atomicEx) {
                try {
                    Files.move(tempFile.toPath(), dataFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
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

    public void saveMailboxes(Map<UUID, Mailbox> mailboxes) {
        saveMailboxes(mailboxes, System.nanoTime());
    }
}
