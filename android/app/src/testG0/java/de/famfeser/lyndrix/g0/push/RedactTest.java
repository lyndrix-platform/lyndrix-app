package de.famfeser.lyndrix.g0.push;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.net.ConnectException;
import java.net.UnknownHostException;
import org.junit.Test;

public class RedactTest {

    @Test
    public void anErrorKeepsOnlyItsClassName() {
        assertEquals("ConnectException", Redact.error(new ConnectException("failed to connect to /192.0.2.10 (port 8080)")));
        assertEquals("UnknownHostException", Redact.error(new UnknownHostException("push.example.org")));
    }

    @Test
    public void addressesInFreeTextAreRemoved() {
        String s = Redact.scrub("failed to connect to /192.0.2.10 (port 8080) via http://192.0.2.10:8080/up1 and host:8080");
        assertFalse(s, s.contains("192.0.2.10"));
        assertFalse(s, s.contains("8080"));
        assertTrue(s, s.contains(Redact.MARK));
        assertEquals("plain words stay", Redact.scrub("plain words stay"));
    }

    @Test
    public void anEventLineNeverHoldsAnAddress() {
        PushEvent ev = new PushEvent().put("fetch_error", "failed to connect to /192.0.2.10:8080")
                .put("error", "https://example.org:8443/x");
        String line = ev.toLine();
        assertFalse(line, line.contains("192.0.2"));
        assertFalse(line, line.contains("8443"));
        assertFalse(line, line.contains("example.org"));
    }

    @Test
    public void numbersAndVersionsAreNotTouched() {
        assertEquals("sdk=35 t=1700000000123 p95=14999", Redact.scrub("sdk=35 t=1700000000123 p95=14999"));
        assertEquals("version 3.3.6 ok", Redact.scrub("version 3.3.6 ok"));
    }

    @Test
    public void aTimeOfDayIsNotAnAddress() {
        assertEquals("night 10:00 to 12:30", Redact.scrub("night 10:00 to 12:30"));
        assertEquals("<address removed>", Redact.scrub("localhost:8080"));
    }
}
