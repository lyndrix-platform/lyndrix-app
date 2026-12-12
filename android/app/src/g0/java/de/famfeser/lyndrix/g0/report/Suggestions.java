package de.famfeser.lyndrix.g0.report;

/**
 * Applies a test's suggested result to an item. The tester's choice wins: the verdict follows the
 * suggestion only while it is still "not run" or equals the previous suggestion.
 */
public final class Suggestions {

    public static final String KEY = "suggested_result";
    public static final String KEY_BECAUSE = "suggested_because";

    private Suggestions() {
    }

    public static void apply(ItemRecord r, Verdict suggested, String because, long nowMillis) {
        String previous = null;
        for (ItemRecord.Measurement m : r.measurements()) {
            if (m.key.equals(KEY)) {
                previous = m.value;
            }
        }
        boolean follows = r.verdict() == Verdict.NOT_RUN
                || (previous != null && previous.equals(r.verdict().label()));
        r.put(KEY, suggested.label(), nowMillis);
        r.put(KEY_BECAUSE, because, nowMillis);
        if (follows) {
            r.setVerdict(suggested, nowMillis);
        }
    }
}
