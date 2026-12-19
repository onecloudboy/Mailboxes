package com.mailboxes.command;

import com.mailboxes.MailboxPlugin;
import com.mailboxes.manager.MailboxManager;
import com.mailboxes.model.BlockLocation;
import com.mailboxes.model.Mailbox;
import com.mailboxes.util.MessageUtils;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.StringUtil;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Handles the /mailbox command and its subcommands.
 */
public class MailboxCommand implements CommandExecutor, TabCompleter {

    private static final Method GET_OFFLINE_PLAYER_IF_CACHED_METHOD;

    static {
        Method method = null;
        try {
            method = Bukkit.class.getMethod("getOfflinePlayerIfCached", String.class);
        } catch (NoSuchMethodException ignored) {
        }
        GET_OFFLINE_PLAYER_IF_CACHED_METHOD = method;
    }

    private final MailboxPlugin plugin;
    private final MailboxManager mailboxManager;

    private static final List<String> SUBCOMMANDS = Arrays.asList("set", "remove", "info", "help");
    private static final List<String> PLAYER_TARGET_SUBCOMMANDS = Arrays.asList("set", "create", "remove", "unset", "delete", "info");

    private record TargetPlayer(UUID uuid, String name) {
    }

    public MailboxCommand(MailboxPlugin plugin) {
        this.plugin = plugin;
        this.mailboxManager = plugin.getMailboxManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        FileConfiguration config = plugin.getConfig();

        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("reload")) {
            if (!sender.hasPermission("mailbox.admin")) {
                MessageUtils.sendMessage(sender, config.getString("messages.no-permission", "&cYou do not have permission to execute this command."));
                return true;
            }

            plugin.reloadConfig();
            mailboxManager.reloadAllowedContainers();
            MessageUtils.clearSoundCache();
            MessageUtils.sendMessage(sender, config.getString("messages.reloaded", "&aMailboxes configuration reloaded successfully!"));
            return true;
        }

        String targetArg = args.length >= 2 ? args[1] : null;

        switch (sub) {
            case "set":
            case "create":
                handleSet(sender, targetArg);
                break;

            case "remove":
            case "unset":
            case "delete":
                handleRemove(sender, targetArg);
                break;

            case "info":
                handleInfo(sender, targetArg);
                break;

            default:
                sendHelp(sender);
                break;
        }

        return true;
    }

    private void handleSet(CommandSender sender, String targetArg) {
        FileConfiguration config = plugin.getConfig();

        if (!(sender instanceof Player player)) {
            MessageUtils.sendMessage(sender, config.getString("messages.must-be-player", "&cOnly in-game players can use this command."));
            return;
        }

        TargetPlayer target = resolveCommandTarget(sender, targetArg);
        if (target == null) {
            return;
        }

        boolean isSelf = target.uuid().equals(player.getUniqueId());

        RayTraceResult rayTrace = player.getWorld().rayTraceBlocks(
                player.getEyeLocation(),
                player.getEyeLocation().getDirection(),
                5.0,
                FluidCollisionMode.NEVER,
                true
        );

        Block targetBlock = rayTrace != null ? rayTrace.getHitBlock() : null;

        if (targetBlock == null || !(targetBlock.getState() instanceof Container)) {
            MessageUtils.sendMessage(player, config.getString("messages.not-looking-at-container",
                    "&cYou must look at a valid storage container within 5 blocks!"));
            return;
        }

        if (!mailboxManager.isContainerAllowed(targetBlock.getType())) {
            MessageUtils.sendMessage(player, config.getString("messages.container-type-not-allowed",
                    "&cThis type of container cannot be used as a mailbox."));
            return;
        }

        Optional<Mailbox> existing = mailboxManager.getMailboxAt(targetBlock);
        if (existing.isPresent()) {
            if (existing.get().getOwnerUuid().equals(target.uuid())) {
                if (isSelf) {
                    MessageUtils.sendMessage(player, config.getString("messages.already-claimed-by-you",
                            "&eThis container is already your mailbox!"));
                } else {
                    String template = config.getString("messages.already-claimed-by-target",
                            "&eThis container is already %player%'s mailbox!");
                    MessageUtils.sendColorized(player, MessageUtils.colorize(template).replace("%player%", target.name()));
                }
                return;
            } else {
                MessageUtils.sendMessage(player, config.getString("messages.already-claimed",
                        "&cThis container is already registered as a mailbox by another player!"));
                return;
            }
        }

        boolean registered = mailboxManager.registerMailbox(target.uuid(), targetBlock);
        if (registered) {
            String coords = BlockLocation.fromBlock(targetBlock).formatCoordinates();
            String successMsg;
            if (isSelf) {
                successMsg = MessageUtils.colorize(config.getString("messages.mailbox-set",
                        "&aYour mailbox has been set at &e%location%&a."))
                        .replace("%location%", coords);
            } else {
                successMsg = MessageUtils.colorize(config.getString("messages.mailbox-set-other",
                        "&aMailbox for &e%player% &ahas been set at &e%location%&a."))
                        .replace("%player%", target.name())
                        .replace("%location%", coords);
            }
            MessageUtils.sendColorized(player, successMsg);
            MessageUtils.playSound(player, "entity.player.levelup", 1.0f, 1.5f);
        } else {
            MessageUtils.sendMessage(player, config.getString("messages.already-claimed",
                    "&cThis container could not be registered as a mailbox."));
        }
    }

    private void handleRemove(CommandSender sender, String targetArg) {
        FileConfiguration config = plugin.getConfig();
        TargetPlayer target = resolveCommandTarget(sender, targetArg);
        if (target == null) {
            return;
        }

        boolean isSelf = (sender instanceof Player player) && target.uuid().equals(player.getUniqueId());
        boolean removed = mailboxManager.removeMailbox(target.uuid());

        if (removed) {
            if (isSelf) {
                MessageUtils.sendMessage(sender, config.getString("messages.mailbox-removed",
                        "&eYour mailbox has been removed."));
            } else {
                String template = config.getString("messages.mailbox-removed-other",
                        "&eMailbox for &f%player% &ehas been removed.");
                MessageUtils.sendColorized(sender, MessageUtils.colorize(template).replace("%player%", target.name()));
            }
            if (sender instanceof Player player) {
                MessageUtils.playSound(player, "block.chest.close", 1.0f, 1.0f);
            }
        } else {
            if (isSelf) {
                MessageUtils.sendMessage(sender, config.getString("messages.no-mailbox-found",
                        "&cYou do not have a mailbox registered. Use &e/mailbox set &cwhile looking at a container."));
            } else {
                String template = config.getString("messages.no-mailbox-found-other",
                        "&c%player% does not have a mailbox registered.");
                MessageUtils.sendColorized(sender, MessageUtils.colorize(template).replace("%player%", target.name()));
            }
        }
    }

    private void handleInfo(CommandSender sender, String targetArg) {
        FileConfiguration config = plugin.getConfig();
        TargetPlayer target = resolveCommandTarget(sender, targetArg);
        if (target == null) {
            return;
        }

        boolean isSelf = (sender instanceof Player player) && target.uuid().equals(player.getUniqueId());
        Optional<Mailbox> mailboxOpt = mailboxManager.getMailboxByOwner(target.uuid());

        if (mailboxOpt.isEmpty()) {
            if (isSelf) {
                MessageUtils.sendMessage(sender, config.getString("messages.no-mailbox-found",
                        "&cYou do not have a mailbox registered. Use &e/mailbox set &cwhile looking at a container."));
            } else {
                String template = config.getString("messages.no-mailbox-found-other",
                        "&c%player% does not have a mailbox registered.");
                MessageUtils.sendColorized(sender, MessageUtils.colorize(template).replace("%player%", target.name()));
            }
            return;
        }

        Mailbox mailbox = mailboxOpt.get();
        mailbox.getInventoryAsync().thenAccept(inventory -> {
            Runnable sendInfoTask = () -> {
                if (sender instanceof Player player && !player.isOnline()) {
                    return;
                }

                int itemCount = Mailbox.countItemsInInventory(inventory);
                String statusText = itemCount > 0 ? (isSelf ? "&aYou have mail waiting!" : "&aMail waiting") : "&7Empty";
                String status = MessageUtils.colorize(statusText);
                String typeName = mailbox.getContainerTypeName();
                String locationStr = mailbox.getPrimaryLocation().formatCoordinates();

                List<String> lines;
                if (isSelf) {
                    lines = config.getStringList("messages.info-format");
                    if (lines.isEmpty()) {
                        lines = Arrays.asList(
                                "&6==== Your Mailbox ====",
                                "&7Location: &e%location%",
                                "&7Container Type: &e%type%",
                                "&7Items Inside: &e%count% items",
                                "&7Status: %status%"
                        );
                    }
                } else {
                    lines = config.getStringList("messages.info-format-other");
                    if (lines.isEmpty()) {
                        lines = Arrays.asList(
                                "&6==== %player%'s Mailbox ====",
                                "&7Location: &e%location%",
                                "&7Container Type: &e%type%",
                                "&7Items Inside: &e%count% items",
                                "&7Status: %status%"
                        );
                    }
                }

                for (String line : lines) {
                    String formatted = MessageUtils.colorize(line)
                            .replace("%player%", target.name())
                            .replace("%location%", locationStr)
                            .replace("%type%", typeName)
                            .replace("%count%", String.valueOf(itemCount))
                            .replace("%status%", status);
                    MessageUtils.sendColorized(sender, formatted);
                }
            };

            if (Bukkit.isPrimaryThread()) {
                sendInfoTask.run();
            } else {
                Bukkit.getScheduler().runTask(plugin, sendInfoTask);
            }
        });
    }

    private TargetPlayer resolveCommandTarget(CommandSender sender, String targetArg) {
        FileConfiguration config = plugin.getConfig();

        if (targetArg == null || targetArg.isEmpty()) {
            if (!(sender instanceof Player player)) {
                MessageUtils.sendMessage(sender, config.getString("messages.must-be-player", "&cOnly in-game players can use this command."));
                return null;
            }
            return new TargetPlayer(player.getUniqueId(), player.getName());
        }

        if (!sender.hasPermission("mailbox.admin")) {
            MessageUtils.sendMessage(sender, config.getString("messages.no-permission", "&cYou do not have permission to execute this command."));
            return null;
        }

        Optional<TargetPlayer> resolved = findKnownPlayer(targetArg);
        if (resolved.isEmpty()) {
            String template = config.getString("messages.player-not-found",
                    "&cPlayer &e%player% &cwas not found (they must have joined the server before).");
            MessageUtils.sendColorized(sender, MessageUtils.colorize(template).replace("%player%", targetArg));
            return null;
        }

        return resolved.get();
    }

    private Optional<TargetPlayer> findKnownPlayer(String name) {
        Player exactOnline = Bukkit.getPlayerExact(name);
        if (exactOnline != null) {
            return Optional.of(new TargetPlayer(exactOnline.getUniqueId(), exactOnline.getName()));
        }

        if (GET_OFFLINE_PLAYER_IF_CACHED_METHOD != null) {
            try {
                Object result = GET_OFFLINE_PLAYER_IF_CACHED_METHOD.invoke(null, name);
                if (result instanceof OfflinePlayer cached && cached.getName() != null) {
                    return Optional.of(new TargetPlayer(cached.getUniqueId(), cached.getName()));
                }
            } catch (Exception ignored) {
            }
        }

        for (OfflinePlayer offline : Bukkit.getOfflinePlayers()) {
            String offlineName = offline.getName();
            if (offlineName != null && offlineName.equalsIgnoreCase(name)) {
                return Optional.of(new TargetPlayer(offline.getUniqueId(), offlineName));
            }
        }

        return Optional.empty();
    }

    private void sendHelp(CommandSender sender) {
        FileConfiguration config = plugin.getConfig();
        List<String> helpLines = config.getStringList("messages.help");
        if (helpLines.isEmpty()) {
            helpLines = Arrays.asList(
                    "&6==== Mailbox Commands ====",
                    "&e/mailbox set &7- Designate the container you are looking at as your mailbox.",
                    "&e/mailbox remove &7- Remove your existing mailbox designation.",
                    "&e/mailbox info &7- Check the location and contents of your mailbox."
            );
        }

        for (String line : helpLines) {
            MessageUtils.sendMessage(sender, line);
        }

        if (sender.hasPermission("mailbox.admin")) {
            List<String> adminLines = config.getStringList("messages.admin-help");
            if (adminLines.isEmpty()) {
                adminLines = Arrays.asList(
                        "&e/mailbox set <player> &7- Set another player's mailbox (Admin).",
                        "&e/mailbox remove <player> &7- Remove another player's mailbox (Admin).",
                        "&e/mailbox info <player> &7- Inspect another player's mailbox (Admin).",
                        "&e/mailbox reload &7- Reload plugin configuration (Admin)."
                );
            }
            for (String line : adminLines) {
                MessageUtils.sendMessage(sender, line);
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> completions = new ArrayList<>(SUBCOMMANDS);
            if (sender.hasPermission("mailbox.admin")) {
                completions.add("reload");
            }
            return StringUtil.copyPartialMatches(args[0], completions, new ArrayList<>());
        }

        if (args.length == 2 && sender.hasPermission("mailbox.admin") && PLAYER_TARGET_SUBCOMMANDS.contains(args[0].toLowerCase(Locale.ROOT))) {
            List<String> playerNames = new ArrayList<>();
            for (Player online : Bukkit.getOnlinePlayers()) {
                playerNames.add(online.getName());
            }
            return StringUtil.copyPartialMatches(args[1], playerNames, new ArrayList<>());
        }

        return Collections.emptyList();
    }
}
