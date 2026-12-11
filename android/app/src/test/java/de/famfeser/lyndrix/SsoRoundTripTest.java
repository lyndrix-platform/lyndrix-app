package de.famfeser.lyndrix;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SsoRoundTripTest {

    private static final String ORIGIN = "https://lyndrix.example.com";
    private static final String START = ORIGIN + "/api/auth/oidc/start?next=%2F";
    private static final String AUTHORIZE = "https://auth.example.com/authorize"
            + "?redirect_uri=https%3A%2F%2Flyndrix.example.com%2Fauth%2Fcallback%2Foidc";

    private final SsoRoundTrip sso = new SsoRoundTrip(true);

    private void startLogin() {
        assertFalse(sso.keepsInApp(START, ORIGIN));
        assertTrue(sso.keepsInApp(AUTHORIZE, ORIGIN));
    }

    @Test
    public void keepsTheWholeLoginInTheApp() {
        startLogin();
        assertTrue(sso.keepsInApp("https://auth.example.com/if/flow/login/", ORIGIN));
        assertTrue(sso.keepsInApp("https://federated.example.org/login", ORIGIN));
        // Back on the server: Capacitor's default applies, and the login is over.
        assertFalse(sso.keepsInApp(ORIGIN + "/auth/callback/oidc?code=x", ORIGIN));
        assertFalse(sso.keepsInApp("https://example.org/docs", ORIGIN));
    }

    @Test
    public void authorizeLinkWithoutStartStaysExternal() {
        assertFalse(sso.keepsInApp(AUTHORIZE, ORIGIN));
        assertFalse(sso.keepsInApp("https://auth.example.com/if/flow/login/", ORIGIN));
    }

    @Test
    public void onlyTheVeryNextNavigationMayOpenTheLogin() {
        assertFalse(sso.keepsInApp(START, ORIGIN));
        assertFalse(sso.keepsInApp(ORIGIN + "/dashboard", ORIGIN));
        assertFalse(sso.keepsInApp(AUTHORIZE, ORIGIN));

        assertFalse(sso.keepsInApp(START, ORIGIN));
        assertFalse(sso.keepsInApp("https://example.org/docs", ORIGIN));
        assertFalse(sso.keepsInApp(AUTHORIZE, ORIGIN));
    }

    @Test
    public void startPageThatDoesNotRedirectOpensNothing() {
        assertFalse(sso.keepsInApp(START, ORIGIN));
        sso.pageLoaded(ORIGIN + "/login", ORIGIN);
        assertFalse(sso.keepsInApp(AUTHORIZE, ORIGIN));
    }

    @Test
    public void finishedStartPageDoesNotBreakTheLogin() {
        assertFalse(sso.keepsInApp(START, ORIGIN));
        sso.pageLoaded(START, ORIGIN);
        assertTrue(sso.keepsInApp(AUTHORIZE, ORIGIN));
    }

    @Test
    public void nothingForeignStaysWithoutAnOriginBoundBridge() {
        SsoRoundTrip legacy = new SsoRoundTrip(false);
        assertFalse(legacy.keepsInApp(START, ORIGIN));
        assertFalse(legacy.keepsInApp(AUTHORIZE, ORIGIN));
        assertFalse(legacy.keepsInApp("https://auth.example.com/if/flow/login/", ORIGIN));
    }

    @Test
    public void foreignLinksLeaveTheApp() {
        assertFalse(sso.keepsInApp("https://auth.example.com/if/user/", ORIGIN));
        assertFalse(sso.keepsInApp("https://example.org/docs", ORIGIN));
        assertFalse(sso.keepsInApp(AUTHORIZE, null));
    }

    @Test
    public void nonHttpsLinksLeaveTheAppDuringTheLogin() {
        startLogin();
        assertFalse(sso.keepsInApp("otpauth://totp/x", ORIGIN));
        assertFalse(sso.keepsInApp("mailto:admin@example.com", ORIGIN));
        assertTrue(sso.keepsInApp("https://auth.example.com/if/flow/login/", ORIGIN));
    }

    @Test
    public void goingBackToTheServerEndsTheLogin() {
        startLogin();
        sso.pageLoaded("https://auth.example.com/if/flow/login/", ORIGIN);
        assertTrue(sso.keepsInApp("https://auth.example.com/next", ORIGIN));
        sso.pageLoaded(ORIGIN + "/login", ORIGIN);
        assertFalse(sso.keepsInApp("https://example.org/docs", ORIGIN));
    }
}
