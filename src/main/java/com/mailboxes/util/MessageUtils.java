package com.mailboxes.util;

import net.md_5.bungee.api.ChatColor;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MessageUtils {

    private static final Pattern HEX_PATTERN = Pattern.compile("&#([A-Fa-f0-9]{6})");

    private MessageUtils() {
    }

    /**
     * Translates '&' color codes as well as '&#RRGGBB' hex color codes.
     */
    public static String colorize(String message) {
        if (message == null || message.isEmpty()) {
            return "";
        }

        Matcher matcher = HEX_PATTERN.matcher(message);
        StringBuilder buffer = new StringBuilder(message.length() + 32);
        while (matcher.find()) {
            String color = matcher.group(1);
            matcher.appendReplacement(buffer, ChatColor.of("#" + color).toString());
        }
        matcher.appendTail(buffer);

        return ChatColor.translateAlternateColorCodes('&', buffer.toString());
    }

    /**
     * Safely sends a colored message to a command sender (player or console).
     */
    public static void sendMessage(CommandSender sender, String message) {
        if (sender != null && message != null && !message.isEmpty()) {
            sender.sendMessage(colorize(message));
        }
    }

    /**
     * Sends an already-colorized message without re-parsing '&' codes.
     */
    public static void sendColorized(CommandSender sender, String colorizedMessage) {
        if (sender != null && colorizedMessage != null && !colorizedMessage.isEmpty()) {
            sender.sendMessage(colorizedMessage);
        }
    }

    /**
     * Safely plays a sound to a player using Registry.SOUNDS.
     * Accepts modern namespaced keys (e.g. "block.note_block.bell") and legacy enum-style names.
     */
    public static void playSound(Player player, String soundName, float volume, float pitch) {
        if (player == null || soundName == null || soundName.isEmpty()) {
            return;
        }

        Sound sound = null;
        String trimmed = soundName.trim();
        NamespacedKey key = NamespacedKey.fromString(trimmed.toLowerCase());
        if (key != null) {
            sound = Registry.SOUNDS.get(key);
        }
        // Fallback for legacy UPPER_SNAKE_CASE names (e.g. "BLOCK_NOTE_BLOCK_BELL")
        if (sound == null && !trimmed.contains(".") && !trimmed.contains(":")) {
            for (Sound candidate : Registry.SOUNDS) {
                NamespacedKey candidateKey = Registry.SOUNDS.getKey(candidate);
                if (candidateKey != null && candidateKey.getKey().replace('.', '_').equalsIgnoreCase(trimmed)) {
                    sound = candidate;
                    break;
                }
            }
        }
        if (sound != null) {
            player.playSound(player.getLocation(), sound, volume, pitch);
        }
    }
}
