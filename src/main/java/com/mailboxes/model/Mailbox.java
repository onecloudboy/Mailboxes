package com.mailboxes.model;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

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

    public boolean containsLocation(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        String worldKey = BlockLocation.normalizeWorldName(location.getWorld().getName());
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        if (primaryLocation.matches(worldKey, x, y, z)) {
            return true;
        }
        BlockLocation sec = secondaryLocation;
        return sec != null && sec.matches(worldKey, x, y, z);
    }

    private static Inventory getContainerInventory(World world, int x, int y, int z) {
        BlockState state = world.getBlockAt(x, y, z).getState();
        if (state instanceof Container container) {
            return container.getInventory();
        }
        return null;
    }

    public Inventory getInventoryIfLoaded() {
        World world = primaryLocation.getWorld();
        if (world == null) {
            return null;
        }

        int x = primaryLocation.getX();
        int y = primaryLocation.getY();
        int z = primaryLocation.getZ();
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            return null;
        }

        return getContainerInventory(world, x, y, z);
    }

    @SuppressWarnings("unchecked")
    public CompletableFuture<Inventory> getInventoryAsync(Plugin plugin) {
        World world = primaryLocation.getWorld();
        if (world == null) {
            return CompletableFuture.completedFuture(null);
        }

        int x = primaryLocation.getX();
        int y = primaryLocation.getY();
        int z = primaryLocation.getZ();
        int chunkX = x >> 4;
        int chunkZ = z >> 4;

        if (world.isChunkLoaded(chunkX, chunkZ)) {
            return CompletableFuture.completedFuture(getContainerInventory(world, x, y, z));
        }

        if (GET_CHUNK_AT_ASYNC_METHOD != null) {
            try {
                CompletableFuture<Chunk> chunkFuture =
                        (CompletableFuture<Chunk>) GET_CHUNK_AT_ASYNC_METHOD.invoke(world, chunkX, chunkZ, false);
                return chunkFuture.thenApply(chunk -> {
                    if (chunk == null) {
                        return null;
                    }
                    return getContainerInventory(world, x, y, z);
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
                fallback.complete(getContainerInventory(world, x, y, z));
            } catch (Exception e) {
                fallback.complete(null);
            }
        };

        if (Bukkit.isPrimaryThread()) {
            loadTask.run();
        } else {
            if (plugin != null && plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, loadTask);
            } else {
                fallback.complete(null);
            }
        }
        return fallback;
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

    private static boolean isLoadedBlockValidContainer(BlockLocation loc) {
        World world = loc.getWorld();
        if (world == null) {
            return true;
        }
        int x = loc.getX();
        int y = loc.getY();
        int z = loc.getZ();
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            return true;
        }
        return world.getBlockAt(x, y, z).getState() instanceof Container;
    }

    /**
     * Returns true if any loaded block belonging to this mailbox is no longer a container.
     * Unloaded chunks and missing worlds are treated as valid to avoid accidental removal.
     */
    public boolean hasInvalidLoadedBlock() {
        if (!isLoadedBlockValidContainer(primaryLocation)) {
            return true;
        }
        BlockLocation sec = secondaryLocation;
        return sec != null && !isLoadedBlockValidContainer(sec);
    }

    public String getContainerTypeName() {
        World world = primaryLocation.getWorld();
        int x = primaryLocation.getX();
        int y = primaryLocation.getY();
        int z = primaryLocation.getZ();
        if (world != null && world.isChunkLoaded(x >> 4, z >> 4)) {
            return world.getBlockAt(x, y, z).getType().name();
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
