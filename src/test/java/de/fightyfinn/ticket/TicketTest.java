package de.fightyfinn.ticket;

import de.fightyfinn.ticket.Ticket.Kind;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class TicketTest {
    private static Ticket ticket(int id) {
        return new Ticket(id, UUID.randomUUID(), "Finn", "bug", null, 1000, "world", 1.5, 64, -3);
    }

    @Test
    void playerAndStaffCanAnswerUntilClosed() {
        Ticket t = ticket(1);
        assertTrue(t.add(Kind.PLAYER, "Finn", "help", 1));
        assertTrue(t.add(Kind.STAFF, "Mod", "sure", 2));
        assertTrue(t.unreadOwner());
        assertFalse(t.unreadStaff());
        assertTrue(t.add(Kind.PLAYER, "Finn", "thanks", 3));
        assertTrue(t.unreadStaff());
        assertTrue(t.close(4, false));
        assertFalse(t.add(Kind.PLAYER, "Finn", "late", 5));
        assertFalse(t.close(6, false));
        assertEquals(3, t.messages(false).size());
    }

    @Test
    void playersNeverSeeNotes() {
        Ticket t = ticket(1);
        t.add(Kind.NOTE, "Mod", "secret", 1);
        assertTrue(t.messages(false).isEmpty());
        assertEquals(1, t.messages(true).size());
        assertFalse(t.unreadOwner());
    }

    @Test
    void claimBelongsToOnePerson() {
        Ticket t = ticket(1);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertTrue(t.toggleClaim(a, "A", false));
        assertFalse(t.toggleClaim(b, "B", false));
        assertTrue(t.toggleClaim(b, "B", true));
        assertTrue(t.toggleClaim(b, "B", false));
        assertNull(t.staff());
    }

    @Test
    void ratingOnlyOnceAndOnlyWhenClosed() {
        Ticket t = ticket(1);
        assertFalse(t.rate(5));
        t.close(1, false);
        assertFalse(t.rate(6));
        assertTrue(t.rate(5));
        assertFalse(t.rate(1));
    }

    @Test
    void survivesSaving() throws Exception {
        Ticket t = ticket(7);
        t.add(Kind.PLAYER, "Finn", "quotes ' \" : # {id} \\ äöü", 5);
        t.toggleClaim(UUID.randomUUID(), "Mod", false);
        t.nextPriority();
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(t.toYaml());
        Ticket back = Ticket.fromYaml(7, y);
        assertEquals(t.toYaml(), back.toYaml());
        assertEquals(t.messages(true), back.messages(true));
    }

    @Test
    void storeKeepsBrokenFilesAndTheirNumbers(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("9.yml"), "owner: broken");
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        TicketStore store = new TicketStore(dir, log);
        store.load();
        assertEquals(10, store.nextId());
        store.add(ticket(10));
        store.shutdown();
        TicketStore again = new TicketStore(dir, log);
        again.load();
        assertNotNull(again.get(10));
        assertEquals("owner: broken", Files.readString(dir.resolve("9.yml")));
        again.shutdown();
    }

    @Test
    void textTools() {
        assertEquals("§x§5§5§C§8§F§FHi §cx & y", Text.color("&#55C8FFHi &cx & y"));
        assertEquals("§cᴛɪᴄᴋᴇᴛ #{id}", Text.smallCaps("§cTicket #{id}"));
        assertEquals("{b} 2", Text.fill("{a} {b}", "a", "{b}", "b", 2));
        assertEquals("cred", Text.clean("§cc§4red\n"));
        assertEquals(List.of("aaa bb", "cc"), Text.wrap("aaa bb cc", 6));
        assertEquals(List.of("aaaa", "aa b"), Text.wrap("aaaaaa b", 4));
        assertArrayEquals(new int[]{13}, Text.centered(1));
        assertArrayEquals(new int[]{11, 12, 14, 15}, Text.centered(4));
        assertArrayEquals(new int[]{11, 12, 13, 14, 15}, Text.centered(5));
        for (int n = 1; n <= 21; n++) assertEquals(n, java.util.Arrays.stream(Text.centered(n)).distinct().count());
    }

    @Test
    void menuKeysAreNotReadAsBooleans() throws Exception {
        // YAML turns unquoted yes/no/on/off into true/false, and the item then silently disappears.
        YamlConfiguration y = YamlConfiguration.loadConfiguration(Path.of("src/main/resources/gui.yml").toFile());
        assertNotNull(y.getConfigurationSection("confirm.accept"));
        for (String key : y.getKeys(true)) assertFalse(key.matches("(.*\\.)?(true|false)(\\..*)?"), key);
    }

    @Test
    void webhookIsSafe() {
        assertTrue(Discord.valid("https://discord.com/api/webhooks/123/ab-C_d"));
        assertFalse(Discord.valid("https://evil.example/api/webhooks/123/abc"));
        assertFalse(Discord.valid("https://discord.com.evil.example/api/webhooks/1/a"));
        assertEquals("\"a\\\"b\\\\\\u000a\"", Discord.json("a\"b\\\n"));
    }
}
