package com.mailboxes.command;

import com.mailboxes.MailboxPlugin;
import com.mailboxes.config.MailboxConfig;
import com.mailboxes.manager.MailboxManager;
import com.mailboxes.model.BlockLocation;
import com.mailboxes.model.Mailbox;
import com.mailboxes.util.MessageUtils;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.StringUtil;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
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

    private static final List<String> SUBCOMMANDS = List.of("set", "remove", "info", "help");
    private static final List<String> ADMIN_SUBCOMMANDS = List.of("set", "remove", "info", "help", "reload");
    private static final Set<String> PLAYER_TARGET_SUBCOMMANDS = Set.of("set", "create", "remove", "unset", "delete", "info");

    private static final String STATUS_MAIL_SELF = MessageUtils.colorize("&#86EFACYou have mail waiting");
    private static final String STATUS_MAIL_OTHER = MessageUtils.colorize("&#86EFACMail waiting");
    private static final String STATUS_EMPTY = MessageUtils.colorize("&#A8B3C2Empty");

    private record TargetPlayer(UUID uuid, String name) {
    }

    public MailboxCommand(MailboxPlugin plugin) {
        this.plugin = plugin;
        this.mailboxManager = plugin.getMailboxManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        String targetArg = args.length >= 2 ? args[1] : null;

        switch (sub) {
            case "reload":
                if (!sender.hasPermission("mailbox.admin")) {
                    MessageUtils.sendColorized(sender, MailboxConfig.NO_PERMISSION);
                    return true;
                }
                plugin.reloadConfig();
                mailboxManager.reloadConfig();
                MessageUtils.sendColorized(sender, MailboxConfig.RELOADED);
                break;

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

            case "help":
            default:
                sendHelp(sender);
                break;
        }

        return true;
    }

    private void handleSet(CommandSender sender, String targetArg) {
        if (!(sender instanceof Player player)) {
            MessageUtils.sendColorized(sender, MailboxConfig.MUST_BE_PLAYER);
            return;
        }

        TargetPlayer target = resolveCommandTarget(sender, targetArg);
        if (target == null) {
            return;
        }

        boolean isSelf = target.uuid().equals(player.getUniqueId());

        Location eyeLoc = player.getEyeLocation();
        RayTraceResult rayTrace = player.getWorld().rayTraceBlocks(
                eyeLoc,
                eyeLoc.getDirection(),
                5.0,
                FluidCollisionMode.NEVER,
                true
        );

        Block targetBlock = rayTrace != null ? rayTrace.getHitBlock() : null;
        if (targetBlock == null || targetBlock.getType().isAir()) {
            MessageUtils.sendColorized(player, MailboxConfig.NOT_LOOKING_AT_CONTAINER);
            return;
        }

        boolean allowed = mailboxManager.isContainerAllowed(targetBlock.getType());
        BlockState state = targetBlock.getState();
        if (!(state instanceof Container)) {
            MessageUtils.sendColorized(player, MailboxConfig.NOT_LOOKING_AT_CONTAINER);
            return;
        }

        if (!allowed) {
            MessageUtils.sendColorized(player, MailboxConfig.CONTAINER_TYPE_NOT_ALLOWED);
            return;
        }

        Optional<Mailbox> existing = mailboxManager.getMailboxAt(targetBlock);
        if (existing.isPresent()) {
            if (existing.get().getOwnerUuid().equals(target.uuid())) {
                if (isSelf) {
                    MessageUtils.sendColorized(player, MailboxConfig.ALREADY_CLAIMED_BY_YOU);
                } else {
                    MessageUtils.sendColorized(player, MailboxConfig.ALREADY_CLAIMED_BY_TARGET.replace("%player%", target.name()));
                }
                return;
            }
            MessageUtils.sendColorized(player, MailboxConfig.ALREADY_CLAIMED);
            return;
        }

        boolean registered = mailboxManager.registerMailbox(target.uuid(), targetBlock, state);
        if (registered) {
            String coords = BlockLocation.formatCoordinates(
                    targetBlock.getWorld().getName(),
                    targetBlock.getX(),
                    targetBlock.getY(),
                    targetBlock.getZ()
            );
            String successMsg;
            if (isSelf) {
                successMsg = MailboxConfig.MAILBOX_SET.replace("%location%", coords);
            } else {
                successMsg = MailboxConfig.MAILBOX_SET_OTHER
                        .replace("%player%", target.name())
                        .replace("%location%", coords);
            }
            MessageUtils.sendColorized(player, successMsg);
            MessageUtils.playSound(player, "entity.player.levelup", 1.0f, 1.5f);
        } else {
            MessageUtils.sendColorized(player, MailboxConfig.ALREADY_CLAIMED);
        }
    }

    private void handleRemove(CommandSender sender, String targetArg) {
        TargetPlayer target = resolveCommandTarget(sender, targetArg);
        if (target == null) {
            return;
        }

        boolean isSelf = (sender instanceof Player player) && target.uuid().equals(player.getUniqueId());
        boolean removed = mailboxManager.removeMailbox(target.uuid());

        if (removed) {
            if (isSelf) {
                MessageUtils.sendColorized(sender, MailboxConfig.MAILBOX_REMOVED);
            } else {
                MessageUtils.sendColorized(sender, MailboxConfig.MAILBOX_REMOVED_OTHER.replace("%player%", target.name()));
                mailboxManager.notifyOrQueueRemoval(target.uuid(), MailboxManager.RemovalReason.REMOVED);
            }
            if (sender instanceof Player player) {
                MessageUtils.playSound(player, "block.chest.close", 1.0f, 1.0f);
            }
        } else {
            sendNoMailboxFound(sender, target, isSelf);
        }
    }

    private void handleInfo(CommandSender sender, String targetArg) {
        TargetPlayer target = resolveCommandTarget(sender, targetArg);
        if (target == null) {
            return;
        }

        boolean isSelf = (sender instanceof Player player) && target.uuid().equals(player.getUniqueId());
        Optional<Mailbox> mailboxOpt = mailboxManager.getMailboxByOwner(target.uuid());

        if (mailboxOpt.isEmpty()) {
            sendNoMailboxFound(sender, target, isSelf);
            return;
        }

        Mailbox mailbox = mailboxOpt.get();
        mailbox.getInventoryAsync(plugin).thenAccept(inventory -> {
            Runnable sendInfoTask = () -> {
                if (!mailboxManager.isMailboxActive(mailbox)) {
                    return;
                }
                if (sender instanceof Player player && !player.isOnline()) {
                    return;
                }

                if (mailboxManager.removeMailboxIfInvalid(mailbox)) {
                    if (isSelf) {
                        MessageUtils.sendColorized(sender, MailboxConfig.MAILBOX_MISSING_OWNER);
                    } else {
                        MessageUtils.sendColorized(sender, MailboxConfig.MAILBOX_MISSING_OTHER.replace("%player%", target.name()));
                        mailboxManager.notifyOrQueueRemoval(target.uuid(), MailboxManager.RemovalReason.DESTROYED);
                    }
                    return;
                }

                int itemCount = Mailbox.countItemsInInventory(inventory);
                String status = itemCount > 0 ? (isSelf ? STATUS_MAIL_SELF : STATUS_MAIL_OTHER) : STATUS_EMPTY;
                String typeName = mailbox.getContainerTypeName();
                String locationStr = mailbox.getPrimaryLocation().formatCoordinates();
                List<String> lines = isSelf ? MailboxConfig.INFO_FORMAT : MailboxConfig.INFO_FORMAT_OTHER;

                for (String line : lines) {
                    String formatted = line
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

    private void sendNoMailboxFound(CommandSender sender, TargetPlayer target, boolean isSelf) {
        if (isSelf) {
            MessageUtils.sendColorized(sender, MailboxConfig.NO_MAILBOX_FOUND);
        } else {
            MessageUtils.sendColorized(sender, MailboxConfig.NO_MAILBOX_FOUND_OTHER.replace("%player%", target.name()));
        }
    }

    private TargetPlayer resolveCommandTarget(CommandSender sender, String targetArg) {
        if (targetArg == null || targetArg.isEmpty()) {
            if (!(sender instanceof Player player)) {
                MessageUtils.sendColorized(sender, MailboxConfig.MUST_BE_PLAYER);
                return null;
            }
            return new TargetPlayer(player.getUniqueId(), player.getName());
        }

        if (!sender.hasPermission("mailbox.admin")) {
            MessageUtils.sendColorized(sender, MailboxConfig.NO_PERMISSION);
            return null;
        }

        Optional<TargetPlayer> resolved = findKnownPlayer(targetArg);
        if (resolved.isEmpty()) {
            MessageUtils.sendColorized(sender, MailboxConfig.PLAYER_NOT_FOUND.replace("%player%", targetArg));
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
        for (String line : MailboxConfig.HELP) {
            MessageUtils.sendColorized(sender, line);
        }

        if (sender.hasPermission("mailbox.admin")) {
            for (String line : MailboxConfig.ADMIN_HELP) {
                MessageUtils.sendColorized(sender, line);
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> completions = sender.hasPermission("mailbox.admin") ? ADMIN_SUBCOMMANDS : SUBCOMMANDS;
            return StringUtil.copyPartialMatches(args[0], completions, new ArrayList<>());
        }

        if (args.length == 2 && sender.hasPermission("mailbox.admin") && PLAYER_TARGET_SUBCOMMANDS.contains(args[0].toLowerCase(Locale.ROOT))) {
            String prefix = args[1];
            List<String> matches = new ArrayList<>();
            for (Player online : Bukkit.getOnlinePlayers()) {
                String name = online.getName();
                if (StringUtil.startsWithIgnoreCase(name, prefix)) {
                    matches.add(name);
                }
            }
            Collections.sort(matches, String.CASE_INSENSITIVE_ORDER);
            return matches;
        }

        return Collections.emptyList();
    }
}
