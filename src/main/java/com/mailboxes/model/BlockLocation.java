package com.mailboxes.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable representation of a block coordinate in a world.
 */
public final class BlockLocation {

    private final String worldName;
    private final int x;
    private final int y;
    private final int z;
    private final int cachedHash;

    public BlockLocation(String worldName, int x, int y, int z) {
        this.worldName = Objects.requireNonNull(worldName, "worldName cannot be null");
        this.x = x;
        this.y = y;
        this.z = z;
        this.cachedHash = Objects.hash(worldName.toLowerCase(Locale.ROOT), x, y, z);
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

    public Location toLocation() {
        World world = getWorld();
        if (world == null) {
            return null;
        }
        return new Location(world, x, y, z);
    }

    public Block toBlock() {
        Location loc = toLocation();
        return loc != null ? loc.getBlock() : null;
    }

    public Map<String, Object> serialize() {
        Map<String, Object> map = new HashMap<>();
        map.put("world", worldName);
        map.put("x", x);
        map.put("y", y);
        map.put("z", z);
        return map;
    }

    public static BlockLocation deserialize(Map<String, Object> map) {
        if (map == null || !map.containsKey("world") || !map.containsKey("x") || !map.containsKey("y") || !map.containsKey("z")) {
            return null;
        }
        String world = (String) map.get("world");
        int x = ((Number) map.get("x")).intValue();
        int y = ((Number) map.get("y")).intValue();
        int z = ((Number) map.get("z")).intValue();
        return new BlockLocation(world, x, y, z);
    }

    public String formatCoordinates() {
        return String.format("[%d, %d, %d in %s]", x, y, z, worldName);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        BlockLocation that = (BlockLocation) o;
        return x == that.x && y == that.y && z == that.z && worldName.equalsIgnoreCase(that.worldName);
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
