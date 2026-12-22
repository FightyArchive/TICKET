package de.fightyfinn.ticket;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class TicketPlugin extends JavaPlugin {
    private volatile Settings settings;
    private volatile Gui gui;
    private volatile FileConfiguration messages;
    private TicketStore store;
    private ScheduledExecutorService timer;

    Sched sched;
    TicketService service;
    Prompts prompts;
    Menus menus;
    Discord discord;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadAll();
        store = new TicketStore(getDataFolder().toPath().resolve("tickets"), getLogger());
        try {
            store.load();
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Can't open the ticket folder, the plugin is turned off", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        sched = new Sched(this);
        discord = new Discord(getLogger());
        service = new TicketService(this, store);
        prompts = new Prompts(this);
        menus = new Menus(this);
        getServer().getPluginManager().registerEvents(new Listeners(this), this);
        TicketCommand command = new TicketCommand(this);
        PluginCommand ticket = Objects.requireNonNull(getCommand("ticket"));
        ticket.setExecutor(command);
        ticket.setTabCompleter(command);
        timer = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "TICKET-Timer"));
        timer.scheduleWithFixedDelay(() -> {
            try {
                service.closeInactive();
            } catch (RuntimeException e) {
                getLogger().log(Level.WARNING, "Auto close failed", e);
            }
        }, 1, 10, TimeUnit.MINUTES);
        getLogger().info(store.all().size() + " tickets loaded" + (sched.folia() ? " (Folia mode)" : ""));
    }

    @Override
    public void onDisable() {
        if (timer != null) timer.shutdownNow();
        // Without the listener an open menu would hand out its items.
        for (Player p : Bukkit.getOnlinePlayers()) {
            try {
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
            } catch (RuntimeException ignored) {
                // Folia refuses this from another region; there the server is stopping anyway.
            }
        }
        if (store != null) store.shutdown();
    }

    Settings settings() { return settings; }

    Gui gui() { return gui; }

    synchronized void reloadAll() {
        reloadConfig();
        settings = Settings.read(getConfig());
        messages = load("messages.yml");
        gui = new Gui(load("gui.yml"));
    }

    /** Changes config.yml and publishes the new settings. */
    synchronized void edit(Consumer<FileConfiguration> change) {
        change.accept(getConfig());
        saveConfig();
        settings = Settings.read(getConfig());
    }

    private FileConfiguration load(String name) {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) saveResource(name, false);
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        try (Reader r = new InputStreamReader(Objects.requireNonNull(getResource(name)), StandardCharsets.UTF_8)) {
            cfg.setDefaults(YamlConfiguration.loadConfiguration(r)); // missing keys fall back to the built-in text
        } catch (IOException e) {
            getLogger().log(Level.WARNING, "Can't read the built-in " + name, e);
        }
        return cfg;
    }

    void msg(org.bukkit.command.CommandSender to, String key, Object... kv) {
        String text = messages.getString(key, "");
        if (text.isEmpty()) return;
        to.sendMessage(Text.color(messages.getString("prefix", "")) + Text.fill(Text.color(text), kv));
    }

    void sound(Player p, String sound, float pitch) {
        if (settings.sounds()) p.playSound(p.getLocation(), sound, 0.7f, pitch);
    }
}
