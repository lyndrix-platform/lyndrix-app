package de.famfeser.lyndrix.g0.push;

import java.util.List;

/**
 * Offset of a device's wall clock against the test server's clock, from the HTTP {@code Date} header (whole
 * seconds). A single sample is only good to one second, so the estimate waits for the moment the server's second
 * changes: between the request that still saw second S and the next one that saw S+1 the server's clock passed
 * the full second, which pins the offset to about the spacing of the two requests (tens of milliseconds)
 * instead of a second. The sender tool does the same with the same arithmetic.
 */
public final class ClockOffset {

    /** One request: the device's clock before sending, after the answer arrived, and the answer's Date header. */
    public static final class Sample {
        public final long beforeMs;
        public final long afterMs;
        public final long serverMs;

        public Sample(long beforeMs, long afterMs, long serverMs) {
            this.beforeMs = beforeMs;
            this.afterMs = afterMs;
            this.serverMs = serverMs;
        }

        long mid() {
            return (beforeMs + afterMs) / 2;
        }
    }

    public static final class Estimate {
        /** Device clock minus server clock, in milliseconds. */
        public final long offsetMs;
        /** Largest error this estimate can have, in milliseconds. */
        public final long uncertaintyMs;

        Estimate(long offsetMs, long uncertaintyMs) {
            this.offsetMs = offsetMs;
            this.uncertaintyMs = uncertaintyMs;
        }
    }

    /** An estimate worse than this is not used: the offset counts as unknown. */
    public static final long MAX_UNCERTAINTY_MS = 500;

    private ClockOffset() {
    }

    /**
     * @param samples requests in the order they were made, each with a Date header (serverMs a whole second)
     * @return the estimate, or null when the server's second never changed in the samples or the estimate is
     * too coarse ({@link #MAX_UNCERTAINTY_MS}): the offset is then unknown
     */
    public static Estimate estimate(List<Sample> samples) {
        if (samples == null) {
            return null;
        }
        for (int i = 1; i < samples.size(); i++) {
            Sample a = samples.get(i - 1);
            Sample b = samples.get(i);
            if (b.serverMs > a.serverMs) {
                if (b.serverMs - a.serverMs != 1000) {
                    return null; // a gap of seconds: the tick is not pinned
                }
                // The server's clock reached b.serverMs somewhere between the two requests' arrival at the server.
                long local = (a.mid() + b.mid()) / 2;
                long uncertainty = (b.mid() - a.mid()) / 2 + Math.max(a.afterMs - a.beforeMs, b.afterMs - b.beforeMs) / 2;
                if (uncertainty > MAX_UNCERTAINTY_MS) {
                    return null;
                }
                return new Estimate(local - b.serverMs, uncertainty);
            }
        }
        return null;
    }

    /** The drift between two offsets of the same pair of devices, absolute, in milliseconds. */
    public static long drift(long startOffsetMs, long endOffsetMs) {
        return Math.abs(endOffsetMs - startOffsetMs);
    }
}
