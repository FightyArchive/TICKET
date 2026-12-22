package de.fightyfinn.ticket;

import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Asks a player for one chat message. Works the same for Java and Bedrock players. */
final class Prompts {
    private static final long TIMEOUT = 180_000;

    private record Prompt(int minLength, long until, Consumer<String> then) {}

    private final TicketPlugin pl;
    private final Map<UUID, Prompt> open = new ConcurrentHashMap<>();

    Prompts(TicketPlugin pl) { this.pl = pl; }

    void ask(Player p, String message, int minLength, Consumer<String> then, Object... kv) {
        open.put(p.getUniqueId(), new Prompt(minLength, System.currentTimeMillis() + TIMEOUT, then));
        p.closeInventory();
        pl.msg(p, message, kv);
    }

    void forget(UUID id) { open.remove(id); }

    /** Called from the async chat thread. True means the message was an answer and must not reach the chat. */
    boolean answer(Player p, String raw) {
        Prompt prompt = open.get(p.getUniqueId());
        if (prompt == null) return false;
        String text = Text.clean(raw);
        if (System.currentTimeMillis() > prompt.until()) {
            open.remove(p.getUniqueId(), prompt);
            pl.msg(p, "prompt-expired");
            return true; // was probably meant for the ticket, so it stays private
        }
        if (text.equalsIgnoreCase("cancel")) {
            open.remove(p.getUniqueId(), prompt);
            pl.msg(p, "cancelled");
            return true;
        }
        if (text.length() < prompt.minLength()) {
            pl.msg(p, "too-short", "min", prompt.minLength());
            return true;
        }
        if (open.remove(p.getUniqueId(), prompt)) pl.sched.on(p, () -> prompt.then().accept(text));
        return true;
    }
}
