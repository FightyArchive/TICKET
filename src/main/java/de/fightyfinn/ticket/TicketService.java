package de.fightyfinn.ticket;

import de.fightyfinn.ticket.Settings.Category;
import de.fightyfinn.ticket.Ticket.Kind;
import de.fightyfinn.ticket.Ticket.Status;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** All rules for tickets. Menus and commands both go through here, so permissions are checked in one place. */
final class TicketService {
    static final String STAFF = "ticket.staff", ADMIN = "ticket.admin", USE = "ticket.use";

    private final TicketPlugin pl;
    private final TicketStore store;

    TicketService(TicketPlugin pl, TicketStore store) {
        this.pl = pl;
        this.store = store;
    }

    Collection<Ticket> all() { return store.all(); }

    List<Ticket> of(Player p) {
        return store.all().stream().filter(t -> t.owner.equals(p.getUniqueId()))
                .sorted(Comparator.comparing(Ticket::closed).thenComparing(Ticket::updated, Comparator.reverseOrder()))
                .toList();
    }

    /** The ticket if this player may see it, otherwise null. */
    Ticket visible(Player p, int id) {
        Ticket t = store.get(id);
        return t != null && (t.owner.equals(p.getUniqueId()) || p.hasPermission(STAFF)) ? t : null;
    }

    static boolean staffView(Player p, Ticket t) {
        // Nobody handles their own ticket as staff, so notes and claims stay honest.
        return p.hasPermission(STAFF) && !t.owner.equals(p.getUniqueId());
    }

    String categoryName(Ticket t) {
        Category c = pl.settings().categories().get(t.category);
        return Text.color(c == null ? "&7" + t.category : c.name());
    }

    /** Tells the player why not and returns false if they can't open another ticket right now. */
    boolean mayCreate(Player p) {
        if (!p.hasPermission(USE)) {
            pl.msg(p, "no-permission");
            return false;
        }
        Settings s = pl.settings();
        List<Ticket> own = of(p);
        if (own.stream().filter(t -> !t.closed()).count() >= s.maxOpen()) {
            pl.msg(p, "too-many", "max", s.maxOpen());
            return false;
        }
        long last = own.stream().mapToLong(t -> t.created).max().orElse(0);
        long wait = s.cooldown() - (System.currentTimeMillis() - last) / 1000;
        if (wait > 0 && !p.hasPermission(STAFF)) {
            pl.msg(p, "cooldown", "seconds", wait);
            return false;
        }
        return true;
    }

    void create(Player p, String category, String target, String text) {
        Ticket t;
        synchronized (this) {
            if (!mayCreate(p)) return;
            long now = System.currentTimeMillis();
            Location l = p.getLocation();
            t = new Ticket(store.nextId(), p.getUniqueId(), p.getName(), category, target, now,
                    p.getWorld().getName(), l.getX(), l.getY(), l.getZ());
            t.add(Kind.PLAYER, p.getName(), text, now);
            store.add(t);
        }
        pl.msg(p, "created", "id", t.id);
        pl.sound(p, "entity.experience_orb.pickup", 1.2f);
        String name = categoryName(t);
        toStaff(p, "notify-staff-new", "player", p.getName(), "id", t.id, "category", name);
        pl.discord.send(pl.settings().webhook(), "Ticket #" + t.id + " - " + Text.stripColor(name),
                "Player: " + p.getName() + (target == null ? "" : "\nReported: " + target) + "\n\n" + text);
        changed(t);
        pl.menus.ticket(p, t.id);
    }

    void reply(Player p, int id, String text) {
        Ticket t = need(p, id);
        if (t == null) return;
        boolean staff = staffView(p, t);
        if (!t.add(staff ? Kind.STAFF : Kind.PLAYER, p.getName(), text, System.currentTimeMillis())) {
            pl.msg(p, "closed-no-reply");
            return;
        }
        store.save(t);
        pl.msg(p, "replied");
        if (staff) toOwner(t, "notify-reply", "player", p.getName(), "id", id);
        else toStaff(p, "notify-staff-reply", "player", p.getName(), "id", id);
        changed(t);
    }

    void note(Player p, int id, String text) {
        Ticket t = needStaff(p, id);
        if (t == null) return;
        t.add(Kind.NOTE, p.getName(), text, System.currentTimeMillis());
        store.save(t);
        pl.msg(p, "noted");
        changed(t);
    }

    void claim(Player p, int id) {
        Ticket t = needStaff(p, id);
        if (t == null) return;
        if (!t.toggleClaim(p.getUniqueId(), p.getName(), p.hasPermission(ADMIN))) {
            if (t.closed()) pl.msg(p, "closed-no-reply");
            else pl.msg(p, "claimed-by-other", "staff", t.staffName());
            return;
        }
        store.save(t);
        if (p.getUniqueId().equals(t.staff())) toOwner(t, "notify-claimed", "staff", p.getName(), "id", id);
        changed(t);
    }

    void nextPriority(Player p, int id) {
        Ticket t = needStaff(p, id);
        if (t == null) return;
        t.nextPriority();
        store.save(t);
        changed(t);
    }

    void close(Player p, int id) {
        Ticket t = need(p, id);
        if (t == null) return;
        boolean byOwner = t.owner.equals(p.getUniqueId());
        if (!t.close(System.currentTimeMillis(), byOwner)) {
            pl.msg(p, "closed-no-reply");
            return;
        }
        store.save(t);
        pl.msg(p, "closed", "id", id);
        if (!byOwner) toOwner(t, "notify-closed", "id", id);
        changed(t);
    }

    void reopen(Player p, int id) {
        Ticket t = needStaff(p, id);
        if (t == null || !t.reopen(System.currentTimeMillis())) return;
        store.save(t);
        pl.msg(p, "reopened", "id", id);
        changed(t);
    }

    void delete(Player p, int id) {
        if (!p.hasPermission(ADMIN)) {
            pl.msg(p, "no-permission");
            return;
        }
        Ticket t = store.get(id);
        if (t == null) return;
        store.delete(t);
        pl.msg(p, "deleted", "id", id);
        changed(t);
    }

    void rate(Player p, int id, int stars) {
        Ticket t = store.get(id);
        if (t == null || !t.owner.equals(p.getUniqueId()) || !pl.settings().rating() || !t.rate(stars)) return;
        store.save(t);
        pl.msg(p, "rated");
        pl.sound(p, "entity.player.levelup", 1.4f);
        changed(t);
    }

    void read(Player p, Ticket t) {
        if (t.owner.equals(p.getUniqueId()) && t.readByOwner()) store.save(t);
    }

    void teleport(Player p, int id, boolean toPlayer) {
        Ticket t = needStaff(p, id);
        if (t == null) return;
        Consumer<Location> go = to -> pl.sched.on(p, () -> {
            pl.sched.teleport(p, to);
            pl.msg(p, "teleported");
        });
        if (toPlayer) {
            Player owner = Bukkit.getPlayer(t.owner);
            if (owner == null) pl.msg(p, "teleport-failed");
            else pl.sched.on(owner, () -> go.accept(owner.getLocation())); // Folia: read it on the owner's thread
        } else {
            var world = Bukkit.getWorld(t.world);
            if (world == null) pl.msg(p, "teleport-failed");
            else go.accept(new Location(world, t.x, t.y, t.z));
        }
    }

    long waiting() { return store.all().stream().filter(t -> !t.closed() && t.unreadStaff()).count(); }

    void joined(Player p) {
        if (!pl.settings().joinReminder()) return;
        long unread = of(p).stream().filter(Ticket::unreadOwner).count();
        if (unread > 0) pl.msg(p, "join-player", "count", unread);
        long waiting = p.hasPermission(STAFF) ? waiting() : 0;
        if (waiting > 0) pl.msg(p, "join-staff", "count", waiting);
    }

    void closeInactive() {
        int days = pl.settings().autoCloseDays();
        if (days == 0) return;
        long now = System.currentTimeMillis();
        for (Ticket t : store.all()) {
            // Tickets still waiting for staff are never closed behind the player's back.
            if (t.closed() || t.unreadStaff() || now - t.updated() < days * 86_400_000L || !t.close(now, false)) continue;
            store.save(t);
            toOwner(t, "notify-closed", "id", t.id);
            changed(t);
        }
    }

    private Ticket need(Player p, int id) {
        Ticket t = visible(p, id);
        if (t == null) pl.msg(p, "unknown-ticket");
        return t;
    }

    private Ticket needStaff(Player p, int id) {
        Ticket t = need(p, id);
        if (t == null || staffView(p, t)) return t;
        pl.msg(p, "no-permission");
        return null;
    }

    private void toOwner(Ticket t, String key, Object... kv) {
        Player owner = Bukkit.getPlayer(t.owner);
        if (owner == null) return;
        pl.sched.on(owner, () -> {
            pl.msg(owner, key, kv);
            pl.sound(owner, "block.note_block.pling", 1.5f);
        });
    }

    private void toStaff(Player except, String key, Object... kv) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.equals(except) || !p.hasPermission(STAFF)) continue;
            pl.sched.on(p, () -> {
                pl.msg(p, key, kv);
                pl.sound(p, "block.note_block.pling", 1f);
            });
        }
    }

    /** Redraws the ticket for everybody who is looking at it. */
    private void changed(Ticket t) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            pl.sched.on(p, () -> {
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu m
                        && m.ticketId == t.id && m.refresh != null) m.refresh.run();
            });
        }
    }

    double averageRating() {
        return store.all().stream().mapToInt(Ticket::rating).filter(r -> r > 0).average().orElse(0);
    }

    long count(Status s) { return store.all().stream().filter(t -> t.status() == s).count(); }
}
