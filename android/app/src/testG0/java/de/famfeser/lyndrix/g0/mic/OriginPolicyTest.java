package de.famfeser.lyndrix.g0.mic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.mic.OriginPolicy.Decision;
import org.junit.Test;

public class OriginPolicyTest {

    private static final String ORIGIN = "https://192.0.2.10:8443";
    private static final String[] AUDIO = {OriginPolicy.AUDIO_CAPTURE};

    @Test
    public void normalizesCaseSlashAndDefaultPort() {
        assertEquals("https://example.test", OriginPolicy.normalize(" HTTPS://Example.TEST:443/ "));
        assertEquals(ORIGIN, OriginPolicy.normalize("https://192.0.2.10:8443/"));
        assertEquals("https://[2001:db8::1]:8443", OriginPolicy.normalize("https://[2001:db8::1]:8443"));
    }

    @Test
    public void refusesAnythingThatIsNotAPlainHttpsOrigin() {
        for (String bad : new String[] {null, "", "http://192.0.2.10:8443", "192.0.2.10:8443", "https://",
            "https://user@192.0.2.10", "https://192.0.2.10/page", "https://192.0.2.10?x=1", "https://192.0.2.10#f",
            "https://host:0", "https://host:65536", "https://host:", "https://host:12ab", "https://a b", "ftp://host",
            "https://[::1", "https://host_name"}) {
            assertNull("must be refused: " + bad, OriginPolicy.normalize(bad));
        }
    }

    @Test
    public void originOfUrlTakesSchemeHostPortAndLooksInsideBlobUrls() {
        assertEquals(ORIGIN, OriginPolicy.originOfUrl("https://192.0.2.10:8443/x/y?q=1#f"));
        assertEquals(ORIGIN, OriginPolicy.originOfUrl("blob:https://192.0.2.10:8443/0a1b-2c"));
        assertNull(OriginPolicy.originOfUrl("http://192.0.2.10:8443/"));
        assertNull(OriginPolicy.originOfUrl("javascript:alert(1)"));
    }

    @Test
    public void differentPortSchemeHostOrSubdomainIsAnotherOrigin() {
        assertTrue(OriginPolicy.sameOrigin(ORIGIN, "https://192.0.2.10:8443/"));
        assertFalse(OriginPolicy.sameOrigin(ORIGIN, "https://192.0.2.10:8444"));
        assertFalse(OriginPolicy.sameOrigin(ORIGIN, "https://192.0.2.11:8443"));
        assertFalse(OriginPolicy.sameOrigin(ORIGIN, "http://192.0.2.10:8443"));
        assertFalse(OriginPolicy.sameOrigin("https://example.test", "https://www.example.test"));
        assertFalse(OriginPolicy.sameOrigin("https://example.test", "https://example.test.evil.invalid"));
        assertFalse(OriginPolicy.sameOrigin(ORIGIN, null));
    }

    @Test
    public void grantsOnlyTheConfiguredOriginForAudioCaptureAlone() {
        assertEquals(Decision.GRANT, OriginPolicy.decide(ORIGIN, "https://192.0.2.10:8443/", AUDIO));
    }

    @Test
    public void refusesAnotherOrigin() {
        assertEquals(Decision.DENY_ORIGIN, OriginPolicy.decide(ORIGIN, "https://192.0.2.10:9999", AUDIO));
        assertEquals(Decision.DENY_ORIGIN, OriginPolicy.decide(ORIGIN, OriginPolicy.DECOY_ORIGIN, AUDIO));
        assertEquals(Decision.DENY_ORIGIN, OriginPolicy.decide(ORIGIN, null, AUDIO));
        assertEquals(Decision.DENY_ORIGIN, OriginPolicy.decide(ORIGIN, "not an origin", AUDIO));
    }

    @Test
    public void refusesCameraAndEveryOtherResourceEvenFromTheRightOrigin() {
        assertEquals(Decision.DENY_RESOURCE, OriginPolicy.decide(ORIGIN, ORIGIN,
                new String[] {OriginPolicy.AUDIO_CAPTURE, "android.webkit.resource.VIDEO_CAPTURE"}));
        assertEquals(Decision.DENY_RESOURCE, OriginPolicy.decide(ORIGIN, ORIGIN,
                new String[] {"android.webkit.resource.VIDEO_CAPTURE"}));
        assertEquals(Decision.DENY_RESOURCE, OriginPolicy.decide(ORIGIN, ORIGIN,
                new String[] {"android.webkit.resource.PROTECTED_MEDIA_ID"}));
        assertEquals(Decision.DENY_RESOURCE, OriginPolicy.decide(ORIGIN, ORIGIN, new String[0]));
        assertEquals(Decision.DENY_RESOURCE, OriginPolicy.decide(ORIGIN, ORIGIN, null));
    }

    @Test
    public void refusesEverythingWithoutAConfiguredOrigin() {
        assertEquals(Decision.DENY_NO_CONFIG, OriginPolicy.decide(null, ORIGIN, AUDIO));
        assertEquals(Decision.DENY_NO_CONFIG, OriginPolicy.decide("http://192.0.2.10", ORIGIN, AUDIO));
    }

    @Test
    public void onlyTheAllowedOriginAndInlineDataMayLeaveTheWebView() {
        assertTrue(OriginPolicy.requestAllowed("https://192.0.2.10:8443/", ORIGIN));
        assertTrue(OriginPolicy.requestAllowed("blob:https://192.0.2.10:8443/abc", ORIGIN));
        assertTrue(OriginPolicy.requestAllowed("data:audio/wav;base64,AAAA", ORIGIN));
        assertFalse(OriginPolicy.requestAllowed("https://198.51.100.7/collect", ORIGIN));
        assertFalse(OriginPolicy.requestAllowed("blob:https://198.51.100.7/abc", ORIGIN));
        assertFalse(OriginPolicy.requestAllowed("http://192.0.2.10:8443/", ORIGIN));
        assertFalse(OriginPolicy.requestAllowed("wss://192.0.2.10:8443/", ORIGIN));
        assertFalse(OriginPolicy.requestAllowed(null, ORIGIN));
    }

    @Test
    public void fingerprintAcceptsCommonNotationsAndNothingElse() {
        String hex = "ab".repeat(32);
        assertEquals(hex, OriginPolicy.normalizeFingerprint(hex));
        assertEquals(hex, OriginPolicy.normalizeFingerprint("SHA256:" + hex.toUpperCase()));
        StringBuilder colons = new StringBuilder();
        for (int i = 0; i < 32; i++) {
            colons.append(i > 0 ? ":" : "").append("AB");
        }
        assertEquals(hex, OriginPolicy.normalizeFingerprint("sha256 Fingerprint=" + colons));
        assertEquals(hex, OriginPolicy.normalizeFingerprint(colons.toString()));
        assertNull(OriginPolicy.normalizeFingerprint("ab".repeat(31)));
        assertNull(OriginPolicy.normalizeFingerprint("zz".repeat(32)));
        assertNull(OriginPolicy.normalizeFingerprint(null));
    }
}
