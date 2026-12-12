package de.famfeser.lyndrix.g0.push;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ScreenClockTest {

    private static final long MIN = 60_000;

    @Test
    public void countsFromTheLastScreenOff() {
        // started the phase at minute 0, used the phone until minute 25, locked it: 30 minutes at minute 55
        assertEquals(30, ScreenClock.minutesOff(25 * MIN, 24 * MIN, 55 * MIN));
        assertEquals(0, ScreenClock.minutesOff(25 * MIN, 0, 25 * MIN + 59_000));
    }

    @Test
    public void aScreenOnAfterTheScreenOffBreaksIt() {
        assertEquals(-1, ScreenClock.minutesOff(10 * MIN, 20 * MIN, 90 * MIN));
    }

    @Test
    public void unknownOrImpossibleIsMinusOne() {
        assertEquals(-1, ScreenClock.minutesOff(0, 0, 90 * MIN));
        assertEquals(-1, ScreenClock.minutesOff(50 * MIN, 0, 10 * MIN));
    }

    @Test
    public void aPhoneUsedAtMinuteTenAndLockedAtTwentyFiveIsNotIdleThirtyAtMinuteThirty() {
        // the old button-based rule would have said 30 minutes idle here
        assertEquals(5, ScreenClock.minutesOff(25 * MIN, 10 * MIN, 30 * MIN));
    }
}
