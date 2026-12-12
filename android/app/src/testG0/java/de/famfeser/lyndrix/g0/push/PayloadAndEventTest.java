package de.famfeser.lyndrix.g0.push;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class PayloadAndEventTest {

    @Test
    public void payloadRoundTripKeepsPipesInTheText() {
        PushPayload p = PushPayload.of("timing", "ab12", 7, 40, 1700000000123L, "high", "label", "a|b|c");
        PushPayload q = PushPayload.parse(p.toBytes());
        assertNotNull(q);
        assertEquals("timing", q.kind);
        assertEquals("ab12", q.run);
        assertEquals(7, q.seq);
        assertEquals(40, q.total);
        assertEquals(1700000000123L, q.sentAtMs);
        assertEquals("high", q.priority);
        assertEquals("a|b|c", q.text);
    }

    @Test
    public void foreignOrBrokenPlaintextIsNotAPayload() {
        assertNull(PushPayload.parse("hello".getBytes(StandardCharsets.UTF_8)));
        assertNull(PushPayload.parse("G0|2|timing|r|1|1|1|high|l|t".getBytes(StandardCharsets.UTF_8)));
        assertNull(PushPayload.parse("G0|1|timing|r|x|1|1|high|l|t".getBytes(StandardCharsets.UTF_8)));
        assertNull(PushPayload.parse(new byte[] {(byte) 0xff, (byte) 0xfe, 0x7c}));
    }

    @Test
    public void eventLineRoundTripAndSeparatorsAreNeutralised() {
        PushEvent e = new PushEvent().put("a", "x;y=z\nw").put("n", 5).put("b", true);
        PushEvent back = PushEvent.parse(e.toLine());
        assertEquals("x,y:z w", back.get("a"));
        assertEquals(5, back.getLong("n", -1));
        assertTrue(back.getBool("b"));
        assertEquals("", back.get("missing"));
        assertEquals(-1, back.getTri("missing"));
        assertFalse(back.has("missing"));
    }

    @Test
    public void percentileIsNearestRank() {
        long[] v = new long[100];
        for (int i = 0; i < 100; i++) {
            v[i] = i + 1;
        }
        assertEquals(95, Percentile.of(v, 0.95));
        assertEquals(50, Percentile.of(v, 0.5));
        assertEquals(100, Percentile.of(v, 1.0));
        assertEquals(-1, Percentile.of(new long[0], 0.95));
        assertEquals(7, Percentile.of(new long[] {7}, 0.95));
        // 30 samples: ceil(0.95 * 30) = 29th value, so one bad sample does not move p95, two do.
        long[] w = new long[30];
        java.util.Arrays.fill(w, 1000);
        w[29] = Percentile.NEVER;
        assertEquals(1000, Percentile.of(w, 0.95));
        w[28] = Percentile.NEVER;
        assertEquals(Percentile.NEVER, Percentile.of(w, 0.95));
    }

    @Test
    public void senderSummaryParsing() {
        SenderSummary s = SenderSummary.parse("noise G0-RESULT item=G0-3 run=ab12 valid=9 garbage=3 probe=1\n");
        assertNotNull(s);
        assertEquals("G0-3", s.item());
        assertEquals(9, s.getInt("valid", 0));
        assertEquals("ab12", s.get("run"));
        assertEquals(0, s.getInt("none", 0));
        assertNull(SenderSummary.parse("item=G0-3"));
        assertNull(SenderSummary.parse("G0-RESULT run=1"));
        assertNull(SenderSummary.parse(null));
        assertTrue(s.line().startsWith("G0-RESULT item=G0-3"));
    }
}
