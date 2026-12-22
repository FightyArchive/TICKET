package de.fightyfinn.ticket;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

final class TicketCommand implements TabExecutor {
    private final TicketPlugin pl;

    TicketCommand(TicketPlugin pl) { this.pl = pl; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            if (!sender.hasPermission(TicketService.ADMIN)) pl.msg(sender, "no-permission");
            else {
                pl.reloadAll();
                pl.msg(sender, "reloaded");
            }
            return true;
        }
        if (!(sender instanceof Player p)) {
            pl.msg(sender, "only-players");
            return true;
        }
        if (!p.hasPermission(TicketService.USE) && !p.hasPermission(TicketService.STAFF)) {
            pl.msg(p, "no-permission");
            return true;
        }
        switch (sub) {
            case "" -> pl.menus.main(p);
            case "create", "new" -> { if (pl.service.mayCreate(p)) pl.menus.categories(p); }
            case "list" -> pl.menus.mine(p, 0);
            case "staff" -> pl.menus.queue(p, 0);
            case "admin" -> pl.menus.admin(p);
            case "view", "reply", "close" -> withTicket(p, sub, args);
            default -> pl.msg(p, "usage");
        }
        return true;
    }

    private void withTicket(Player p, String sub, String[] args) {
        int id;
        try {
            id = Integer.parseInt(args.length > 1 ? args[1].replace("#", "") : "");
        } catch (NumberFormatException e) {
            pl.msg(p, "usage");
            return;
        }
        Ticket t = pl.service.visible(p, id);
        if (t == null) {
            pl.msg(p, "unknown-ticket");
            return;
        }
        switch (sub) {
            case "view" -> pl.menus.ticket(p, id);
            case "close" -> pl.service.close(p, id);
            default -> {
                String text = Text.clean(String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
                if (!text.isEmpty()) pl.service.reply(p, id, text);
                else if (t.closed()) pl.msg(p, "closed-no-reply");
                else pl.menus.askReply(p, id);
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(List.of("create", "list", "view", "reply", "close"));
            if (sender.hasPermission(TicketService.STAFF)) options.add("staff");
            if (sender.hasPermission(TicketService.ADMIN)) options.addAll(List.of("admin", "reload"));
        } else if (args.length == 2 && sender instanceof Player p && List.of("view", "reply", "close").contains(args[0].toLowerCase(Locale.ROOT))) {
            boolean view = args[0].equalsIgnoreCase("view");
            Stream<Ticket> tickets = p.hasPermission(TicketService.STAFF) ? pl.service.all().stream() : pl.service.of(p).stream();
            tickets.filter(t -> view || !t.closed()).limit(50).forEach(t -> options.add(String.valueOf(t.id)));
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(o -> !o.startsWith(typed));
        return options;
    }
}
