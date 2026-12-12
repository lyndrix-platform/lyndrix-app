package de.famfeser.lyndrix.g0.push;

/**
 * Keeps server addresses out of the exported report. Error strings of the network classes carry the host and the
 * port ("failed to connect to /192.0.2.10 (port 8080)"), so the report only gets the exception's class name and,
 * for a failed answer, the HTTP code. As a second guard {@link #scrub} replaces anything in a recorded value that
 * looks like an address (URL, IPv4 address, host:port).
 */
public final class Redact {

    public static final String MARK = "<address removed>";

    private Redact() {
    }

    /** The exception's class name only: never its message, which may name host and port. */
    public static String error(Throwable t) {
        return t == null ? "" : t.getClass().getSimpleName();
    }

    /** Replaces URLs, IPv4 addresses and host:port pairs in free text (token by token, no backtracking regex). */
    public static String scrub(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        StringBuilder token = new StringBuilder();
        String[] previous = {""};
        for (int i = 0; i <= text.length(); i++) {
            char c = i < text.length() ? text.charAt(i) : ' ';
            if (isDelimiter(c)) {
                flush(out, token, previous);
                if (i < text.length()) {
                    out.append(c);
                }
            } else {
                token.append(c);
            }
        }
        return out.toString();
    }

    private static boolean isDelimiter(char c) {
        return Character.isWhitespace(c) || c == '/' || c == '(' || c == ')' || c == '"' || c == '\'' || c == ','
                || c == ';' || c == '<' || c == '>' || c == '=';
    }

    private static void flush(StringBuilder out, StringBuilder token, String[] previous) {
        if (token.length() == 0) {
            return;
        }
        String t = token.toString();
        token.setLength(0);
        // "(port 8080)" names the port of a host: drop the number too
        boolean portNumber = "port".equalsIgnoreCase(previous[0]) && allDigits(t.endsWith(".") ? t.substring(0, t.length() - 1) : t);
        out.append(portNumber || looksLikeAddress(t) ? MARK : t);
        previous[0] = t;
    }

    static boolean looksLikeAddress(String t) {
        if (t.endsWith(":") || t.endsWith(".")) {
            t = t.substring(0, t.length() - 1);
        }
        if (t.startsWith("http:") || t.startsWith("https:") || t.startsWith("ws:") || t.startsWith("wss:")) {
            return true;
        }
        // host:port (also [v6]:port and ip:port)
        int colon = t.lastIndexOf(':');
        if (colon > 0 && colon < t.length() - 1 && allDigits(t.substring(colon + 1)) && t.length() - colon <= 6
                && !allDigits(t.substring(0, colon))) { // "10:00" is a time, not a host and port
            return true;
        }
        return isIpv4(t) || t.indexOf("::") >= 0;
    }

    private static boolean isIpv4(String t) {
        String[] parts = t.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String p : parts) {
            if (p.isEmpty() || p.length() > 3 || !allDigits(p)) {
                return false;
            }
        }
        return true;
    }

    private static boolean allDigits(String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
