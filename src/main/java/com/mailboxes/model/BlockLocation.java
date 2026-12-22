package com.mailboxes.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Locale;
import java.util.Objects;

/**
 * Immutable representation of a block coordinate in a world.
 */
public final class BlockLocation {

    private final String worldName;
    private final String worldKey;
    private final int x;
    private final int y;
    private final int z;
    private final int cachedHash;

    public BlockLocation(String worldName, int x, int y, int z) {
        this.worldName = Objects.requireNonNull(worldName, "worldName cannot be null");
        this.worldKey = normalizeWorldName(worldName);
        this.x = x;
        this.y = y;
        this.z = z;
        this.cachedHash = computeHash(this.worldKey, x, y, z);
    }

    public static String normalizeWorldName(String worldName) {
        int len = worldName.length();
        for (int i = 0; i < len; i++) {
            char c = worldName.charAt(i);
            if ((c >= 'A' && c <= 'Z') || c > 127) {
                return worldName.toLowerCase(Locale.ROOT);
            }
        }
        return worldName;
    }

    private static int computeHash(String normalizedWorldName, int x, int y, int z) {
        int result = normalizedWorldName.hashCode();
        result = 31 * result + x;
        result = 31 * result + y;
        result = 31 * result + z;
        return result;
    }

    public static BlockLocation fromLocation(Location location) {
        Objects.requireNonNull(location, "location cannot be null");
        World world = Objects.requireNonNull(location.getWorld(), "location world cannot be null");
        return new BlockLocation(world.getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    public static BlockLocation fromBlock(Block block) {
        Objects.requireNonNull(block, "block cannot be null");
        return new BlockLocation(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    public String getWorldName() {
        return worldName;
    }

    public String getWorldKey() {
        return worldKey;
    }

    public boolean matches(String normalizedWorldName, int x, int y, int z) {
        return this.x == x && this.y == y && this.z == z && this.worldKey.equals(normalizedWorldName);
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getZ() {
        return z;
    }

    public World getWorld() {
        return Bukkit.getWorld(worldName);
    }

    public static String formatCoordinates(String worldName, int x, int y, int z) {
        return "[" + x + ", " + y + ", " + z + " in " + worldName + "]";
    }

    public String formatCoordinates() {
        return formatCoordinates(worldName, x, y, z);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        BlockLocation that = (BlockLocation) o;
        return x == that.x && y == that.y && z == that.z && worldKey.equals(that.worldKey);
    }

    @Override
    public int hashCode() {
        return cachedHash;
    }

    @Override
    public String toString() {
        return formatCoordinates();
    }
}
