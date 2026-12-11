package de.famfeser.lyndrix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ServerOriginTest {

    private static final String ORIGIN = "https://lyndrix.example.com";

    @Test
    public void normalizeKeepsOnlyTheOrigin() {
        assertEquals(ORIGIN, ServerOrigin.normalize("https://lyndrix.example.com/"));
        assertEquals(ORIGIN, ServerOrigin.normalize("  HTTPS://Lyndrix.Example.com:443/login?x=1 "));
        assertEquals(ORIGIN + ":8443", ServerOrigin.normalize("https://lyndrix.example.com:8443/"));
    }

    @Test
    public void normalizeRejectsEverythingButPlainHttps() {
        assertNull(ServerOrigin.normalize(null));
        assertNull(ServerOrigin.normalize("http://lyndrix.example.com"));
        assertNull(ServerOrigin.normalize("lyndrix.example.com"));
        assertNull(ServerOrigin.normalize("https://"));
        assertNull(ServerOrigin.normalize("https://user@lyndrix.example.com"));
    }

    @Test
    public void sameOriginComparesSchemeHostAndPort() {
        assertTrue(ServerOrigin.isSameOrigin(ORIGIN + "/auth/callback?code=a&next=/", ORIGIN));
        assertFalse(ServerOrigin.isSameOrigin("https://auth.example.com/", ORIGIN));
        assertFalse(ServerOrigin.isSameOrigin("http://lyndrix.example.com/", ORIGIN));
        assertFalse(ServerOrigin.isSameOrigin(ORIGIN + ":8443/", ORIGIN));
        assertFalse(ServerOrigin.isSameOrigin(null, ORIGIN));
    }

    @Test
    public void recognizesTheAuthorizeRequestForThisServer() {
        assertTrue(ServerOrigin.isOidcAuthorizeRequest(
                "https://auth.example.com/application/o/authorize/?response_type=code"
                        + "&redirect_uri=https%3A%2F%2Flyndrix.example.com%2Fauth%2Fcallback%2Foidc"
                        + "&scope=openid+profile",
                ORIGIN));
    }

    @Test
    public void ignoresOtherForeignPages() {
        assertFalse(ServerOrigin.isOidcAuthorizeRequest("https://example.org/docs", ORIGIN));
        assertFalse(ServerOrigin.isOidcAuthorizeRequest(
                "https://auth.example.com/authorize?redirect_uri=https%3A%2F%2Fother.example.org%2Fauth%2Fcallback%2Foidc",
                ORIGIN));
        assertFalse(ServerOrigin.isOidcAuthorizeRequest(
                "https://auth.example.com/authorize?redirect_uri=https%3A%2F%2Flyndrix.example.com.evil.test%2Fauth%2Fcallback%2Foidc",
                ORIGIN));
        assertFalse(ServerOrigin.isOidcAuthorizeRequest(
                "http://auth.example.com/authorize?redirect_uri=https%3A%2F%2Flyndrix.example.com%2Fauth%2Fcallback%2Foidc",
                ORIGIN));
        assertFalse(ServerOrigin.isOidcAuthorizeRequest(
                "https://auth.example.com/authorize?redirect_uri=%zz", ORIGIN));
    }
}
