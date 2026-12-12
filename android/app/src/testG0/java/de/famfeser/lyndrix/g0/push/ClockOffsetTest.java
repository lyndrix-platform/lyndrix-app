package de.famfeser.lyndrix.g0.push;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class ClockOffsetTest {

    /** A device whose clock is {@code offset} ms ahead of the server, polling every 100 ms with 20 ms round trips. */
    private static List<ClockOffset.Sample> poll(long offset, long startServerMs, int count) {
        List<ClockOffset.Sample> l = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long serverAtRequest = startServerMs + i * 100L; // true server time when the request is handled
            long before = serverAtRequest + offset - 10;
            long after = serverAtRequest + offset + 10;
            l.add(new ClockOffset.Sample(before, after, (serverAtRequest / 1000) * 1000));
        }
        return l;
    }

    @Test
    public void theTickOfTheServersSecondPinsTheOffset() {
        ClockOffset.Estimate e = ClockOffset.estimate(poll(20_000, 1_700_000_000_350L, 20));
        assertNotNull(e);
        assertTrue("offset " + e.offsetMs, Math.abs(e.offsetMs - 20_000) <= 100);
        assertTrue(e.uncertaintyMs <= 100);
    }

    @Test
    public void aClockBehindGivesANegativeOffset() {
        ClockOffset.Estimate e = ClockOffset.estimate(poll(-7_300, 1_700_000_000_050L, 20));
        assertTrue("offset " + e.offsetMs, Math.abs(e.offsetMs + 7_300) <= 100);
    }

    @Test
    public void noTickInTheSamplesMeansUnknown() {
        assertNull(ClockOffset.estimate(poll(0, 1_700_000_000_000L, 5))); // 400 ms: the second never changes
        assertNull(ClockOffset.estimate(new ArrayList<ClockOffset.Sample>()));
        assertNull(ClockOffset.estimate(null));
    }

    @Test
    public void aTooCoarseEstimateIsUnknown() {
        List<ClockOffset.Sample> l = new ArrayList<>();
        l.add(new ClockOffset.Sample(0, 10, 1000));
        l.add(new ClockOffset.Sample(1990, 2000, 2000));
        assertNull(ClockOffset.estimate(l));
    }

    @Test
    public void aGapOfSecondsIsNotATick() {
        List<ClockOffset.Sample> l = new ArrayList<>();
        l.add(new ClockOffset.Sample(0, 10, 1000));
        l.add(new ClockOffset.Sample(100, 110, 5000));
        assertNull(ClockOffset.estimate(l));
    }

    @Test
    public void driftIsTheAbsoluteChange() {
        assertEquals(1500, ClockOffset.drift(-200, 1300));
        assertEquals(1500, ClockOffset.drift(1300, -200));
    }
}
