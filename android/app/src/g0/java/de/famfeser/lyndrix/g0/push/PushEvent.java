package de.famfeser.lyndrix.g0.push;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One received push message as the harness recorded it: an ordered list of {@code key=value} pairs kept in one
 * report line ({@code a=1;b=2}). The assessments read these lines back, so the report holds exactly what the
 * verdict was computed from.
 */
public final class PushEvent {

    private final Map<String, String> values = new LinkedHashMap<>();

    public PushEvent put(String key, String value) {
        values.put(key, clean(Redact.scrub(value)));
        return this;
    }

    public PushEvent put(String key, long value) {
        values.put(key, Long.toString(value));
        return this;
    }

    public PushEvent put(String key, boolean value) {
        values.put(key, value ? "true" : "false");
        return this;
    }

    public String get(String key) {
        String v = values.get(key);
        return v == null ? "" : v;
    }

    public boolean has(String key) {
        return values.containsKey(key);
    }

    public long getLong(String key, long fallback) {
        try {
            return Long.parseLong(get(key));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public boolean getBool(String key) {
        return "true".equals(get(key));
    }

    /** Tri-state flags (-1 unknown, 0 no, 1 yes) are stored as numbers. */
    public int getTri(String key) {
        return (int) getLong(key, -1);
    }

    public String toLine() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    public static PushEvent parse(String line) {
        PushEvent ev = new PushEvent();
        for (String part : line.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                ev.values.put(part.substring(0, eq), part.substring(eq + 1));
            }
        }
        return ev;
    }

    /** Values must not contain the separators of the line format. */
    private static String clean(String v) {
        if (v == null) {
            return "";
        }
        return v.replace(';', ',').replace('=', ':').replace('\n', ' ').replace('\r', ' ');
    }
}
