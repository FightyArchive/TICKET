package de.fightyfinn.ticket;

import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One ticket. Folia calls this from several threads, so everything mutable is guarded by the ticket itself. */
final class Ticket {
    enum Status { OPEN, CLAIMED, CLOSED }

    enum Priority { LOW, NORMAL, HIGH, URGENT }

    enum Kind { PLAYER, STAFF, NOTE }

    record Message(Kind kind, String author, long time, String text) {}

    final int id;
    final UUID owner;
    final String ownerName;
    final String category;
    final String target;
    final long created;
    final String world;
    final double x, y, z;

    private final List<Message> messages = new ArrayList<>();
    private Status status = Status.OPEN;
    private Priority priority = Priority.NORMAL;
    private UUID staff;
    private String staffName;
    private long updated;
    private int rating;
    private boolean unreadOwner;
    private boolean unreadStaff = true;

    Ticket(int id, UUID owner, String ownerName, String category, String target, long created,
           String world, double x, double y, double z) {
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName;
        this.category = category;
        this.target = target;
        this.created = created;
        this.updated = created;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    synchronized Status status() { return status; }
    synchronized Priority priority() { return priority; }
    synchronized UUID staff() { return staff; }
    synchronized String staffName() { return staffName; }
    synchronized long updated() { return updated; }
    synchronized int rating() { return rating; }
    synchronized boolean unreadOwner() { return unreadOwner; }
    synchronized boolean unreadStaff() { return unreadStaff; }
    synchronized boolean closed() { return status == Status.CLOSED; }

    synchronized List<Message> messages(boolean withNotes) {
        return messages.stream().filter(m -> withNotes || m.kind() != Kind.NOTE).toList();
    }

    /** False if the ticket was closed in the meantime. Notes are always allowed. */
    synchronized boolean add(Kind kind, String author, String text, long now) {
        if (kind != Kind.NOTE && status == Status.CLOSED) return false;
        messages.add(new Message(kind, author, now, text));
        updated = now;
        if (kind == Kind.PLAYER) unreadStaff = true;
        if (kind == Kind.STAFF) {
            unreadOwner = true;
            unreadStaff = false;
        }
        return true;
    }

    /** Claims, or releases if this person already has it. Returns false if someone else has it and force is off. */
    synchronized boolean toggleClaim(UUID who, String name, boolean force) {
        if (status == Status.CLOSED) return false;
        if (who.equals(staff)) {
            staff = null;
            staffName = null;
            status = Status.OPEN;
            return true;
        }
        if (staff != null && !force) return false;
        staff = who;
        staffName = name;
        status = Status.CLAIMED;
        return true;
    }

    synchronized boolean close(long now, boolean byOwner) {
        if (status == Status.CLOSED) return false;
        status = Status.CLOSED;
        updated = now;
        unreadStaff = false;
        unreadOwner = !byOwner;
        return true;
    }

    synchronized boolean reopen(long now) {
        if (status != Status.CLOSED) return false;
        status = staff == null ? Status.OPEN : Status.CLAIMED;
        updated = now;
        rating = 0;
        return true;
    }

    synchronized void nextPriority() {
        priority = Priority.values()[(priority.ordinal() + 1) % Priority.values().length];
    }

    synchronized boolean rate(int stars) {
        if (status != Status.CLOSED || rating != 0 || stars < 1 || stars > 5) return false;
        rating = stars;
        return true;
    }

    synchronized boolean readByOwner() {
        boolean changed = unreadOwner;
        unreadOwner = false;
        return changed;
    }

    synchronized String toYaml() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("owner", owner.toString());
        y.set("owner-name", ownerName);
        y.set("category", category);
        y.set("target", target);
        y.set("created", created);
        y.set("updated", updated);
        y.set("status", status.name());
        y.set("priority", priority.name());
        y.set("staff", staff == null ? null : staff.toString());
        y.set("staff-name", staffName);
        y.set("rating", rating);
        y.set("unread-owner", unreadOwner);
        y.set("unread-staff", unreadStaff);
        y.set("world", world);
        y.set("x", x);
        y.set("y", this.y);
        y.set("z", z);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Message m : messages) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("kind", m.kind().name());
            map.put("author", m.author());
            map.put("time", m.time());
            map.put("text", m.text());
            list.add(map);
        }
        y.set("messages", list);
        return y.saveToString();
    }

    static Ticket fromYaml(int id, YamlConfiguration y) {
        Ticket t = new Ticket(id, UUID.fromString(y.getString("owner", "")), y.getString("owner-name", "?"),
                y.getString("category", "other"), y.getString("target"), y.getLong("created"),
                y.getString("world", "world"), y.getDouble("x"), y.getDouble("y"), y.getDouble("z"));
        t.updated = y.getLong("updated", t.created);
        t.status = Status.valueOf(y.getString("status", "OPEN"));
        t.priority = Priority.valueOf(y.getString("priority", "NORMAL"));
        String staff = y.getString("staff");
        t.staff = staff == null ? null : UUID.fromString(staff);
        t.staffName = y.getString("staff-name");
        t.rating = y.getInt("rating");
        t.unreadOwner = y.getBoolean("unread-owner");
        t.unreadStaff = y.getBoolean("unread-staff");
        for (Map<?, ?> m : y.getMapList("messages")) {
            t.messages.add(new Message(Kind.valueOf(String.valueOf(m.get("kind"))), String.valueOf(m.get("author")),
                    ((Number) m.get("time")).longValue(), String.valueOf(m.get("text"))));
        }
        return t;
    }
}
