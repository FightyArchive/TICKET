package de.fightyfinn.ticket;

import org.bukkit.Bukkit;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** An open chest menu. Being the holder is what marks an inventory as ours. */
final class Menu implements InventoryHolder {
    private final Inventory inventory;
    final Map<Integer, Consumer<ClickType>> actions = new HashMap<>();
    /** Ticket shown here, or 0. Used to refresh the view when something changes. */
    int ticketId;
    Runnable refresh;

    @SuppressWarnings("deprecation") // the String title is the only one Bukkit and Spigot have
    Menu(String title, int rows) {
        inventory = Bukkit.createInventory(this, Math.clamp(rows, 1, 6) * 9, title);
    }

    int size() { return inventory.getSize(); }

    void set(int slot, ItemStack item, Consumer<ClickType> action) {
        if (slot < 0 || slot >= inventory.getSize()) return;
        inventory.setItem(slot, item);
        if (action == null) actions.remove(slot);
        else actions.put(slot, action);
    }

    @Override
    public Inventory getInventory() { return inventory; }
}
