package de.famfeser.lyndrix.g0.report;

/** Outcome of one G0 item as the tester records it (a test may only propose one). */
public enum Verdict {
    /** Nothing recorded yet. */
    NOT_RUN("not_run", "not run"),
    /** Behaves as the design expects. */
    PASS("pass", "pass"),
    /** Does not behave as the design expects; the design's fallback applies. */
    FAIL("fail", "fail"),
    /** Works, but differently from what the design assumed; the details say how. */
    CHANGED("changed", "changed"),
    /** The item exists in the design but this build has no test for it. */
    NOT_IN_BUILD("not_in_this_build", "not in this build");

    private final String jsonName;
    private final String label;

    Verdict(String jsonName, String label) {
        this.jsonName = jsonName;
        this.label = label;
    }

    /** Stable machine name used in the JSON report and in persisted state. */
    public String jsonName() {
        return jsonName;
    }

    /** Human-readable name for screens and the Markdown report. */
    public String label() {
        return label;
    }

    /** Parses a persisted name; unknown or null values become {@link #NOT_RUN}. */
    public static Verdict fromJsonName(String name) {
        for (Verdict v : values()) {
            if (v.jsonName.equals(name)) {
                return v;
            }
        }
        return NOT_RUN;
    }
}
