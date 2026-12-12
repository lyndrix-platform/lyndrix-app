package de.famfeser.lyndrix.g0.mic;

import java.util.Locale;

/**
 * The origin rules of the G0-5 test, in plain Java so they can be tested without a phone. An origin is
 * {@code https://host[:port]} and nothing else: no path, no credentials, no query. The microphone is granted to
 * exactly one configured origin, for exactly one resource (audio capture); everything else is refused.
 */
public final class OriginPolicy {

    /** Value of {@code PermissionRequest.RESOURCE_AUDIO_CAPTURE}. */
    public static final String AUDIO_CAPTURE = "android.webkit.resource.AUDIO_CAPTURE";
    /** Origin used for the negative run: a well-formed origin that no server answers for. */
    public static final String DECOY_ORIGIN = "https://g0-decoy-origin.invalid";

    /** What the policy decides about one permission request. */
    public enum Decision {
        GRANT, DENY_NO_CONFIG, DENY_ORIGIN, DENY_RESOURCE
    }

    private OriginPolicy() {
    }

    /**
     * @return the origin in its normal form (lower case, default port left out), or null if the text is not a
     *         plain https origin
     */
    public static String normalize(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().toLowerCase(Locale.ROOT);
        if (!t.startsWith("https://")) {
            return null;
        }
        String rest = t.substring("https://".length());
        if (rest.endsWith("/")) {
            rest = rest.substring(0, rest.length() - 1);
        }
        if (rest.isEmpty()) {
            return null;
        }
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.' || c == '-' || c == ':'
                    || c == '[' || c == ']';
            if (!ok) {
                return null; // a path, '@', '?', '#', a space, an underscore ...
            }
        }
        String host = rest;
        String port = "";
        if (rest.startsWith("[")) {
            int close = rest.indexOf(']');
            if (close < 0) {
                return null;
            }
            host = rest.substring(0, close + 1);
            String after = rest.substring(close + 1);
            if (!after.isEmpty()) {
                if (!after.startsWith(":")) {
                    return null;
                }
                port = after.substring(1);
            }
        } else {
            int colon = rest.indexOf(':');
            if (colon >= 0) {
                host = rest.substring(0, colon);
                port = rest.substring(colon + 1);
            }
            if (host.indexOf('[') >= 0 || host.indexOf(']') >= 0 || port.indexOf(':') >= 0) {
                return null;
            }
        }
        if (host.isEmpty() || host.length() == 2 && host.equals("[]")) {
            return null;
        }
        if (!port.isEmpty() || rest.endsWith(":")) {
            int p = parsePort(port);
            if (p < 0) {
                return null;
            }
            return p == 443 ? "https://" + host : "https://" + host + ":" + p;
        }
        return "https://" + host;
    }

    private static int parsePort(String s) {
        if (s.isEmpty() || s.length() > 5) {
            return -1;
        }
        int v = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            v = v * 10 + (c - '0');
        }
        return v >= 1 && v <= 65535 ? v : -1;
    }

    /** The origin part of a URL as the policy sees it ("https://host[:port]/path" gives the origin), or null. */
    public static String originOfUrl(String url) {
        if (url == null) {
            return null;
        }
        String u = url.trim();
        if (u.regionMatches(true, 0, "blob:", 0, 5)) {
            u = u.substring(5); // blob:https://host/uuid belongs to the origin that created it
        }
        if (!u.regionMatches(true, 0, "https://", 0, 8)) {
            return null;
        }
        int end = u.length();
        for (int i = 8; i < u.length(); i++) {
            char c = u.charAt(i);
            if (c == '/' || c == '?' || c == '#') {
                end = i;
                break;
            }
        }
        return normalize(u.substring(0, end));
    }

    public static boolean sameOrigin(String a, String b) {
        String x = normalize(a);
        return x != null && x.equals(normalize(b));
    }

    /**
     * Whether a request of the page may leave the WebView: a request to the allowed origin (also a blob URL it
     * created) or inline data. Anything else is blocked, so nothing the page might try can reach another server.
     */
    public static boolean requestAllowed(String url, String allowedOrigin) {
        if (url != null && url.regionMatches(true, 0, "data:", 0, 5)) {
            return true;
        }
        String o = originOfUrl(url);
        return o != null && allowedOrigin != null && o.equals(normalize(allowedOrigin));
    }

    /**
     * The microphone grant: only the configured origin, only audio capture (not camera, not protected media, not
     * anything a later Android release adds).
     */
    public static Decision decide(String allowedOrigin, String requestOrigin, String[] resources) {
        String allowed = normalize(allowedOrigin);
        if (allowed == null) {
            return Decision.DENY_NO_CONFIG;
        }
        String o = normalize(requestOrigin);
        if (o == null || !o.equals(allowed)) {
            return Decision.DENY_ORIGIN;
        }
        if (resources == null || resources.length == 0) {
            return Decision.DENY_RESOURCE;
        }
        for (String r : resources) {
            if (!AUDIO_CAPTURE.equals(r)) {
                return Decision.DENY_RESOURCE;
            }
        }
        return Decision.GRANT;
    }

    /** A certificate fingerprint as 64 lower-case hex digits; accepts colons, spaces and a "sha256" prefix. */
    public static String normalizeFingerprint(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().toLowerCase(Locale.ROOT);
        if (t.startsWith("sha256:") || t.startsWith("sha-256:")) {
            t = t.substring(t.indexOf(':') + 1);
        } else if (t.startsWith("sha256 fingerprint=")) {
            t = t.substring("sha256 fingerprint=".length());
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == ':' || c == ' ') {
                continue;
            }
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) {
                return null;
            }
            sb.append(c);
        }
        return sb.length() == 64 ? sb.toString() : null;
    }
}
