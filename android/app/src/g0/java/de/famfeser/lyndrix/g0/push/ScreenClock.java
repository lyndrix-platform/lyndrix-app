package de.famfeser.lyndrix.g0.push;

/**
 * Minutes the screen has been off, from the last screen-off and screen-on events the app saw (not from a button
 * press): the design's "screen off 30 minutes or more" is about the phone, not about when the tester tapped.
 */
public final class ScreenClock {

    private ScreenClock() {
    }

    /**
     * @param lastOffAt wall-clock time of the last screen-off event the app saw, 0 if none
     * @param lastOnAt  wall-clock time of the last screen-on event the app saw (or of the app being opened), 0 if none
     * @return whole minutes since the screen went off, or -1 when the screen is on or the time is not known
     */
    public static long minutesOff(long lastOffAt, long lastOnAt, long now) {
        if (lastOffAt <= 0 || lastOnAt > lastOffAt || now < lastOffAt) {
            return -1;
        }
        return (now - lastOffAt) / 60_000;
    }
}
