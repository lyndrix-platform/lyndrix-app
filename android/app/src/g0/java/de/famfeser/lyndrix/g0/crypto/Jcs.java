package de.famfeser.lyndrix.g0.crypto;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * JSON Canonicalization Scheme (RFC 8785) for the only shape the device design signs and hashes:
 * a flat object whose values are all strings. Keys are sorted by UTF-16 code units, no white space,
 * only the escapes RFC 8785 prescribes, UTF-8 output. Numbers, nesting and booleans are rejected on
 * purpose: the design's statements carry none, and a wider canonicaliser would be untested code.
 */
public final class Jcs {

    private Jcs() {
    }

    public static String canonicalize(Map<String, String> flat) {
        List<String> keys = new ArrayList<>(flat.keySet());
        // String.compareTo orders by UTF-16 code unit, which is exactly what RFC 8785 asks for.
        Collections.sort(keys);
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            String k = keys.get(i);
            String v = flat.get(k);
            if (v == null) {
                throw new IllegalArgumentException("null value for " + k);
            }
            quote(sb, k);
            sb.append(':');
            quote(sb, v);
        }
        return sb.append('}').toString();
    }

    public static byte[] canonicalBytes(Map<String, String> flat) {
        return canonicalize(flat).getBytes(StandardCharsets.UTF_8);
    }

    private static void quote(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
    }
}
