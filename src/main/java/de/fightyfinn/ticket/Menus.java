package de.fightyfinn.ticket;

import de.fightyfinn.ticket.Settings.Category;
import de.fightyfinn.ticket.Ticket.Kind;
import de.fightyfinn.ticket.Ticket.Message;
import de.fightyfinn.ticket.Ticket.Priority;
import de.fightyfinn.ticket.Ticket.Status;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Every screen of the plugin. All methods must run on the player's own thread. */
final class Menus {
    private enum Sort { PRIORITY, NEWEST, OLDEST }

    /** What a staff member filtered for. A null status or category means all. */
    private record Filter(Status status, String category, Sort sort) {}

    private static final Filter START = new Filter(Status.OPEN, null, Sort.PRIORITY);
    private static final int MESSAGES = 36;

    private final TicketPlugin pl;
    private final Map<UUID, Filter> filters = new ConcurrentHashMap<>();

    Menus(TicketPlugin pl) { this.pl = pl; }

    void forget(UUID id) { filters.remove(id); }

    private Gui g() { return pl.gui(); }

    private void button(Menu m, String path, Consumer<ClickType> action, Object... kv) {
        m.set(g().slot(path), g().item(path, kv), action);
    }

    private void back(Menu m, Runnable to) {
        int slot = g().slot("common.back"); // -1 = bottom left corner
        m.set(slot < 0 ? m.size() - 9 : slot, g().item("common.back"), c -> to.run());
    }

    private void open(Player p, Menu m) { p.openInventory(m.getInventory()); }

    /** Puts the items of one page into the slots 0..perPage-1 and adds the page arrows. */
    private <T> void paged(Menu m, List<T> all, int perPage, int page, BiConsumer<Integer, T> put, Consumer<Integer> turn) {
        int pages = Math.max(1, (all.size() + perPage - 1) / perPage);
        int now = Math.clamp(page, 0, pages - 1);
        for (int i = 0; i < perPage && now * perPage + i < all.size(); i++) put.accept(i, all.get(now * perPage + i));
        if (now > 0) m.set(m.size() - 7, g().item("common.previous", "page", now + 1, "pages", pages), c -> turn.accept(now - 1));
        if (now < pages - 1) m.set(m.size() - 1, g().item("common.next", "page", now + 1, "pages", pages), c -> turn.accept(now + 1));
    }

    void main(Player p) {
        Menu m = new Menu(g().title("main.title"), g().rows("main"));
        List<Ticket> own = pl.service.of(p);
        button(m, "main.create", c -> { if (pl.service.mayCreate(p)) categories(p); },
                "open", own.stream().filter(t -> !t.closed()).count(), "max", pl.settings().maxOpen());
        boolean staff = p.hasPermission(TicketService.STAFF);
        int mine = staff ? g().slot("main.mine") : g().number("main.mine.player-slot");
        m.set(mine, g().item("main.mine", "unread", own.stream().filter(Ticket::unreadOwner).count()), c -> mine(p, 0));
        if (staff) button(m, "main.staff", c -> queue(p, 0), "waiting", pl.service.waiting());
        if (p.hasPermission(TicketService.ADMIN)) button(m, "main.admin", c -> admin(p));
        open(p, m);
    }

    void categories(Player p) {
        List<Category> all = List.copyOf(pl.settings().categories().values());
        int[] slots = Text.centered(all.size());
        Menu m = new Menu(g().title("categories.title"), 2 + Math.max(1, (all.size() + 6) / 7));
        for (int i = 0; i < slots.length; i++) {
            Category cat = all.get(i);
            m.set(slots[i], g().item("categories.item", cat.icon(), cat.name(), "description", Text.color(cat.description())), c -> {
                if (cat.askPlayer()) players(p, cat, 0);
                else write(p, cat, null);
            });
        }
        back(m, () -> main(p));
        open(p, m);
    }

    private void write(Player p, Category cat, String target) {
        pl.prompts.ask(p, "ask-text", pl.settings().minLength(), text -> pl.service.create(p, cat.id(), target, text));
    }

    private void players(Player p, Category cat, int page) {
        Menu m = new Menu(g().title("players.title"), 6);
        List<Player> online = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p) && p.canSee(o)) online.add(o); // vanished staff stays hidden
        online.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        paged(m, online, 45, page, (slot, o) -> {
            ItemStack head = g().item("players.item", Material.PLAYER_HEAD, null, "player", o.getName());
            if (head.getItemMeta() instanceof SkullMeta skull) {
                skull.setOwningPlayer(o);
                head.setItemMeta(skull);
            }
            String name = o.getName();
            m.set(slot, head, c -> write(p, cat, name));
        }, to -> players(p, cat, to));
        button(m, "players.skip", c -> write(p, cat, null));
        back(m, () -> categories(p));
        open(p, m);
    }

    void mine(Player p, int page) {
        Menu m = new Menu(g().title("list.title"), 6);
        list(p, m, pl.service.of(p), page, false, to -> mine(p, to));
        back(m, () -> main(p));
        open(p, m);
    }

    void queue(Player p, int page) {
        if (!p.hasPermission(TicketService.STAFF)) {
            pl.msg(p, "no-permission");
            return;
        }
        Filter f = filters.getOrDefault(p.getUniqueId(), START);
        List<String> cats = List.copyOf(pl.settings().categories().keySet());
        String category = f.category() != null && cats.contains(f.category()) ? f.category() : null;
        Comparator<Ticket> order = switch (f.sort()) {
            case PRIORITY -> Comparator.<Ticket, Priority>comparing(Ticket::priority, Comparator.reverseOrder()).thenComparing(t -> t.created);
            case NEWEST -> Comparator.<Ticket, Long>comparing(t -> t.created).reversed();
            case OLDEST -> Comparator.comparing(t -> t.created);
        };
        List<Ticket> found = sorted(pl.service.all().stream()
                .filter(t -> f.status() == null || t.status() == f.status())
                .filter(t -> category == null || t.category.equals(category)).toList(), order);

        Menu m = new Menu(g().title("list.staff-title"), 6);
        list(p, m, found, page, true, to -> queue(p, to));
        button(m, "list.filter-status", c -> {
            int next = f.status() == null ? 0 : f.status().ordinal() + 1;
            filter(p, new Filter(next < Status.values().length ? Status.values()[next] : null, category, f.sort()));
        }, "value", f.status() == null ? g().word("all") : g().word("status-" + f.status()));
        button(m, "list.filter-category", c -> {
            int next = category == null ? 0 : cats.indexOf(category) + 1;
            filter(p, new Filter(f.status(), next < cats.size() ? cats.get(next) : null, f.sort()));
        }, "value", category == null ? g().word("all") : Text.color(pl.settings().categories().get(category).name()));
        button(m, "list.sort", c -> filter(p, new Filter(f.status(), category, Sort.values()[(f.sort().ordinal() + 1) % 3])),
                "value", g().word("sort-" + f.sort()));
        back(m, () -> main(p));
        open(p, m);
    }

    /** A priority can change on another thread during the sort; then the unsorted list is good enough. */
    private static List<Ticket> sorted(List<Ticket> in, Comparator<Ticket> order) {
        try {
            return in.stream().sorted(order).toList();
        } catch (IllegalArgumentException changedWhileSorting) {
            return in;
        }
    }

    private void filter(Player p, Filter f) {
        filters.put(p.getUniqueId(), f);
        queue(p, 0);
    }

    private void list(Player p, Menu m, List<Ticket> tickets, int page, boolean staff, Consumer<Integer> turn) {
        if (tickets.isEmpty()) button(m, "list.empty", null);
        paged(m, tickets, 45, page, (slot, t) -> {
            Category cat = pl.settings().categories().get(t.category);
            List<Message> msgs = t.messages(false);
            boolean unread = staff ? t.unreadStaff() : t.unreadOwner();
            m.set(slot, g().item("list.item", cat == null ? Material.PAPER : cat.icon(), null, "id", t.id,
                    "category", pl.service.categoryName(t), "player", t.ownerName, "status", g().word("status-" + t.status()),
                    "priority", g().word("priority-" + t.priority()), "staff", staffName(t), "updated", g().time(t.updated()),
                    "message", msgs.isEmpty() ? "" : msgs.getLast().text(),
                    "unread", unread ? g().text("list.unread") : ""), c -> ticket(p, t.id));
        }, turn);
    }

    private String staffName(Ticket t) {
        String name = t.staffName();
        return name == null ? g().word("none") : name;
    }

    void ticket(Player p, int id) {
        if (pl.service.visible(p, id) == null) {
            pl.msg(p, "unknown-ticket");
            return;
        }
        Menu m = new Menu(g().title("ticket.title", "id", id), 6);
        m.ticketId = id;
        int[] page = {Integer.MAX_VALUE}; // starts on the last page, where the newest messages are
        m.refresh = () -> drawTicket(p, m, id, page);
        open(p, m);
        m.refresh.run();
    }

    private void drawTicket(Player p, Menu m, int id, int[] page) {
        Ticket t = pl.service.visible(p, id);
        if (t == null) { // deleted while open
            main(p);
            return;
        }
        pl.service.read(p, t);
        m.getInventory().clear();
        m.actions.clear();
        boolean staff = TicketService.staffView(p, t);
        boolean owner = t.owner.equals(p.getUniqueId());
        paged(m, t.messages(staff), MESSAGES, page[0], (slot, msg) -> {
            String path = msg.kind() == Kind.PLAYER ? "ticket.message-player"
                    : msg.kind() == Kind.STAFF ? "ticket.message-staff" : "ticket.message-note";
            m.set(slot, g().item(path, "player", msg.author(), "time", g().time(msg.time()), "message", msg.text()), null);
        }, to -> {
            page[0] = to;
            drawTicket(p, m, id, page);
        });
        String rating = t.rating() == 0 ? g().word("not-rated") : "§e" + "★".repeat(t.rating());
        button(m, "ticket.info", null, "id", id, "category", pl.service.categoryName(t), "player", t.ownerName,
                "target", t.target == null ? "-" : t.target, "status", g().word("status-" + t.status()),
                "priority", g().word("priority-" + t.priority()), "staff", staffName(t), "created", g().time(t.created),
                "rating", rating);
        if (t.closed()) {
            if (staff) button(m, "ticket.reopen", c -> pl.service.reopen(p, id));
            if (owner && t.rating() == 0 && pl.settings().rating()) button(m, "ticket.rate", c -> rating(p, id));
        } else {
            button(m, "ticket.reply", c -> askReply(p, id));
            button(m, "ticket.close", c -> confirm(p, g().title("confirm.title-close", "id", id), () -> {
                pl.service.close(p, id);
                ticket(p, id);
            }, () -> ticket(p, id)));
        }
        if (staff) {
            if (!t.closed()) button(m, "ticket.claim", c -> pl.service.claim(p, id), "staff", staffName(t));
            button(m, "ticket.priority", c -> pl.service.nextPriority(p, id), "priority", g().word("priority-" + t.priority()));
            button(m, "ticket.note", c -> pl.prompts.ask(p, "ask-note", 1, text -> {
                pl.service.note(p, id, text);
                ticket(p, id);
            }, "id", id));
            button(m, "ticket.teleport", c -> pl.service.teleport(p, id, c.isRightClick()), "world", t.world);
        }
        if (p.hasPermission(TicketService.ADMIN)) {
            button(m, "ticket.delete", c -> confirm(p, g().title("confirm.title-delete", "id", id), () -> {
                pl.service.delete(p, id);
                queue(p, 0);
            }, () -> ticket(p, id)));
        }
        back(m, () -> { if (staff) queue(p, 0); else mine(p, 0); });
    }

    void askReply(Player p, int id) {
        pl.prompts.ask(p, "ask-reply", 1, text -> {
            pl.service.reply(p, id, text);
            ticket(p, id);
        }, "id", id);
    }

    void confirm(Player p, String title, Runnable yes, Runnable no) {
        Menu m = new Menu(title, g().rows("confirm"));
        button(m, "confirm.cancel", c -> no.run());
        button(m, "confirm.accept", c -> yes.run());
        open(p, m);
    }

    private void rating(Player p, int id) {
        Menu m = new Menu(g().title("rating.title"), g().rows("rating"));
        int first = g().number("rating.first-slot");
        for (int i = 1; i <= 5; i++) {
            int stars = i;
            ItemStack item = g().item("rating.item", "stars", "★".repeat(i) + "☆".repeat(5 - i));
            item.setAmount(i);
            m.set(first + i - 1, item, c -> {
                pl.service.rate(p, id, stars);
                ticket(p, id);
            });
        }
        back(m, () -> ticket(p, id));
        open(p, m);
    }

    void admin(Player p) {
        if (!p.hasPermission(TicketService.ADMIN)) {
            pl.msg(p, "no-permission");
            return;
        }
        Settings s = pl.settings();
        Menu m = new Menu(g().title("admin.title"), g().rows("admin"));
        number(p, m, "max-open", s.maxOpen(), 1, 1, 50);
        number(p, m, "cooldown", s.cooldown(), 10, 0, 86_400);
        number(p, m, "auto-close-days", s.autoCloseDays(), 1, 0, 365);
        toggle(p, m, "sounds", s.sounds());
        toggle(p, m, "join-reminder", s.joinReminder());
        toggle(p, m, "rating", s.rating());
        button(m, "admin.webhook", c -> pl.prompts.ask(p, "ask-webhook", 1, text -> {
            boolean off = text.equalsIgnoreCase("off");
            if (!off && !Discord.valid(text)) pl.msg(p, "bad-webhook");
            else pl.edit(cfg -> cfg.set("discord-webhook", off ? "" : text));
            admin(p);
        }), "value", onOff(!s.webhook().isEmpty()));
        button(m, "admin.categories", c -> categoryList(p), "count", s.categories().size());
        double avg = pl.service.averageRating();
        button(m, "admin.stats", null, "open", pl.service.count(Status.OPEN), "claimed", pl.service.count(Status.CLAIMED),
                "closed", pl.service.count(Status.CLOSED),
                "rating", avg == 0 ? "-" : String.format(Locale.ROOT, "%.1f / 5", avg));
        back(m, () -> main(p));
        open(p, m);
    }

    private String onOff(boolean on) { return g().word(on ? "on" : "off"); }

    private void number(Player p, Menu m, String key, int now, int step, int min, int max) {
        button(m, "admin." + key, c -> {
            int next = Math.clamp(now + (c.isRightClick() ? -step : step), min, max);
            pl.edit(cfg -> cfg.set("settings." + key, next));
            admin(p);
        }, "value", now);
    }

    private void toggle(Player p, Menu m, String key, boolean now) {
        button(m, "admin." + key, c -> {
            pl.edit(cfg -> cfg.set("settings." + key, !now));
            admin(p);
        }, "value", onOff(now));
    }

    private void categoryList(Player p) {
        List<Category> all = List.copyOf(pl.settings().categories().values());
        Menu m = new Menu(g().title("category-list.title"), 2 + Math.max(1, (all.size() + 6) / 7));
        int[] slots = Text.centered(all.size());
        for (int i = 0; i < slots.length; i++) {
            Category cat = all.get(i);
            m.set(slots[i], g().item("category-list.item", cat.icon(), cat.name(), "description", Text.color(cat.description())),
                    c -> categoryEdit(p, cat.id()));
        }
        m.set(m.size() - 1, g().item("category-list.add"), c -> {
            if (all.size() >= Settings.MAX_CATEGORIES) {
                pl.msg(p, "category-limit");
                return;
            }
            pl.prompts.ask(p, "ask-category-name", 1, name -> {
                String id = "c" + Long.toString(System.currentTimeMillis(), 36);
                pl.edit(cfg -> {
                    cfg.set("categories." + id + ".name", name);
                    cfg.set("categories." + id + ".icon", "PAPER");
                    cfg.set("categories." + id + ".description", "");
                    cfg.set("categories." + id + ".ask-player", false);
                });
                categoryEdit(p, id);
            });
        });
        back(m, () -> admin(p));
        open(p, m);
    }

    private void categoryEdit(Player p, String id) {
        Category cat = pl.settings().categories().get(id);
        if (cat == null) { // removed by someone else
            categoryList(p);
            return;
        }
        String path = "categories." + id;
        Menu m = new Menu(g().title("category-edit.title"), g().rows("category-edit"));
        m.set(g().slot("category-edit.preview"), g().item("category-edit.preview", cat.icon(), cat.name(),
                "description", Text.color(cat.description())), null);
        button(m, "category-edit.name", c -> askCategory(p, id, "ask-category-name", "name"), "value", Text.color(cat.name()));
        button(m, "category-edit.description", c -> askCategory(p, id, "ask-category-description", "description"),
                "value", Text.color(cat.description()));
        button(m, "category-edit.icon", c -> {
            Material hand = p.getInventory().getItemInMainHand().getType();
            if (hand.isAir()) pl.msg(p, "hold-item");
            else save(id, cfg -> cfg.set(path + ".icon", hand.name()));
            categoryEdit(p, id);
        }, "value", cat.icon().name().toLowerCase(Locale.ROOT).replace('_', ' '));
        button(m, "category-edit.ask-player", c -> {
            save(id, cfg -> cfg.set(path + ".ask-player", !cat.askPlayer()));
            categoryEdit(p, id);
        }, "value", onOff(cat.askPlayer()));
        button(m, "category-edit.delete", c -> {
            if (pl.settings().categories().size() <= 1) {
                pl.msg(p, "last-category");
                return;
            }
            confirm(p, g().title("confirm.title-category"), () -> {
                pl.edit(cfg -> cfg.set(path, null));
                categoryList(p);
            }, () -> categoryEdit(p, id));
        });
        back(m, () -> categoryList(p));
        open(p, m);
    }

    private void askCategory(Player p, String id, String message, String key) {
        pl.prompts.ask(p, message, 1, text -> {
            save(id, cfg -> cfg.set("categories." + id + "." + key, text));
            categoryEdit(p, id);
        });
    }

    /** Skips the change if the category was deleted in the meantime, so it can't come back half empty. */
    private void save(String id, Consumer<org.bukkit.configuration.file.FileConfiguration> change) {
        pl.edit(cfg -> {
            if (cfg.isConfigurationSection("categories." + id)) change.accept(cfg);
        });
    }
}
