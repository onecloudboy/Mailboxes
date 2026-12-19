package com.mailboxes.model;

import com.mailboxes.MailboxPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Represents a player's designated mailbox container.
 */
public class Mailbox {

    private static final Method GET_CHUNK_AT_ASYNC_METHOD;

    static {
        Method method = null;
        try {
            method = World.class.getMethod("getChunkAtAsync", int.class, int.class, boolean.class);
        } catch (NoSuchMethodException ignored) {
        }
        GET_CHUNK_AT_ASYNC_METHOD = method;
    }

    private final UUID ownerUuid;
    private final BlockLocation primaryLocation;
    private volatile BlockLocation secondaryLocation;
    private final long createdAt;

    public Mailbox(UUID ownerUuid, BlockLocation primaryLocation) {
        this(ownerUuid, primaryLocation, null, System.currentTimeMillis());
    }

    public Mailbox(UUID ownerUuid, BlockLocation primaryLocation, BlockLocation secondaryLocation, long createdAt) {
        this.ownerUuid = Objects.requireNonNull(ownerUuid, "ownerUuid cannot be null");
        this.primaryLocation = Objects.requireNonNull(primaryLocation, "primaryLocation cannot be null");
        this.secondaryLocation = secondaryLocation;
        this.createdAt = createdAt;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public BlockLocation getPrimaryLocation() {
        return primaryLocation;
    }

    public BlockLocation getSecondaryLocation() {
        return secondaryLocation;
    }

    public void setSecondaryLocation(BlockLocation secondaryLocation) {
        this.secondaryLocation = secondaryLocation;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public boolean containsLocation(BlockLocation location) {
        if (location == null) {
            return false;
        }
        if (primaryLocation.equals(location)) {
            return true;
        }
        BlockLocation sec = secondaryLocation;
        return sec != null && sec.equals(location);
    }

    public boolean containsBlock(Block block) {
        if (block == null) {
            return false;
        }
        return containsLocation(BlockLocation.fromBlock(block));
    }

    public boolean containsLocation(Location location) {
        if (location == null) {
            return false;
        }
        return containsLocation(BlockLocation.fromLocation(location));
    }

    public Inventory getInventoryIfLoaded() {
        World world = primaryLocation.getWorld();
        if (world == null) {
            return null;
        }

        int chunkX = primaryLocation.getX() >> 4;
        int chunkZ = primaryLocation.getZ() >> 4;
        if (!world.isChunkLoaded(chunkX, chunkZ)) {
            return null;
        }

        Block block = primaryLocation.toBlock();
        if (block == null) {
            return null;
        }

        BlockState state = block.getState();
        if (state instanceof Container container) {
            return container.getInventory();
        }

        return null;
    }

    @SuppressWarnings("unchecked")
    public CompletableFuture<Inventory> getInventoryAsync() {
        World world = primaryLocation.getWorld();
        if (world == null) {
            return CompletableFuture.completedFuture(null);
        }

        int chunkX = primaryLocation.getX() >> 4;
        int chunkZ = primaryLocation.getZ() >> 4;

        if (world.isChunkLoaded(chunkX, chunkZ)) {
            return CompletableFuture.completedFuture(getInventoryIfLoaded());
        }

        if (GET_CHUNK_AT_ASYNC_METHOD != null) {
            try {
                CompletableFuture<Chunk> chunkFuture =
                        (CompletableFuture<Chunk>) GET_CHUNK_AT_ASYNC_METHOD.invoke(world, chunkX, chunkZ, false);
                return chunkFuture.thenApply(chunk -> {
                    if (chunk == null) {
                        return null;
                    }
                    Block block = primaryLocation.toBlock();
                    if (block != null && block.getState() instanceof Container container) {
                        return container.getInventory();
                    }
                    return null;
                }).exceptionally(ex -> null);
            } catch (Exception ignored) {
            }
        }

        CompletableFuture<Inventory> fallback = new CompletableFuture<>();
        Runnable loadTask = () -> {
            try {
                if (!world.isChunkLoaded(chunkX, chunkZ) && !world.loadChunk(chunkX, chunkZ, false)) {
                    fallback.complete(null);
                    return;
                }
                fallback.complete(getInventoryIfLoaded());
            } catch (Exception e) {
                fallback.complete(null);
            }
        };

        if (Bukkit.isPrimaryThread()) {
            loadTask.run();
        } else {
            MailboxPlugin plugin = MailboxPlugin.getInstance();
            if (plugin != null && plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, loadTask);
            } else {
                fallback.complete(null);
            }
        }
        return fallback;
    }

    public Inventory getInventory() {
        Inventory inv = getInventoryIfLoaded();
        if (inv != null) {
            return inv;
        }

        World world = primaryLocation.getWorld();
        if (world == null) {
            return null;
        }

        int chunkX = primaryLocation.getX() >> 4;
        int chunkZ = primaryLocation.getZ() >> 4;
        if (!world.isChunkLoaded(chunkX, chunkZ) && !world.loadChunk(chunkX, chunkZ, false)) {
            return null;
        }

        Block block = primaryLocation.toBlock();
        if (block != null && block.getState() instanceof Container container) {
            return container.getInventory();
        }

        return null;
    }

    public boolean hasItems() {
        Inventory inventory = getInventory();
        if (inventory == null) {
            return false;
        }
        for (ItemStack item : inventory.getContents()) {
            if (item != null && !item.getType().isAir() && item.getAmount() > 0) {
                return true;
            }
        }
        return false;
    }

    public int countItems() {
        return countItemsInInventory(getInventory());
    }

    public static int countItemsInInventory(Inventory inventory) {
        if (inventory == null) {
            return 0;
        }

        int count = 0;
        for (ItemStack item : inventory.getContents()) {
            if (item != null && !item.getType().isAir() && item.getAmount() > 0) {
                count += item.getAmount();
            }
        }
        return count;
    }

    public String getContainerTypeName() {
        World world = primaryLocation.getWorld();
        if (world != null && world.isChunkLoaded(primaryLocation.getX() >> 4, primaryLocation.getZ() >> 4)) {
            Block block = primaryLocation.toBlock();
            if (block != null) {
                return block.getType().name();
            }
        }
        return "CONTAINER";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Mailbox mailbox = (Mailbox) o;
        return ownerUuid.equals(mailbox.ownerUuid);
    }

    @Override
    public int hashCode() {
        return ownerUuid.hashCode();
    }
}
