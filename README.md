# TICKET

Ingame ticket system with chest menus. By FightyFinn.

Runs on Bukkit/Spigot, Paper and Folia, 1.21.11 to 26.4, Java 21 or newer. Needs no other plugin.

## Install

Download [`downloads/TICKET.jar`](downloads/TICKET.jar), put it into the `plugins` folder and restart the server.

## Features

- Players open tickets by category, answer in them, close them and rate the support
- Player reports with a player picker
- Staff queue with filters and sorting; claim, priority, private notes, teleport, reopen
- Both sides can answer until the ticket is closed, and get a message when something is new
- Settings, categories and Discord webhook can be changed ingame
- Tickets nobody answers close themselves after 7 days (never while they wait for staff)

## Commands

| Command | What it does | Permission |
|---|---|---|
| `/ticket` | Main menu | `ticket.use` |
| `/ticket create` | New ticket | `ticket.use` |
| `/ticket list` | Own tickets | `ticket.use` |
| `/ticket view <id>` | Open a ticket | `ticket.use` |
| `/ticket reply <id> [text]` | Answer a ticket | `ticket.use` |
| `/ticket close <id>` | Close a ticket | `ticket.use` |
| `/ticket staff` | Staff queue | `ticket.staff` |
| `/ticket admin` | Settings | `ticket.admin` |
| `/ticket reload` | Reload the files | `ticket.admin` |

`/tickets` and `/support` work too. `ticket.use` is on for everyone, the other two for operators. `ticket.admin` includes `ticket.staff`.

## Files

- `config.yml`: limits, categories, webhook
- `gui.yml`: every item, slot, name and text of the menus
- `messages.yml`: chat messages
- `tickets/`: one file per ticket

## Build

`mvn package` creates `target/TICKET.jar`. GitHub Actions also starts real servers with the plugin and lets a bot click through the menus. If everything passes, it saves the jar to `downloads/`.
