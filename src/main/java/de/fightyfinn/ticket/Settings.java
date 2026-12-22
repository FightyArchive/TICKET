package de.fightyfinn.ticket;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Read-only copy of config.yml, replaced as a whole after each change. */
record Settings(int maxOpen, int cooldown, int minLength, int autoCloseDays, boolean sounds, boolean joinReminder,
                boolean rating, String webhook, Map<String, Category> categories) {

    record Category(String id, String name, Material icon, String description, boolean askPlayer) {}

    static final int MAX_CATEGORIES = 21;

    static Settings read(FileConfiguration c) {
        Map<String, Category> cats = new LinkedHashMap<>();
        ConfigurationSection all = c.getConfigurationSection("categories");
        if (all != null) {
            for (String id : all.getKeys(false)) {
                ConfigurationSection s = all.getConfigurationSection(id);
                if (s == null || cats.size() >= MAX_CATEGORIES) continue;
                Material icon = Material.matchMaterial(s.getString("icon", "PAPER"));
                cats.put(id, new Category(id, s.getString("name", id),
                        icon == null || !icon.isItem() || icon.isAir() ? Material.PAPER : icon,
                        s.getString("description", ""), s.getBoolean("ask-player")));
            }
        }
        return new Settings(Math.max(1, c.getInt("settings.max-open", 3)), Math.max(0, c.getInt("settings.cooldown", 60)),
                Math.max(1, c.getInt("settings.min-length", 10)), Math.max(0, c.getInt("settings.auto-close-days", 7)),
                c.getBoolean("settings.sounds", true), c.getBoolean("settings.join-reminder", true),
                c.getBoolean("settings.rating", true), c.getString("discord-webhook", ""),
                Collections.unmodifiableMap(cats));
    }
}
