package com.mailboxes.manager;

import com.mailboxes.MailboxPlugin;
import com.mailboxes.model.BlockLocation;
import com.mailboxes.model.Mailbox;
import com.mailboxes.storage.MailboxStorage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Core service managing mailbox instances, registration, and lookups.
 */
public class MailboxManager {

    private final MailboxPlugin plugin;
    private final MailboxStorage storage;

    private final Map<UUID, Mailbox> mailboxesByOwner = new ConcurrentHashMap<>();
    private final Map<BlockLocation, Mailbox> mailboxesByLocation = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastNotificationTimes = new ConcurrentHashMap<>();
    private final AtomicLong saveRevision = new AtomicLong(0);

    private final Set<Material> allowedContainers = new HashSet<>();

    public MailboxManager(MailboxPlugin plugin) {
        this.plugin = plugin;
        this.storage = new MailboxStorage(plugin);
    }

    public void load() {
        reloadAllowedContainers();

        mailboxesByOwner.clear();
        mailboxesByLocation.clear();

        Map<UUID, Mailbox> loaded = storage.loadMailboxes();
        for (Mailbox mailbox : loaded.values()) {
            mailboxesByOwner.put(mailbox.getOwnerUuid(), mailbox);
            mailboxesByLocation.put(mailbox.getPrimaryLocation(), mailbox);
            if (mailbox.getSecondaryLocation() != null) {
                mailboxesByLocation.put(mailbox.getSecondaryLocation(), mailbox);
            }
        }
    }

    public void save(boolean async) {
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

        if (async && plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> storage.saveMailboxes(snapshot, revision));
        } else {
            storage.saveMailboxes(snapshot, revision);
        }
    }

    public void save() {
        save(true);
    }

    public void reloadAllowedContainers() {
        allowedContainers.clear();
        List<String> types = plugin.getConfig().getStringList("allowed-containers");
        for (String typeName : types) {
            try {
                Material mat = Material.matchMaterial(typeName);
                if (mat != null) {
                    allowedContainers.add(mat);
                }
            } catch (Exception ignored) {
            }
        }
    }

    public boolean isContainerAllowed(Material material) {
        return allowedContainers.contains(material);
    }

    public boolean isEmpty() {
        return mailboxesByLocation.isEmpty();
    }

    public boolean isMailboxActive(Mailbox mailbox) {
        return mailbox != null && mailboxesByOwner.get(mailbox.getOwnerUuid()) == mailbox;
    }

    public Optional<Mailbox> getMailboxByOwner(UUID ownerUuid) {
        return Optional.ofNullable(mailboxesByOwner.get(ownerUuid));
    }

    public Optional<Mailbox> getMailboxAt(BlockLocation location) {
        if (location == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(mailboxesByLocation.get(location));
    }

    public Optional<Mailbox> getMailboxAt(Location location) {
        if (location == null || location.getWorld() == null) {
            return Optional.empty();
        }
        return getMailboxAt(BlockLocation.fromLocation(location));
    }

    public Optional<Mailbox> getMailboxAt(Block block) {
        if (block == null) {
            return Optional.empty();
        }
        return getMailboxAt(BlockLocation.fromBlock(block));
    }

    public Optional<Mailbox> getMailboxFromInventory(Inventory inventory) {
        if (inventory == null || mailboxesByLocation.isEmpty()) {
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
     * Designates a target container block as a player's mailbox.
     */
    public boolean registerMailbox(UUID ownerUuid, Block block) {
        if (block == null) {
            return false;
        }

        BlockState state = block.getState();
        if (!(state instanceof Container)) {
            return false;
        }

        if (!isContainerAllowed(block.getType())) {
            return false;
        }

        BlockLocation primary = BlockLocation.fromBlock(block);
        BlockLocation secondary = null;

        if (state instanceof Chest chest) {
            InventoryHolder holder = chest.getInventory().getHolder();
            if (holder instanceof DoubleChest doubleChest
                    && doubleChest.getLeftSide() instanceof Chest left
                    && doubleChest.getRightSide() instanceof Chest right) {
                primary = BlockLocation.fromBlock(left.getBlock());
                secondary = BlockLocation.fromBlock(right.getBlock());
            }
        }

        Mailbox existingPrimary = mailboxesByLocation.get(primary);
        if (existingPrimary != null && !existingPrimary.getOwnerUuid().equals(ownerUuid)) {
            return false;
        }
        if (secondary != null) {
            Mailbox existingSec = mailboxesByLocation.get(secondary);
            if (existingSec != null && !existingSec.getOwnerUuid().equals(ownerUuid)) {
                return false;
            }
        }

        removeMailbox(ownerUuid, false);

        Mailbox newMailbox = new Mailbox(ownerUuid, primary, secondary, System.currentTimeMillis());
        mailboxesByOwner.put(ownerUuid, newMailbox);
        mailboxesByLocation.put(primary, newMailbox);
        if (secondary != null) {
            mailboxesByLocation.put(secondary, newMailbox);
        }

        save(true);
        return true;
    }

    public void linkDoubleChestHalf(Mailbox mailbox, BlockLocation secondary) {
        BlockLocation oldSecondary = mailbox.getSecondaryLocation();
        if (oldSecondary != null && !oldSecondary.equals(secondary)) {
            mailboxesByLocation.remove(oldSecondary, mailbox);
        }
        mailbox.setSecondaryLocation(secondary);
        mailboxesByLocation.put(secondary, mailbox);
        save(true);
    }

    public boolean removeMailbox(UUID ownerUuid) {
        return removeMailbox(ownerUuid, true);
    }

    public boolean removeMailbox(UUID ownerUuid, boolean persist) {
        Mailbox existing = mailboxesByOwner.remove(ownerUuid);
        lastNotificationTimes.remove(ownerUuid);
        if (existing == null) {
            return false;
        }

        mailboxesByLocation.remove(existing.getPrimaryLocation(), existing);
        if (existing.getSecondaryLocation() != null) {
            mailboxesByLocation.remove(existing.getSecondaryLocation(), existing);
        }

        if (persist) {
            save(true);
        }
        return true;
    }

    public boolean canNotify(UUID ownerUuid, int cooldownSeconds) {
        long now = System.currentTimeMillis();
        long last = lastNotificationTimes.getOrDefault(ownerUuid, 0L);
        long cooldownMillis = cooldownSeconds * 1000L;

        if (now - last >= cooldownMillis) {
            lastNotificationTimes.put(ownerUuid, now);
            return true;
        }
        return false;
    }

    public Map<UUID, Mailbox> getAllMailboxes() {
        return Collections.unmodifiableMap(mailboxesByOwner);
    }
}
