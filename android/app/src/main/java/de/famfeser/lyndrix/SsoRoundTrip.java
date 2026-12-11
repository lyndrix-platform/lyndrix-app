package de.famfeser.lyndrix;

/**
 * Tracks an SSO login. It begins only when the server's SSO start page is followed, as the very next
 * navigation, by an authorize request that points back to that server, and it ends when a server page
 * is reached again. In between, https navigations have to stay in the WebView.
 * Plain Java; used from the UI thread only.
 */
final class SsoRoundTrip {

    private final boolean bridgeBoundToOrigin;
    /** True only if the last navigation was the server's SSO start page. */
    private boolean startSeen;
    private boolean inProgress;

    /**
     * @param bridgeBoundToOrigin whether the WebView can limit the native bridge to the server
     *     origin; if not, no foreign page is ever kept in the app
     */
    SsoRoundTrip(boolean bridgeBoundToOrigin) {
        this.bridgeBoundToOrigin = bridgeBoundToOrigin;
    }

    /** Called for every navigation; true when {@code url} must be loaded inside the app. */
    boolean keepsInApp(String url, String origin) {
        boolean followsStart = startSeen;
        startSeen = false;
        if (origin == null || ServerOrigin.isSameOrigin(url, origin)) {
            inProgress = false;
            startSeen = ServerOrigin.isSsoStart(url, origin);
            return false;
        }
        if (!bridgeBoundToOrigin) {
            return false;
        }
        if (followsStart && ServerOrigin.isOidcAuthorizeRequest(url, origin)) {
            inProgress = true;
        }
        return inProgress && url.regionMatches(true, 0, "https://", 0, 8);
    }

    /**
     * Ends an abandoned login (back button) or a start page that did not redirect; neither shows up
     * as a navigation.
     */
    void pageLoaded(String url, String origin) {
        if (ServerOrigin.isSameOrigin(url, origin) && !ServerOrigin.isSsoStart(url, origin)) {
            startSeen = false;
            inProgress = false;
        }
    }
}
