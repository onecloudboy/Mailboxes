package com.mailboxes.config;

import com.mailboxes.util.MessageUtils;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * Immutable cached snapshot of config.yml values and built-in messages.
 */
public record MailboxConfig(
        boolean preventBreak,
        boolean preventExplosions,
        boolean preventPistons,
        boolean preventHopperExtraction,
        boolean preventMailTheft,
        long joinDelayTicks,
        int cooldownSeconds,
        boolean soundEnabled,
        String soundName,
        float soundVolume,
        float soundPitch,
        boolean showSender
) {

    // Palette
    private static final String BRAND = "&#7DD3FC";
    private static final String VALUE = "&#FFFFFF";
    private static final String LABEL = "&#A8B3C2";
    private static final String MUTED = "&#7B8794";
    private static final String SUCCESS = "&#86EFAC";
    private static final String WARNING = "&#FCD34D";
    private static final String ERROR = "&#F87171";
    private static final String PREFIX = BRAND + "Mailboxes " + MUTED + "› ";

    public static final String CHAT_MESSAGE = MessageUtils.colorize(
            PREFIX + SUCCESS + "You have mail");
    public static final String CHAT_MESSAGE_WITH_SENDER = MessageUtils.colorize(
            PREFIX + SUCCESS + "You have mail " + MUTED + "(" + LABEL + "from " + VALUE + "%sender%" + MUTED + ")");
    public static final String JOIN_MESSAGE = MessageUtils.colorize(
            PREFIX + SUCCESS + "You have mail waiting " + MUTED + "(" + VALUE + "%count% " + LABEL + "items pending" + MUTED + ")");

    public static final String MUST_BE_PLAYER = MessageUtils.colorize(
            PREFIX + ERROR + "Only in-game players can use this command.");
    public static final String NOT_LOOKING_AT_CONTAINER = MessageUtils.colorize(
            PREFIX + ERROR + "Look at a valid storage container within 5 blocks.");
    public static final String CONTAINER_TYPE_NOT_ALLOWED = MessageUtils.colorize(
            PREFIX + ERROR + "That container type cannot be used as a mailbox.");
    public static final String ALREADY_CLAIMED = MessageUtils.colorize(
            PREFIX + ERROR + "That container is already claimed by another player.");
    public static final String ALREADY_CLAIMED_BY_YOU = MessageUtils.colorize(
            PREFIX + WARNING + "That container is already your mailbox.");
    public static final String ALREADY_CLAIMED_BY_TARGET = MessageUtils.colorize(
            PREFIX + WARNING + "That container is already " + VALUE + "%player%" + WARNING + "'s mailbox.");
    public static final String PLAYER_NOT_FOUND = MessageUtils.colorize(
            PREFIX + ERROR + "Player " + VALUE + "%player% " + ERROR + "was not found " + MUTED + "(" + LABEL + "must have joined before" + MUTED + ")");
    public static final String MAILBOX_SET = MessageUtils.colorize(
            PREFIX + SUCCESS + "Mailbox set at " + VALUE + "%location%" + SUCCESS + ".");
    public static final String MAILBOX_SET_OTHER = MessageUtils.colorize(
            PREFIX + SUCCESS + "Mailbox for " + VALUE + "%player% " + SUCCESS + "set at " + VALUE + "%location%" + SUCCESS + ".");
    public static final String MAILBOX_REMOVED = MessageUtils.colorize(
            PREFIX + WARNING + "Your mailbox has been removed.");
    public static final String MAILBOX_REMOVED_OTHER = MessageUtils.colorize(
            PREFIX + WARNING + "Mailbox for " + VALUE + "%player% " + WARNING + "has been removed.");
    public static final String MAILBOX_MISSING_OWNER = MessageUtils.colorize(
            PREFIX + WARNING + "Your mailbox container no longer exists and has been unregistered.");
    public static final String MAILBOX_MISSING_OTHER = MessageUtils.colorize(
            PREFIX + VALUE + "%player%" + WARNING + "'s mailbox container no longer exists and has been unregistered.");
    public static final String MAILBOX_DESTROYED_NOTICE = MessageUtils.colorize(
            PREFIX + WARNING + "Your mailbox was destroyed. Use " + BRAND + "/mailbox " + VALUE + "set " + WARNING + "to create a new one.");
    public static final String MAILBOX_REMOVED_NOTICE = MessageUtils.colorize(
            PREFIX + WARNING + "Your mailbox was removed by an admin. Use " + BRAND + "/mailbox " + VALUE + "set " + WARNING + "to create a new one.");
    public static final String NO_MAILBOX_FOUND = MessageUtils.colorize(
            PREFIX + ERROR + "No mailbox registered. Use " + BRAND + "/mailbox " + VALUE + "set " + ERROR + "while looking at a container.");
    public static final String NO_MAILBOX_FOUND_OTHER = MessageUtils.colorize(
            PREFIX + VALUE + "%player% " + ERROR + "does not have a mailbox registered.");
    public static final String CANNOT_BREAK_MAILBOX = MessageUtils.colorize(
            PREFIX + ERROR + "This is " + VALUE + "%owner%" + ERROR + "'s mailbox. You cannot break it.");
    public static final String MAILBOX_BROKEN_OWNER = MessageUtils.colorize(
            PREFIX + WARNING + "You broke your mailbox. It is no longer registered.");
    public static final String MAILBOX_BROKEN_ADMIN = MessageUtils.colorize(
            PREFIX + WARNING + "Broke " + VALUE + "%owner%" + WARNING + "'s mailbox " + MUTED + "(" + LABEL + "admin bypass" + MUTED + ")");
    public static final String CANNOT_EXPAND_MAILBOX = MessageUtils.colorize(
            PREFIX + ERROR + "You cannot attach a chest to someone else's mailbox.");
    public static final String CANNOT_TAKE_MAIL = MessageUtils.colorize(
            PREFIX + ERROR + "You can only deposit mail into this container.");
    public static final String NO_PERMISSION = MessageUtils.colorize(
            PREFIX + ERROR + "You do not have permission to use this command.");
    public static final String RELOADED = MessageUtils.colorize(
            PREFIX + SUCCESS + "Reloaded configuration.");

    public static final List<String> INFO_FORMAT = List.of(
            MessageUtils.colorize(BRAND + "Mailboxes " + MUTED + "(" + LABEL + "Your Mailbox" + MUTED + ")"),
            MessageUtils.colorize(MUTED + "│ " + LABEL + "Location " + VALUE + "%location%"),
            MessageUtils.colorize(MUTED + "│ " + LABEL + "Container " + VALUE + "%type%"),
            MessageUtils.colorize(MUTED + "│ " + LABEL + "Items " + VALUE + "%count%"),
            MessageUtils.colorize(MUTED + "│ " + LABEL + "Status %status%")
    );

    public static final List<String> INFO_FORMAT_OTHER = List.of(
            MessageUtils.colorize(BRAND + "Mailboxes " + MUTED + "(" + LABEL + "%player%'s Mailbox" + MUTED + ")"),
            MessageUtils.colorize(MUTED + "│ " + LABEL + "Location " + VALUE + "%location%"),
            MessageUtils.colorize(MUTED + "│ " + LABEL + "Container " + VALUE + "%type%"),
            MessageUtils.colorize(MUTED + "│ " + LABEL + "Items " + VALUE + "%count%"),
            MessageUtils.colorize(MUTED + "│ " + LABEL + "Status %status%")
    );

    public static final List<String> HELP = List.of(
            MessageUtils.colorize(BRAND + "Mailboxes " + MUTED + "(" + LABEL + "Commands" + MUTED + ")"),
            MessageUtils.colorize(MUTED + "│ " + BRAND + "/mailbox " + VALUE + "set " + MUTED + "- " + LABEL + "Set the container you look at"),
            MessageUtils.colorize(MUTED + "│ " + BRAND + "/mailbox " + VALUE + "remove " + MUTED + "- " + LABEL + "Remove your mailbox"),
            MessageUtils.colorize(MUTED + "│ " + BRAND + "/mailbox " + VALUE + "info " + MUTED + "- " + LABEL + "Check status and items")
    );

    public static final List<String> ADMIN_HELP = List.of(
            MessageUtils.colorize(MUTED + "│ " + BRAND + "/mailbox " + VALUE + "set <player> " + MUTED + "- " + LABEL + "Set a player's mailbox"),
            MessageUtils.colorize(MUTED + "│ " + BRAND + "/mailbox " + VALUE + "remove <player> " + MUTED + "- " + LABEL + "Remove a player's mailbox"),
            MessageUtils.colorize(MUTED + "│ " + BRAND + "/mailbox " + VALUE + "info <player> " + MUTED + "- " + LABEL + "Inspect a player's mailbox"),
            MessageUtils.colorize(MUTED + "│ " + BRAND + "/mailbox " + VALUE + "reload " + MUTED + "- " + LABEL + "Reload config.yml")
    );

    public static MailboxConfig from(FileConfiguration config) {
        return new MailboxConfig(
                config.getBoolean("protection.prevent-break", true),
                config.getBoolean("protection.prevent-explosions", true),
                config.getBoolean("protection.prevent-pistons", true),
                config.getBoolean("protection.prevent-hopper-extraction", true),
                config.getBoolean("protection.prevent-mail-theft", true),
                config.getLong("notifications.join-delay-ticks", 30L),
                config.getInt("notifications.cooldown-seconds", 5),
                config.getBoolean("notifications.sound.enabled", true),
                config.getString("notifications.sound.name", "block.note_block.bell"),
                (float) config.getDouble("notifications.sound.volume", 1.0),
                (float) config.getDouble("notifications.sound.pitch", 1.2),
                config.getBoolean("notifications.show-sender", true)
        );
    }

    public void playNotificationSound(Player player) {
        if (soundEnabled) {
            MessageUtils.playSound(player, soundName, soundVolume, soundPitch);
        }
    }
}
