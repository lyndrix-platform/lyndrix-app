package de.famfeser.lyndrix.g0.report;

/**
 * Keeps the measured suggestion and the tester's verdict apart. A test only ever <em>proposes</em> a
 * result; the tester may choose another one, but then the report says so: the verdict stays next to
 * the last suggestion, flagged as an override with a mandatory reason.
 */
public final class Suggestions {

    public static final String SOURCE_SUGGESTED = "suggested";
    public static final String SOURCE_TESTER = "tester";

    private Suggestions() {
    }

    /**
     * Stores a new suggestion. The verdict follows it unless the tester has chosen a different verdict
     * on purpose (source "tester"); a tester verdict is never overwritten.
     */
    public static void apply(ItemRecord r, Verdict suggested, String because, long nowMillis) {
        boolean testerOwns = SOURCE_TESTER.equals(r.resultSource()) && r.verdict() != Verdict.NOT_RUN;
        String note = r.overrideNote();
        String source = r.resultSource();
        if (!testerOwns) {
            r.setVerdict(suggested, nowMillis);
            source = SOURCE_SUGGESTED;
            note = "";
        }
        r.setDecisionState(suggested, because, source, note);
    }

    /**
     * True if the tester's verdict is not backed by a measured suggestion: it differs from the suggestion,
     * or no test has proposed anything at all.
     */
    public static boolean overridesSuggestion(ItemRecord r) {
        return SOURCE_TESTER.equals(r.resultSource())
                && r.verdict() != Verdict.NOT_RUN
                && (r.suggested() == null || r.verdict() != r.suggested());
    }

    /** Whether choosing {@code v} now needs a reason: it contradicts the suggestion, or there is none. */
    public static boolean needsOverrideNote(ItemRecord r, Verdict v) {
        return v != Verdict.NOT_RUN && (r.suggested() == null || v != r.suggested());
    }

    /**
     * The tester chooses a verdict. A choice that contradicts the suggestion is accepted only with a
     * non-blank note; it is then recorded as an override. Returns false (and changes nothing) otherwise.
     */
    public static boolean choose(ItemRecord r, Verdict v, String note, long nowMillis) {
        boolean needs = needsOverrideNote(r, v);
        String trimmed = note == null ? "" : note.trim();
        if (needs && trimmed.isEmpty()) {
            return false;
        }
        r.setVerdict(v, nowMillis);
        if (needs) {
            r.setDecisionState(r.suggested(), r.suggestedBecause(), SOURCE_TESTER, trimmed);
        } else if (v == Verdict.NOT_RUN) {
            r.setDecisionState(r.suggested(), r.suggestedBecause(), "", "");
        } else {
            r.setDecisionState(r.suggested(), r.suggestedBecause(), SOURCE_SUGGESTED, "");
        }
        return true;
    }

    /** Forgets the suggestion (not the tester's verdict), e.g. because the evidence behind it was discarded. */
    public static void resetSuggestion(ItemRecord r, long nowMillis) {
        boolean testerOwns = SOURCE_TESTER.equals(r.resultSource()) && r.verdict() != Verdict.NOT_RUN;
        if (!testerOwns) {
            r.setVerdict(Verdict.NOT_RUN, nowMillis);
            r.setDecisionState(null, "", "", "");
        } else {
            r.setDecisionState(null, "", r.resultSource(), r.overrideNote());
        }
    }

    /** Short text for lists: the verdict, plus "(overrides fail)" when it contradicts the measurement. */
    public static String describe(ItemRecord r) {
        if (r.decisionOnly()) {
            return "decision item, decided by the supervisor (no pass rule)";
        }
        String label = r.verdict().label();
        if (overridesSuggestion(r)) {
            return label + (r.suggested() == null ? " (tester override, no measured suggestion)"
                    : " (tester overrides " + r.suggested().label() + ")");
        }
        return label;
    }
}
