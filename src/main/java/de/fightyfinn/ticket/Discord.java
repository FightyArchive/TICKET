package de.fightyfinn.ticket;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.logging.Logger;

/** Posts new tickets to a Discord webhook, never blocking the server. */
final class Discord {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Logger log;

    Discord(Logger log) { this.log = log; }

    static boolean valid(String url) {
        return url.matches("https://(?:\\w+\\.)?discord(?:app)?\\.com/api/webhooks/\\d+/[\\w-]+");
    }

    void send(String url, String title, String text) {
        if (!valid(url)) return;
        // allowed_mentions stays empty so a ticket can't ping @everyone
        String body = "{\"allowed_mentions\":{\"parse\":[]},\"embeds\":[{\"color\":5621759,\"title\":" + json(title)
                + ",\"description\":" + json(text) + "}]}";
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
        http.sendAsync(req, HttpResponse.BodyHandlers.discarding()).whenComplete((r, e) -> {
            // The link is a secret, so it is never logged.
            if (e != null) log.warning("Discord webhook failed: " + e.getClass().getSimpleName());
            else if (r.statusCode() >= 300) log.warning("Discord webhook answered with status " + r.statusCode());
        });
    }

    static String json(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        return out.append('"').toString();
    }
}
