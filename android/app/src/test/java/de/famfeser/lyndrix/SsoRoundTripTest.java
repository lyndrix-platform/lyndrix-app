package de.famfeser.lyndrix;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SsoRoundTripTest {

    private static final String ORIGIN = "https://lyndrix.example.com";
    private static final String AUTHORIZE = "https://auth.example.com/authorize"
            + "?redirect_uri=https%3A%2F%2Flyndrix.example.com%2Fauth%2Fcallback%2Foidc";

    private final SsoRoundTrip sso = new SsoRoundTrip();

    @Test
    public void keepsTheWholeLoginInTheApp() {
        assertFalse(sso.keepsInApp(ORIGIN + "/api/auth/oidc/start", ORIGIN));
        assertTrue(sso.keepsInApp(AUTHORIZE, ORIGIN));
        assertTrue(sso.keepsInApp("https://auth.example.com/if/flow/login/", ORIGIN));
        assertTrue(sso.keepsInApp("https://federated.example.org/login", ORIGIN));
        // Back on the server: Capacitor's default applies, and the login is over.
        assertFalse(sso.keepsInApp(ORIGIN + "/auth/callback/oidc?code=x", ORIGIN));
        assertFalse(sso.keepsInApp("https://example.org/docs", ORIGIN));
    }

    @Test
    public void foreignLinksLeaveTheApp() {
        assertFalse(sso.keepsInApp("https://auth.example.com/if/user/", ORIGIN));
        assertFalse(sso.keepsInApp("https://example.org/docs", ORIGIN));
        assertFalse(sso.keepsInApp(AUTHORIZE, null));
    }

    @Test
    public void nonHttpsLinksLeaveTheAppDuringTheLogin() {
        assertTrue(sso.keepsInApp(AUTHORIZE, ORIGIN));
        assertFalse(sso.keepsInApp("otpauth://totp/x", ORIGIN));
        assertFalse(sso.keepsInApp("mailto:admin@example.com", ORIGIN));
        assertTrue(sso.keepsInApp("https://auth.example.com/if/flow/login/", ORIGIN));
    }

    @Test
    public void goingBackToTheServerEndsTheLogin() {
        assertTrue(sso.keepsInApp(AUTHORIZE, ORIGIN));
        sso.pageLoaded("https://auth.example.com/if/flow/login/", ORIGIN);
        assertTrue(sso.keepsInApp("https://auth.example.com/next", ORIGIN));
        sso.pageLoaded(ORIGIN + "/login", ORIGIN);
        assertFalse(sso.keepsInApp("https://example.org/docs", ORIGIN));
    }
}
