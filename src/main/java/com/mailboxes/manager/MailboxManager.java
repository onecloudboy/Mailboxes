package com.mailboxes.manager;

import com.mailboxes.MailboxPlugin;
import com.mailboxes.config.MailboxConfig;
import com.mailboxes.model.BlockLocation;
import com.mailboxes.model.Mailbox;
import com.mailboxes.storage.MailboxStorage;
import com.mailboxes.util.MessageUtils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Player;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Core service managing mailbox instances, registration, and lookups.
 */
public class MailboxManager {

    public enum RemovalReason {
        DESTROYED,
        REMOVED;

        public String message() {
            return this == REMOVED
                    ? MailboxConfig.MAILBOX_REMOVED_NOTICE
                    : MailboxConfig.MAILBOX_DESTROYED_NOTICE;
        }
    }

    private static final int MIN_PACKED_COORD = -(1 << 25);
    private static final int MAX_PACKED_COORD = (1 << 25) - 1;
    private static final int MIN_PACKED_Y = -(1 << 11);
    private static final int MAX_PACKED_Y = (1 << 11) - 1;

    private final MailboxPlugin plugin;
    private final MailboxStorage storage;

    private final Map<UUID, Mailbox> mailboxesByOwner = new HashMap<>();
    private final Map<String, Map<Long, Mailbox>> mailboxesByWorld = new HashMap<>();
    private final Map<BlockLocation, Mailbox> overflowMailboxesByLocation = new HashMap<>();
    private final Map<UUID, Long> lastNotificationTimes = new HashMap<>();
    private final Map<UUID, RemovalReason> pendingNotices = new HashMap<>();
    private final AtomicLong saveRevision = new AtomicLong(0);
    private boolean saveQueued = false;

    private final Set<Material> allowedContainers = EnumSet.noneOf(Material.class);
    private volatile MailboxConfig config;

    public MailboxManager(MailboxPlugin plugin) {
        this.plugin = plugin;
        this.storage = new MailboxStorage(plugin);
        this.config = MailboxConfig.from(plugin.getConfig());
    }

    public MailboxConfig getConfig() {
        return config;
    }

    public void reloadConfig() {
        this.config = MailboxConfig.from(plugin.getConfig());
        reloadAllowedContainers();
        MessageUtils.clearSoundCache();
    }

    public void load() {
        reloadConfig();

        mailboxesByOwner.clear();
        mailboxesByWorld.clear();
        overflowMailboxesByLocation.clear();
        pendingNotices.clear();

        MailboxStorage.StoredData loaded = storage.loadData();
        pendingNotices.putAll(loaded.pendingNotices());
        for (Mailbox mailbox : loaded.mailboxes().values()) {
            mailboxesByOwner.put(mailbox.getOwnerUuid(), mailbox);
            putLocation(mailbox.getPrimaryLocation(), mailbox);
            BlockLocation sec = mailbox.getSecondaryLocation();
            if (sec != null) {
                putLocation(sec, mailbox);
            }
        }
    }

    public void save(boolean async) {
        if (async && plugin.isEnabled()) {
            if (saveQueued) {
                return;
            }
            saveQueued = true;
            Bukkit.getScheduler().runTask(plugin, () -> {
                saveQueued = false;
                flushSave(true);
            });
        } else {
            saveQueued = false;
            flushSave(false);
        }
    }

    private void flushSave(boolean async) {
        long revision = saveRevision.incrementAndGet();
        Map<UUID, Mailbox> snapshot = new HashMap<>(mailboxesByOwner.size());
        for (Map.Entry<UUID, Mailbox> entry : mailboxesByOwner.entrySet()) {
            Mailbox mb = entry.getValue();
            snapshot.put(entry.getKey(), new Mailbox(
                    mb.getOwnerUuid(),
                    mb.getPrimaryLocation(),
                    mb.getSecondaryLocation(),
                    mb.getCreatedAt()
            ));
        }

        Map<UUID, RemovalReason> noticesSnapshot = new HashMap<>(pendingNotices);
        if (async && plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> storage.saveMailboxes(snapshot, noticesSnapshot, revision));
        } else {
            storage.saveMailboxes(snapshot, noticesSnapshot, revision);
        }
    }

    public void reloadAllowedContainers() {
        allowedContainers.clear();
        List<String> types = plugin.getConfig().getStringList("allowed-containers");
        for (String typeName : types) {
            if (typeName == null || typeName.isEmpty()) {
                continue;
            }
            Material mat = Material.matchMaterial(typeName);
            if (mat != null) {
                allowedContainers.add(mat);
            }
        }
    }

    public boolean isContainerAllowed(Material material) {
        return allowedContainers.contains(material);
    }

    public boolean isEmpty() {
        return mailboxesByWorld.isEmpty() && overflowMailboxesByLocation.isEmpty();
    }

    public boolean isMailboxActive(Mailbox mailbox) {
        return mailbox != null && mailboxesByOwner.get(mailbox.getOwnerUuid()) == mailbox;
    }

    public Optional<Mailbox> getMailboxByOwner(UUID ownerUuid) {
        return Optional.ofNullable(mailboxesByOwner.get(ownerUuid));
    }

    private static boolean canPack(int x, int y, int z) {
        return x >= MIN_PACKED_COORD && x <= MAX_PACKED_COORD
                && z >= MIN_PACKED_COORD && z <= MAX_PACKED_COORD
                && y >= MIN_PACKED_Y && y <= MAX_PACKED_Y;
    }

    private static long packCoords(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38)
                | (((long) z & 0x3FFFFFFL) << 12)
                | ((long) y & 0xFFFL);
    }

    private void putLocation(BlockLocation loc, Mailbox mailbox) {
        if (canPack(loc.getX(), loc.getY(), loc.getZ())) {
            mailboxesByWorld
                    .computeIfAbsent(loc.getWorldKey(), ignored -> new HashMap<>())
                    .put(packCoords(loc.getX(), loc.getY(), loc.getZ()), mailbox);
        } else {
            overflowMailboxesByLocation.put(loc, mailbox);
        }
    }

    private void removeLocation(BlockLocation loc, Mailbox mailbox) {
        if (canPack(loc.getX(), loc.getY(), loc.getZ())) {
            Map<Long, Mailbox> worldMap = mailboxesByWorld.get(loc.getWorldKey());
            if (worldMap != null) {
                worldMap.remove(packCoords(loc.getX(), loc.getY(), loc.getZ()), mailbox);
                if (worldMap.isEmpty()) {
                    mailboxesByWorld.remove(loc.getWorldKey());
                }
            }
        } else {
            overflowMailboxesByLocation.remove(loc, mailbox);
        }
    }

    private Optional<Mailbox> getMailboxAt(String worldName, int x, int y, int z) {
        if (worldName == null || isEmpty()) {
            return Optional.empty();
        }
        if (canPack(x, y, z)) {
            Map<Long, Mailbox> worldMap = mailboxesByWorld.get(BlockLocation.normalizeWorldName(worldName));
            if (worldMap == null) {
                return Optional.empty();
            }
            return Optional.ofNullable(worldMap.get(packCoords(x, y, z)));
        }
        if (overflowMailboxesByLocation.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(overflowMailboxesByLocation.get(new BlockLocation(worldName, x, y, z)));
    }

    public Optional<Mailbox> getMailboxAt(Location location) {
        if (location == null || location.getWorld() == null) {
            return Optional.empty();
        }
        return getMailboxAt(location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    public Optional<Mailbox> getMailboxAt(Block block) {
        if (block == null) {
            return Optional.empty();
        }
        return getMailboxAt(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    public Optional<Mailbox> getMailboxFromInventory(Inventory inventory) {
        if (inventory == null || isEmpty()) {
            return Optional.empty();
        }

        // Fast path: DoubleChestInventory exposes both side locations without allocating a holder snapshot
        if (inventory instanceof DoubleChestInventory dcInv) {
            Location leftLoc = dcInv.getLeftSide().getLocation();
            if (leftLoc != null && leftLoc.getWorld() != null) {
                Optional<Mailbox> mb = getMailboxAt(leftLoc);
                if (mb.isPresent()) return mb;
            }
            Location rightLoc = dcInv.getRightSide().getLocation();
            if (rightLoc != null && rightLoc.getWorld() != null) {
                return getMailboxAt(rightLoc);
            }
            return Optional.empty();
        }

        // Fast path: single containers expose their exact block location without calling getHolder()
        Location invLoc = inventory.getLocation();
        if (invLoc != null && invLoc.getWorld() != null) {
            return getMailboxAt(invLoc);
        }

        // Fallback for any custom/holder-only inventory where getLocation() is null
        InventoryHolder holder = inventory.getHolder();
        if (holder instanceof DoubleChest doubleChest) {
            if (doubleChest.getLeftSide() instanceof Chest left) {
                Optional<Mailbox> mb = getMailboxAt(left.getLocation());
                if (mb.isPresent()) return mb;
            }
            if (doubleChest.getRightSide() instanceof Chest right) {
                Optional<Mailbox> mb = getMailboxAt(right.getLocation());
                if (mb.isPresent()) return mb;
            }
        } else if (holder instanceof Container container) {
            return getMailboxAt(container.getLocation());
        }

        return Optional.empty();
    }

    /**
     * Designates a validated target container block as a player's mailbox.
     */
    public boolean registerMailbox(UUID ownerUuid, Block block, BlockState state) {
        if (block == null || !isContainerAllowed(block.getType()) || !(state instanceof Container)) {
            return false;
        }

        BlockLocation primary = BlockLocation.fromBlock(block);
        BlockLocation secondary = null;

        if (state instanceof Chest chest && chest.getInventory() instanceof DoubleChestInventory dcInv) {
            Location leftLoc = dcInv.getLeftSide().getLocation();
            Location rightLoc = dcInv.getRightSide().getLocation();
            if (leftLoc != null && leftLoc.getWorld() != null && rightLoc != null && rightLoc.getWorld() != null) {
                primary = BlockLocation.fromLocation(leftLoc);
                secondary = BlockLocation.fromLocation(rightLoc);
            }
        }

        Optional<Mailbox> existingPrimary = getMailboxAt(primary.getWorldName(), primary.getX(), primary.getY(), primary.getZ());
        if (existingPrimary.isPresent() && !existingPrimary.get().getOwnerUuid().equals(ownerUuid)) {
            return false;
        }
        if (secondary != null) {
            Optional<Mailbox> existingSec = getMailboxAt(secondary.getWorldName(), secondary.getX(), secondary.getY(), secondary.getZ());
            if (existingSec.isPresent() && !existingSec.get().getOwnerUuid().equals(ownerUuid)) {
                return false;
            }
        }

        removeMailbox(ownerUuid, false);
        pendingNotices.remove(ownerUuid);

        Mailbox newMailbox = new Mailbox(ownerUuid, primary, secondary, System.currentTimeMillis());
        mailboxesByOwner.put(ownerUuid, newMailbox);
        putLocation(primary, newMailbox);
        if (secondary != null) {
            putLocation(secondary, newMailbox);
        }

        save(true);
        return true;
    }

    public void linkDoubleChestHalf(Mailbox mailbox, BlockLocation secondary) {
        BlockLocation oldSecondary = mailbox.getSecondaryLocation();
        if (oldSecondary != null && !oldSecondary.equals(secondary)) {
            removeLocation(oldSecondary, mailbox);
        }
        mailbox.setSecondaryLocation(secondary);
        putLocation(secondary, mailbox);
        save(true);
    }

    public boolean removeMailbox(UUID ownerUuid) {
        return removeMailbox(ownerUuid, true);
    }

    public boolean removeMailboxIfInvalid(Mailbox mailbox) {
        if (!isMailboxActive(mailbox) || !mailbox.hasInvalidLoadedBlock()) {
            return false;
        }
        return removeMailbox(mailbox.getOwnerUuid());
    }

    public void notifyOrQueueRemoval(UUID ownerUuid, RemovalReason reason) {
        Player onlineOwner = Bukkit.getPlayer(ownerUuid);
        if (onlineOwner != null && onlineOwner.isOnline()) {
            pendingNotices.remove(ownerUuid);
            MessageUtils.sendColorized(onlineOwner, reason.message());
            return;
        }
        pendingNotices.put(ownerUuid, reason);
        save(true);
    }

    public boolean hasPendingNotice(UUID ownerUuid) {
        return pendingNotices.containsKey(ownerUuid);
    }

    public RemovalReason consumePendingNotice(UUID ownerUuid) {
        RemovalReason reason = pendingNotices.remove(ownerUuid);
        if (reason != null) {
            save(true);
        }
        return reason;
    }

    public boolean removeMailbox(UUID ownerUuid, boolean persist) {
        Mailbox existing = mailboxesByOwner.remove(ownerUuid);
        lastNotificationTimes.remove(ownerUuid);
        if (existing == null) {
            return false;
        }

        removeLocation(existing.getPrimaryLocation(), existing);
        BlockLocation sec = existing.getSecondaryLocation();
        if (sec != null) {
            removeLocation(sec, existing);
        }

        if (persist) {
            save(true);
        }
        return true;
    }

    public boolean isOnCooldown(UUID ownerUuid, int cooldownSeconds) {
        if (cooldownSeconds <= 0) {
            return false;
        }
        long last = lastNotificationTimes.getOrDefault(ownerUuid, 0L);
        return last > 0L && (System.currentTimeMillis() - last) < cooldownSeconds * 1000L;
    }

    public boolean canNotify(UUID ownerUuid, int cooldownSeconds) {
        long now = System.currentTimeMillis();
        if (cooldownSeconds <= 0) {
            lastNotificationTimes.put(ownerUuid, now);
            return true;
        }
        long last = lastNotificationTimes.getOrDefault(ownerUuid, 0L);
        if (now - last >= cooldownSeconds * 1000L) {
            lastNotificationTimes.put(ownerUuid, now);
            return true;
        }
        return false;
    }
}
