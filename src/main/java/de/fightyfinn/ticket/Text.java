package de.fightyfinn.ticket;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Colors, small caps, placeholders and line wrapping. Has no server dependency. */
final class Text {
    private static final Pattern HEX = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern CODE = Pattern.compile("&([0-9a-fk-orA-FK-OR])");
    private static final Pattern SECTION = Pattern.compile("§.?");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z]+)}");
    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";

    private Text() {}

    static String color(String s) {
        Matcher m = HEX.matcher(s);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            StringBuilder hex = new StringBuilder("§x");
            for (char c : m.group(1).toCharArray()) hex.append('§').append(c);
            m.appendReplacement(out, hex.toString());
        }
        m.appendTail(out);
        return CODE.matcher(out).replaceAll("§$1");
    }

    /** Leaves color codes and {placeholders} alone. Expects text that already went through color(). */
    static String smallCaps(String s) {
        StringBuilder out = new StringBuilder(s.length());
        boolean placeholder = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '§' && i + 1 < s.length()) {
                out.append(c).append(s.charAt(++i));
                continue;
            }
            if (c == '{') placeholder = true;
            if (c == '}') placeholder = false;
            char low = Character.toLowerCase(c);
            out.append(!placeholder && low >= 'a' && low <= 'z' ? SMALL.charAt(low - 'a') : c);
        }
        return out.toString();
    }

    /** Fills {key} from "key", "value", ... in one pass, so a value can never contain a working placeholder. */
    static String fill(String s, Object... kv) {
        Matcher m = PLACEHOLDER.matcher(s);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String value = m.group();
            for (int i = 0; i + 1 < kv.length; i += 2) {
                if (kv[i].equals(m.group(1))) value = String.valueOf(kv[i + 1]);
            }
            m.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** Removes everything a player could use to fake colors or break lines. */
    static String clean(String s) {
        return SECTION.matcher(s).replaceAll("").replaceAll("\\p{Cntrl}", " ").trim();
    }

    static String stripColor(String s) {
        return SECTION.matcher(s).replaceAll("");
    }

    static List<String> wrap(String s, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" +")) {
            while (word.length() > width) {
                if (!line.isEmpty()) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                lines.add(word.substring(0, width));
                word = word.substring(width);
            }
            if (!line.isEmpty() && line.length() + 1 + word.length() > width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (!line.isEmpty()) line.append(' ');
            line.append(word);
        }
        if (!line.isEmpty() || lines.isEmpty()) lines.add(line.toString());
        return lines;
    }

    /** Slots for n centered items: rows of up to 7, starting in the second row. */
    static int[] centered(int n) {
        int[] slots = new int[n];
        for (int i = 0; i < n; i++) {
            int row = i / 7;
            int inRow = Math.min(7, n - row * 7);
            int col = i % 7;
            // An even count leaves the middle column free, so both halves stay symmetric.
            int slot = (9 - inRow) / 2 + col;
            if (inRow % 2 == 0 && col >= inRow / 2) slot++;
            slots[i] = (row + 1) * 9 + slot;
        }
        return slots;
    }
}
