package de.famfeser.lyndrix.g0.mic;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What the test page says about itself, as {@code key=value;key=value}. The page is data from a remote origin and
 * therefore untrusted: only keys of a fixed list, only values of a restricted alphabet and length are kept, the
 * rest is dropped. The harness pulls the string with evaluateJavascript; the page has no way to call the app.
 */
public final class PageReport {

    public static final int MAX_RAW = 8192;
    private static final int MAX_VALUE = 600;
    private static final String[] KEYS = {"page", "secure", "md", "worklet_api", "cap", "cap_n", "sr", "mode", "samples",
        "blocks", "nz_blocks", "peak_milli", "cap_start", "cap_end", "stop", "ctx", "b0", "buckets", "tone", "tone_start",
        "tone_end", "aud", "aud_start", "aud_end", "vid"};

    private final Map<String, String> fields = new LinkedHashMap<>();

    private PageReport() {
    }

    /** Decodes the string evaluateJavascript hands back (a JSON string literal, or "null"); empty if unusable. */
    public static String unquote(String js) {
        if (js == null || js.length() < 2 || js.length() > MAX_RAW * 2 || js.charAt(0) != '"'
                || js.charAt(js.length() - 1) != '"') {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < js.length() - 1; i++) {
            char c = js.charAt(i);
            if (c != '\\') {
                sb.append(c);
                continue;
            }
            if (++i >= js.length() - 1) {
                return "";
            }
            char n = js.charAt(i);
            switch (n) {
                case '"': case '\\': case '/':
                    sb.append(n);
                    break;
                case 'n':
                    sb.append('\n');
                    break;
                case 't':
                    sb.append('\t');
                    break;
                case 'u':
                    if (i + 4 >= js.length()) {
                        return "";
                    }
                    try {
                        sb.append((char) Integer.parseInt(js.substring(i + 1, i + 5), 16));
                    } catch (NumberFormatException e) {
                        return "";
                    }
                    i += 4;
                    break;
                default:
                    return "";
            }
        }
        return sb.toString();
    }

    public static PageReport parse(String text) {
        PageReport r = new PageReport();
        if (text == null || text.length() > MAX_RAW) {
            return r;
        }
        for (String part : text.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String k = part.substring(0, eq).trim();
            String v = part.substring(eq + 1).trim();
            if (known(k) && v.length() <= MAX_VALUE && cleanValue(v)) {
                r.fields.put(k, v);
            }
        }
        return r;
    }

    private static boolean known(String k) {
        for (String s : KEYS) {
            if (s.equals(k)) {
                return true;
            }
        }
        return false;
    }

    private static boolean cleanValue(String v) {
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_'
                    || c == '.' || c == '-' || c == ':' || c == ',';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    public boolean isEmpty() {
        return fields.isEmpty();
    }

    public Map<String, String> fields() {
        return fields;
    }

    public String get(String key) {
        String v = fields.get(key);
        return v == null ? "" : v;
    }

    public long getLong(String key, long fallback) {
        try {
            return Long.parseLong(get(key));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * Blocks of captured audio that arrived in one-second buckets lying completely inside [from, to] (epoch
     * milliseconds). Buckets are "index:count" pairs counted from {@code b0}. A bucket only partly inside is not
     * counted, so a positive number is real evidence that capture ran during the pause.
     */
    public long blocksInside(long from, long to) {
        long b0 = getLong("b0", -1);
        String list = get("buckets");
        if (b0 < 0 || list.isEmpty() || to <= from) {
            return 0;
        }
        long sum = 0;
        for (String pair : list.split(",")) {
            int c = pair.indexOf(':');
            if (c <= 0) {
                continue;
            }
            try {
                long idx = Long.parseLong(pair.substring(0, c));
                long count = Long.parseLong(pair.substring(c + 1));
                long start = b0 + idx * 1000;
                if (idx >= 0 && count > 0 && start >= from && start + 1000 <= to) {
                    sum += count;
                }
            } catch (NumberFormatException ignored) {
                // a malformed pair adds nothing
            }
        }
        return sum;
    }
}
