package de.famfeser.lyndrix;

import java.io.UnsupportedEncodingException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLDecoder;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * URL decisions around the configured server origin. Plain Java (no {@code android.*}) so it is
 * covered by local unit tests.
 */
final class ServerOrigin {

    /** The server page that redirects to the identity provider. */
    private static final String OIDC_START_PATH = "/api/auth/oidc/start";

    /** Lower-case DNS name or IPv4 address, or a bracketed IPv6 address. No wildcards, no blanks. */
    private static final Pattern HOST = Pattern.compile(
            "[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*|\\[[0-9a-f:.]+\\]");

    /** Where the core receives the identity provider's answer (below the server origin). */
    private static final String OIDC_CALLBACK_PATH = "/auth/callback/";

    private ServerOrigin() {}

    /**
     * Reduces a user-entered address to a bare {@code https://host[:port]} origin, or {@code null}
     * if it is not a usable https URL (host with blanks or other invalid characters, port out of
     * range). The bridge's allowed-origin rules must not carry a path or a
     * trailing slash, and the UI uses absolute paths, so nothing else of the URL matters.
     */
    static String normalize(String url) {
        URL parsed = parse(url);
        if (parsed == null || !"https".equalsIgnoreCase(parsed.getProtocol())
                || !HOST.matcher(parsed.getHost().toLowerCase(Locale.ROOT)).matches()
                || parsed.getPort() == 0 || parsed.getPort() > 65535) {
            return null;
        }
        return originOf(parsed);
    }

    /** True when {@code url} lives on {@code origin} (a value returned by {@link #normalize}). */
    static boolean isSameOrigin(String url, String origin) {
        URL parsed = parse(url);
        return parsed != null && origin != null && origin.equals(originOf(parsed));
    }

    /** True when {@code url} starts an SSO login on {@code origin}. */
    static boolean isSsoStart(String url, String origin) {
        return isSameOrigin(url, origin) && OIDC_START_PATH.equals(parse(url).getPath());
    }

    /**
     * True when {@code url} is an https page on another host that was asked to send the user back
     * to {@code origin}'s OIDC callback, i.e. the identity provider's authorize request.
     */
    static boolean isOidcAuthorizeRequest(String url, String origin) {
        URL parsed = parse(url);
        if (parsed == null || origin == null || !"https".equalsIgnoreCase(parsed.getProtocol())
                || origin.equals(originOf(parsed)) || parsed.getQuery() == null) {
            return false;
        }
        for (String pair : parsed.getQuery().split("&")) {
            if (!pair.startsWith("redirect_uri=")) {
                continue;
            }
            String target = decode(pair.substring("redirect_uri=".length()));
            URL callback = parse(target);
            return callback != null
                    && origin.equals(originOf(callback))
                    && callback.getPath().startsWith(OIDC_CALLBACK_PATH);
        }
        return false;
    }

    private static URL parse(String url) {
        if (url == null) {
            return null;
        }
        try {
            URL parsed = new URL(url.trim());
            return parsed.getHost().isEmpty() || parsed.getUserInfo() != null ? null : parsed;
        } catch (MalformedURLException e) {
            return null;
        }
    }

    private static String originOf(URL url) {
        String scheme = url.getProtocol().toLowerCase(Locale.ROOT);
        String origin = scheme + "://" + url.getHost().toLowerCase(Locale.ROOT);
        int port = url.getPort();
        return port == -1 || port == url.getDefaultPort() ? origin : origin + ":" + port;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return null;
        }
    }
}
