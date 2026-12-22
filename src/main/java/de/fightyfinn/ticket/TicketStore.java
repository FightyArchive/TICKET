package de.fightyfinn.ticket;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/** Keeps all tickets in memory and writes one file per ticket on its own thread. */
final class TicketStore {
    private final Path dir;
    private final Logger log;
    private final Map<Integer, Ticket> tickets = new ConcurrentHashMap<>();
    private final AtomicInteger lastId = new AtomicInteger();
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> new Thread(r, "TICKET-IO"));

    TicketStore(Path dir, Logger log) {
        this.dir = dir;
        this.log = log;
    }

    void load() throws IOException {
        Files.createDirectories(dir);
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (!name.matches("\\d{1,9}\\.yml")) continue;
                int id = Integer.parseInt(name.substring(0, name.length() - 4));
                // Count broken files too, so their number is never given out again and the file never overwritten.
                lastId.accumulateAndGet(id, Math::max);
                try {
                    YamlConfiguration y = new YamlConfiguration();
                    y.loadFromString(Files.readString(file));
                    tickets.put(id, Ticket.fromYaml(id, y));
                } catch (Exception e) {
                    log.log(Level.WARNING, "Can't read ticket file " + name + ", it is skipped", e);
                }
            }
        }
    }

    int nextId() { return lastId.incrementAndGet(); }

    Ticket get(int id) { return tickets.get(id); }

    Collection<Ticket> all() { return tickets.values(); }

    void add(Ticket t) {
        tickets.put(t.id, t);
        save(t);
    }

    void save(Ticket t) {
        synchronized (t) { // keeps snapshots in the order they were taken
            if (tickets.get(t.id) != t) return;
            String yaml = t.toYaml();
            io.execute(() -> write(t.id, yaml));
        }
    }

    void delete(Ticket t) {
        synchronized (t) {
            if (!tickets.remove(t.id, t)) return;
            io.execute(() -> {
                try {
                    Files.deleteIfExists(file(t.id));
                } catch (IOException e) {
                    log.log(Level.WARNING, "Can't delete ticket " + t.id, e);
                }
            });
        }
    }

    private Path file(int id) { return dir.resolve(id + ".yml"); }

    private void write(int id, String yaml) {
        try {
            Path tmp = dir.resolve(id + ".tmp");
            Files.writeString(tmp, yaml);
            Files.move(tmp, file(id), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.log(Level.SEVERE, "Can't save ticket " + id, e);
        }
    }

    void shutdown() {
        io.shutdown();
        try {
            if (!io.awaitTermination(15, TimeUnit.SECONDS)) log.severe("Some tickets could not be saved in time");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
