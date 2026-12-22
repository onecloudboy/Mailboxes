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

    private static final String STATUS_MAIL_SELF = MessageUtils.colorize("&aYou have mail waiting!");
    private static final String STATUS_MAIL_OTHER = MessageUtils.colorize("&aMail waiting");
    private static final String STATUS_EMPTY = MessageUtils.colorize("&7Empty");

    private record TargetPlayer(UUID uuid, String name) {
    }

    public MailboxCommand(MailboxPlugin plugin) {
        this.plugin = plugin;
        this.mailboxManager = plugin.getMailboxManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        MailboxConfig cfg = mailboxManager.getConfig();

        if (args.length == 0) {
            sendHelp(sender, cfg);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        String targetArg = args.length >= 2 ? args[1] : null;

        switch (sub) {
            case "reload":
                if (!sender.hasPermission("mailbox.admin")) {
                    MessageUtils.sendColorized(sender, cfg.noPermission());
                    return true;
                }
                plugin.reloadConfig();
                mailboxManager.reloadConfig();
                MessageUtils.sendColorized(sender, mailboxManager.getConfig().reloaded());
                break;

            case "set":
            case "create":
                handleSet(sender, cfg, targetArg);
                break;

            case "remove":
            case "unset":
            case "delete":
                handleRemove(sender, cfg, targetArg);
                break;

            case "info":
                handleInfo(sender, cfg, targetArg);
                break;

            case "help":
            default:
                sendHelp(sender, cfg);
                break;
        }

        return true;
    }

    private void handleSet(CommandSender sender, MailboxConfig cfg, String targetArg) {
        if (!(sender instanceof Player player)) {
            MessageUtils.sendColorized(sender, cfg.mustBePlayer());
            return;
        }

        TargetPlayer target = resolveCommandTarget(sender, cfg, targetArg);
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
            MessageUtils.sendColorized(player, cfg.notLookingAtContainer());
            return;
        }

        boolean allowed = mailboxManager.isContainerAllowed(targetBlock.getType());
        BlockState state = targetBlock.getState();
        if (!(state instanceof Container)) {
            MessageUtils.sendColorized(player, cfg.notLookingAtContainer());
            return;
        }

        if (!allowed) {
            MessageUtils.sendColorized(player, cfg.containerTypeNotAllowed());
            return;
        }

        Optional<Mailbox> existing = mailboxManager.getMailboxAt(targetBlock);
        if (existing.isPresent()) {
            if (existing.get().getOwnerUuid().equals(target.uuid())) {
                if (isSelf) {
                    MessageUtils.sendColorized(player, cfg.alreadyClaimedByYou());
                } else {
                    MessageUtils.sendColorized(player, cfg.alreadyClaimedByTarget().replace("%player%", target.name()));
                }
                return;
            }
            MessageUtils.sendColorized(player, cfg.alreadyClaimed());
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
                successMsg = cfg.mailboxSet().replace("%location%", coords);
            } else {
                successMsg = cfg.mailboxSetOther()
                        .replace("%player%", target.name())
                        .replace("%location%", coords);
            }
            MessageUtils.sendColorized(player, successMsg);
            MessageUtils.playSound(player, "entity.player.levelup", 1.0f, 1.5f);
        } else {
            MessageUtils.sendColorized(player, cfg.alreadyClaimed());
        }
    }

    private void handleRemove(CommandSender sender, MailboxConfig cfg, String targetArg) {
        TargetPlayer target = resolveCommandTarget(sender, cfg, targetArg);
        if (target == null) {
            return;
        }

        boolean isSelf = (sender instanceof Player player) && target.uuid().equals(player.getUniqueId());
        boolean removed = mailboxManager.removeMailbox(target.uuid());

        if (removed) {
            if (isSelf) {
                MessageUtils.sendColorized(sender, cfg.mailboxRemoved());
            } else {
                MessageUtils.sendColorized(sender, cfg.mailboxRemovedOther().replace("%player%", target.name()));
            }
            if (sender instanceof Player player) {
                MessageUtils.playSound(player, "block.chest.close", 1.0f, 1.0f);
            }
        } else {
            sendNoMailboxFound(sender, cfg, target, isSelf);
        }
    }

    private void handleInfo(CommandSender sender, MailboxConfig cfg, String targetArg) {
        TargetPlayer target = resolveCommandTarget(sender, cfg, targetArg);
        if (target == null) {
            return;
        }

        boolean isSelf = (sender instanceof Player player) && target.uuid().equals(player.getUniqueId());
        Optional<Mailbox> mailboxOpt = mailboxManager.getMailboxByOwner(target.uuid());

        if (mailboxOpt.isEmpty()) {
            sendNoMailboxFound(sender, cfg, target, isSelf);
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

                MailboxConfig liveCfg = mailboxManager.getConfig();
                int itemCount = Mailbox.countItemsInInventory(inventory);
                String status = itemCount > 0 ? (isSelf ? STATUS_MAIL_SELF : STATUS_MAIL_OTHER) : STATUS_EMPTY;
                String typeName = mailbox.getContainerTypeName();
                String locationStr = mailbox.getPrimaryLocation().formatCoordinates();
                List<String> lines = isSelf ? liveCfg.infoFormat() : liveCfg.infoFormatOther();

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

    private void sendNoMailboxFound(CommandSender sender, MailboxConfig cfg, TargetPlayer target, boolean isSelf) {
        if (isSelf) {
            MessageUtils.sendColorized(sender, cfg.noMailboxFound());
        } else {
            MessageUtils.sendColorized(sender, cfg.noMailboxFoundOther().replace("%player%", target.name()));
        }
    }

    private TargetPlayer resolveCommandTarget(CommandSender sender, MailboxConfig cfg, String targetArg) {
        if (targetArg == null || targetArg.isEmpty()) {
            if (!(sender instanceof Player player)) {
                MessageUtils.sendColorized(sender, cfg.mustBePlayer());
                return null;
            }
            return new TargetPlayer(player.getUniqueId(), player.getName());
        }

        if (!sender.hasPermission("mailbox.admin")) {
            MessageUtils.sendColorized(sender, cfg.noPermission());
            return null;
        }

        Optional<TargetPlayer> resolved = findKnownPlayer(targetArg);
        if (resolved.isEmpty()) {
            MessageUtils.sendColorized(sender, cfg.playerNotFound().replace("%player%", targetArg));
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

    private void sendHelp(CommandSender sender, MailboxConfig cfg) {
        for (String line : cfg.help()) {
            MessageUtils.sendColorized(sender, line);
        }

        if (sender.hasPermission("mailbox.admin")) {
            for (String line : cfg.adminHelp()) {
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
