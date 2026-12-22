package de.fightyfinn.ticket;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.function.Consumer;
import java.util.logging.Level;

/** Runs work on the right thread: the main thread on Bukkit/Spigot/Paper, the player's region on Folia. */
final class Sched {
    private final Plugin plugin;
    private Method getScheduler, run, teleportAsync;

    Sched(Plugin plugin) {
        this.plugin = plugin;
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            getScheduler = Entity.class.getMethod("getScheduler");
            run = getScheduler.getReturnType().getMethod("run", Plugin.class, Consumer.class, Runnable.class);
            teleportAsync = Entity.class.getMethod("teleportAsync", Location.class);
        } catch (ReflectiveOperationException e) {
            run = null; // not Folia
        }
    }

    boolean folia() { return run != null; }

    /** Next tick, on the thread that owns this player. Does nothing if the player left. */
    void on(Player p, Runnable task) {
        if (!plugin.isEnabled()) return;
        if (run == null) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) task.run();
            });
            return;
        }
        try {
            Consumer<Object> consumer = ignored -> task.run();
            run.invoke(getScheduler.invoke(p), plugin, consumer, null);
        } catch (ReflectiveOperationException e) {
            plugin.getLogger().log(Level.WARNING, "Can't schedule a task", e);
        }
    }

    void teleport(Player p, Location to) {
        if (run == null) {
            p.teleport(to);
            return;
        }
        try {
            teleportAsync.invoke(p, to);
        } catch (ReflectiveOperationException e) {
            plugin.getLogger().log(Level.WARNING, "Can't teleport", e);
        }
    }
}
