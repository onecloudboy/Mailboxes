package com.mailboxes;

import com.mailboxes.command.MailboxCommand;
import com.mailboxes.listener.MailboxDepositListener;
import com.mailboxes.listener.MailboxJoinListener;
import com.mailboxes.listener.MailboxProtectionListener;
import com.mailboxes.manager.MailboxManager;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

public final class MailboxPlugin extends JavaPlugin {

    private static MailboxPlugin instance;
    private MailboxManager mailboxManager;

    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();

        this.mailboxManager = new MailboxManager(this);
        this.mailboxManager.load();

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new MailboxDepositListener(this), this);
        pm.registerEvents(new MailboxJoinListener(this), this);
        pm.registerEvents(new MailboxProtectionListener(this), this);

        PluginCommand mailboxCmd = getCommand("mailbox");
        if (mailboxCmd != null) {
            MailboxCommand executor = new MailboxCommand(this);
            mailboxCmd.setExecutor(executor);
            mailboxCmd.setTabCompleter(executor);
        } else {
            getLogger().severe("Failed to find command 'mailbox' in plugin.yml!");
        }

        getLogger().info("Mailboxes has been enabled successfully!");
    }

    @Override
    public void onDisable() {
        if (mailboxManager != null) {
            mailboxManager.save(false);
        }
        getLogger().info("Mailboxes has been disabled and data saved.");
    }

    public static MailboxPlugin getInstance() {
        return instance;
    }

    public MailboxManager getMailboxManager() {
        return mailboxManager;
    }
}
