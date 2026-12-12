package de.famfeser.lyndrix.g0.push;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The last line the sender tool prints: {@code G0-RESULT item=G0-3 run=ab12cd valid=9 garbage=3 ...}. The tester
 * types or pastes it into the harness; it tells the phone what was sent, which the phone cannot know by itself
 * (a message that never arrives leaves no trace on the phone).
 */
public final class SenderSummary {

    public static final String PREFIX = "G0-RESULT";

    private final Map<String, String> fields = new LinkedHashMap<>();

    /** @return the summary, or null if the text is not a result line */
    public static SenderSummary parse(String text) {
        if (text == null) {
            return null;
        }
        String line = text.trim();
        int at = line.indexOf(PREFIX);
        if (at < 0) {
            return null;
        }
        SenderSummary s = new SenderSummary();
        for (String part : line.substring(at + PREFIX.length()).trim().split("\\s+")) {
            int eq = part.indexOf('=');
            if (eq > 0 && eq < part.length() - 1) {
                s.fields.put(part.substring(0, eq), part.substring(eq + 1));
            }
        }
        return s.fields.containsKey("item") ? s : null;
    }

    public String get(String key) {
        String v = fields.get(key);
        return v == null ? "" : v;
    }

    public int getInt(String key, int fallback) {
        try {
            return Integer.parseInt(get(key));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** A signed whole number such as a clock offset, or null when the field is absent or not a number. */
    public Long getLongOrNull(String key) {
        try {
            return Long.valueOf(get(key));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public String item() {
        return get("item");
    }

    public String line() {
        StringBuilder sb = new StringBuilder(PREFIX);
        for (Map.Entry<String, String> e : fields.entrySet()) {
            sb.append(' ').append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }
}
