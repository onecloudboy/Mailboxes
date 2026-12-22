package com.mailboxes.config;

import com.mailboxes.util.MessageUtils;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Immutable cached snapshot of config.yml values and pre-colorized message templates.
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
        String chatMessageTemplate,
        String joinMessageTemplate,
        String mustBePlayer,
        String notLookingAtContainer,
        String containerTypeNotAllowed,
        String alreadyClaimed,
        String alreadyClaimedByYou,
        String alreadyClaimedByTarget,
        String playerNotFound,
        String mailboxSet,
        String mailboxSetOther,
        String mailboxRemoved,
        String mailboxRemovedOther,
        String noMailboxFound,
        String noMailboxFoundOther,
        List<String> infoFormat,
        List<String> infoFormatOther,
        String cannotBreakMailbox,
        String mailboxBrokenOwner,
        String mailboxBrokenAdmin,
        String cannotExpandMailbox,
        String cannotTakeMail,
        String noPermission,
        String reloaded,
        List<String> help,
        List<String> adminHelp
) {

    private static final List<String> DEFAULT_INFO_FORMAT = List.of(
            "&6==== Your Mailbox ====",
            "&7Location: &e%location%",
            "&7Container Type: &e%type%",
            "&7Items Inside: &e%count% items",
            "&7Status: %status%"
    );

    private static final List<String> DEFAULT_INFO_FORMAT_OTHER = List.of(
            "&6==== %player%'s Mailbox ====",
            "&7Location: &e%location%",
            "&7Container Type: &e%type%",
            "&7Items Inside: &e%count% items",
            "&7Status: %status%"
    );

    private static final List<String> DEFAULT_HELP = List.of(
            "&6==== Mailbox Commands ====",
            "&e/mailbox set &7- Designate the container you are looking at as your mailbox.",
            "&e/mailbox remove &7- Remove your existing mailbox designation.",
            "&e/mailbox info &7- Check the location and contents of your mailbox."
    );

    private static final List<String> DEFAULT_ADMIN_HELP = List.of(
            "&e/mailbox set <player> &7- Set another player's mailbox (Admin).",
            "&e/mailbox remove <player> &7- Remove another player's mailbox (Admin).",
            "&e/mailbox info <player> &7- Inspect another player's mailbox (Admin).",
            "&e/mailbox reload &7- Reload plugin configuration (Admin)."
    );

    public static MailboxConfig from(FileConfiguration config) {
        String chatBase = config.getString("notifications.chat-message", "&a&l[Mailbox] &eYou have mail!");
        if (config.getBoolean("notifications.show-sender", true)) {
            chatBase += config.getString("notifications.sender-suffix", " &7(from &f%sender%&7)");
        }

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
                MessageUtils.colorize(chatBase),
                colorize(config, "notifications.join-message",
                        "&a&l[Mailbox] &eYou have mail waiting in your mailbox! &7(&f%count%&7 items pending)"),
                colorize(config, "messages.must-be-player", "&cOnly in-game players can use this command."),
                colorize(config, "messages.not-looking-at-container",
                        "&cYou must look at a valid storage container within 5 blocks!"),
                colorize(config, "messages.container-type-not-allowed",
                        "&cThis type of container cannot be used as a mailbox."),
                colorize(config, "messages.already-claimed",
                        "&cThis container is already registered as a mailbox by another player!"),
                colorize(config, "messages.already-claimed-by-you",
                        "&eThis container is already your mailbox!"),
                colorize(config, "messages.already-claimed-by-target",
                        "&eThis container is already %player%'s mailbox!"),
                colorize(config, "messages.player-not-found",
                        "&cPlayer &e%player% &cwas not found (they must have joined the server before)."),
                colorize(config, "messages.mailbox-set",
                        "&aYour mailbox has been set at &e%location%&a."),
                colorize(config, "messages.mailbox-set-other",
                        "&aMailbox for &e%player% &ahas been set at &e%location%&a."),
                colorize(config, "messages.mailbox-removed",
                        "&eYour mailbox has been removed."),
                colorize(config, "messages.mailbox-removed-other",
                        "&eMailbox for &f%player% &ehas been removed."),
                colorize(config, "messages.no-mailbox-found",
                        "&cYou do not have a mailbox registered. Use &e/mailbox set &cwhile looking at a container."),
                colorize(config, "messages.no-mailbox-found-other",
                        "&c%player% does not have a mailbox registered."),
                colorizeList(config, "messages.info-format", DEFAULT_INFO_FORMAT),
                colorizeList(config, "messages.info-format-other", DEFAULT_INFO_FORMAT_OTHER),
                colorize(config, "messages.cannot-break-mailbox",
                        "&cThis is %owner%'s mailbox! You cannot break it."),
                colorize(config, "messages.mailbox-broken-owner",
                        "&eYou broke your mailbox. It is no longer registered."),
                colorize(config, "messages.mailbox-broken-admin",
                        "&eYou broke %owner%'s mailbox (Admin bypass)."),
                colorize(config, "messages.cannot-expand-mailbox",
                        "&cYou cannot attach a chest to someone else's mailbox!"),
                colorize(config, "messages.cannot-take-mail",
                        "&cYou can only deposit mail into this container, not take items out!"),
                colorize(config, "messages.no-permission",
                        "&cYou do not have permission to execute this command."),
                colorize(config, "messages.reloaded",
                        "&aMailboxes configuration reloaded successfully!"),
                colorizeList(config, "messages.help", DEFAULT_HELP),
                colorizeList(config, "messages.admin-help", DEFAULT_ADMIN_HELP)
        );
    }

    public void playNotificationSound(Player player) {
        if (soundEnabled) {
            MessageUtils.playSound(player, soundName, soundVolume, soundPitch);
        }
    }

    private static String colorize(FileConfiguration config, String path, String defaultValue) {
        return MessageUtils.colorize(config.getString(path, defaultValue));
    }

    private static List<String> colorizeList(FileConfiguration config, String path, List<String> defaultLines) {
        List<String> raw = config.getStringList(path);
        List<String> source = raw.isEmpty() ? defaultLines : raw;
        List<String> colorized = new ArrayList<>(source.size());
        for (String line : source) {
            colorized.add(MessageUtils.colorize(line));
        }
        return Collections.unmodifiableList(colorized);
    }
}
