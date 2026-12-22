package de.fightyfinn.ticket;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.function.Consumer;

final class Listeners implements Listener {
    private final TicketPlugin pl;

    Listeners(TicketPlugin pl) { this.pl = pl; }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true); // the player's own inventory is locked too, so nothing can be shifted in
        ClickType click = e.getClick();
        if (e.getRawSlot() >= m.size() || !(e.getWhoClicked() instanceof Player p)) return;
        if (click != ClickType.LEFT && click != ClickType.RIGHT && click != ClickType.SHIFT_LEFT && click != ClickType.SHIFT_RIGHT) return;
        Consumer<ClickType> action = m.actions.get(e.getRawSlot());
        if (action == null) return;
        pl.sound(p, "ui.button.click", 1f);
        // Menus must not be opened inside the click event. The check stops a fast second click on the old menu.
        pl.sched.on(p, () -> {
            if (p.getOpenInventory().getTopInventory().getHolder() == m) action.accept(click);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @SuppressWarnings("deprecation") // Paper prefers its own chat event, but only this one exists everywhere
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        if (pl.prompts.answer(e.getPlayer(), e.getMessage())) e.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { pl.service.joined(e.getPlayer()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pl.prompts.forget(e.getPlayer().getUniqueId());
        pl.menus.forget(e.getPlayer().getUniqueId());
    }
}
