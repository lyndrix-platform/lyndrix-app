package de.famfeser.lyndrix;

/**
 * Tracks an SSO login from the identity provider's authorize request until a page of the server has
 * loaded again. In between, https navigations belong to the login and have to stay in the WebView.
 * Plain Java; used from the UI thread only.
 */
final class SsoRoundTrip {

    private boolean inProgress;

    /** Called for every navigation; true when {@code url} must be loaded inside the app. */
    boolean keepsInApp(String url, String origin) {
        if (origin == null || ServerOrigin.isSameOrigin(url, origin)) {
            inProgress = false;
            return false;
        }
        if (ServerOrigin.isOidcAuthorizeRequest(url, origin)) {
            inProgress = true;
        }
        return inProgress && url.regionMatches(true, 0, "https://", 0, 8);
    }

    /** Ends an abandoned login (back button), which never shows up as a navigation. */
    void pageLoaded(String url, String origin) {
        if (ServerOrigin.isSameOrigin(url, origin)) {
            inProgress = false;
        }
    }
}
