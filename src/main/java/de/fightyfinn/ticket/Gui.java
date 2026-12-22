package de.fightyfinn.ticket;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Builds items and titles from gui.yml. The file is only read after loading, so any thread may use it. */
final class Gui {
    private final FileConfiguration cfg;
    private final boolean smallCaps;
    private final DateTimeFormatter date;

    Gui(FileConfiguration cfg) {
        this.cfg = cfg;
        smallCaps = cfg.getBoolean("small-caps", true);
        DateTimeFormatter f;
        try {
            f = DateTimeFormatter.ofPattern(cfg.getString("date-format", "dd.MM.yyyy HH:mm"));
        } catch (IllegalArgumentException e) {
            f = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
        }
        date = f.withZone(ZoneId.systemDefault());
    }

    String title(String path, Object... kv) { return Text.fill(caps(cfg.getString(path, "")), kv); }

    int rows(String menu) { return Math.clamp(cfg.getInt(menu + ".rows", 3), 1, 6); }

    int slot(String path) { return cfg.getInt(path + ".slot", -1); }

    int number(String path) { return cfg.getInt(path); }

    String word(String key) { return Text.color(cfg.getString("words." + key, key)); }

    String text(String path) { return Text.color(cfg.getString(path, "")); }

    String time(long millis) { return date.format(Instant.ofEpochMilli(millis)); }

    String caps(String s) { return smallCaps ? Text.smallCaps(Text.color(s)) : Text.color(s); }

    ItemStack item(String path, Object... kv) {
        Material m = Material.matchMaterial(cfg.getString(path + ".material", "PAPER"));
        return item(path, m == null || !m.isItem() || m.isAir() ? Material.PAPER : m, null, kv);
    }

    ItemStack item(String path, Material material, String name, Object... kv) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName("§r" + (name != null ? caps(name) : Text.fill(caps(cfg.getString(path + ".name", "")), kv)));
        List<String> lore = new ArrayList<>();
        for (String raw : cfg.getStringList(path + ".lore")) {
            String line = Text.color(raw);
            if (line.contains("{message}")) {
                String text = "";
                for (int i = 0; i + 1 < kv.length; i += 2) if (kv[i].equals("message")) text = String.valueOf(kv[i + 1]);
                for (String part : Text.wrap(text, 40)) lore.add(line.replace("{message}", part));
            } else if (line.equals("{unread}")) {
                String filled = Text.fill(line, kv);
                if (!filled.isEmpty()) lore.add(filled);
            } else {
                lore.add(Text.fill(line, kv));
            }
        }
        meta.setLore(lore);
        meta.addItemFlags(ItemFlag.values()); // hides attack damage, map ids and so on
        item.setItemMeta(meta);
        return item;
    }
}
