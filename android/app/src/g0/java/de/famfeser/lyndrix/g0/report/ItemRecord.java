package de.famfeser.lyndrix.g0.report;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Everything recorded for one G0 item: verdict, ordered measurements, tester notes, timestamp. */
public final class ItemRecord {

    /** One measured value. Values are plain strings; long ones (test vectors) may span several lines. */
    public static final class Measurement {
        public final String key;
        public final String value;

        public Measurement(String key, String value) {
            this.key = key;
            this.value = value;
        }
    }

    private final String id;
    private final String title;
    private Verdict verdict = Verdict.NOT_RUN;
    private String notes = "";
    /** Epoch milliseconds of the last run or edit; 0 when never touched. */
    private long timestampMillis;
    private final List<Measurement> measurements = new ArrayList<>();
    /** What the test measured and proposed last; null while no test has proposed anything. */
    private Verdict suggested;
    private String suggestedBecause = "";
    /** Who set the verdict: {@link Suggestions#SOURCE_SUGGESTED}, {@link Suggestions#SOURCE_TESTER} or "". */
    private String resultSource = "";
    /** Mandatory reason when the tester's verdict differs from the suggestion. */
    private String overrideNote = "";
    /** A decision item: the design asks for a recorded decision, there is no pass rule and no measured result. */
    private boolean decisionOnly;

    public ItemRecord(String id, String title) {
        this.id = id;
        this.title = title;
    }

    public boolean decisionOnly() {
        return decisionOnly;
    }

    public void setDecisionOnly(boolean decisionOnly) {
        this.decisionOnly = decisionOnly;
    }

    public String id() {
        return id;
    }

    public String title() {
        return title;
    }

    public Verdict verdict() {
        return verdict;
    }

    public void setVerdict(Verdict verdict, long nowMillis) {
        this.verdict = verdict;
        this.timestampMillis = nowMillis;
    }

    public String notes() {
        return notes;
    }

    public void setNotes(String notes, long nowMillis) {
        this.notes = notes == null ? "" : notes;
        this.timestampMillis = nowMillis;
    }

    public long timestampMillis() {
        return timestampMillis;
    }

    public List<Measurement> measurements() {
        return Collections.unmodifiableList(measurements);
    }

    /**
     * Records a value. A key that already exists is replaced in place, so re-running a test updates
     * its numbers instead of piling up duplicates.
     */
    public void put(String key, String value, long nowMillis) {
        timestampMillis = nowMillis;
        for (int i = 0; i < measurements.size(); i++) {
            if (measurements.get(i).key.equals(key)) {
                measurements.set(i, new Measurement(key, value));
                return;
            }
        }
        measurements.add(new Measurement(key, value));
    }

    /** Removes one measurement; returns true if it existed. */
    public boolean remove(String key) {
        for (int i = 0; i < measurements.size(); i++) {
            if (measurements.get(i).key.equals(key)) {
                measurements.remove(i);
                return true;
            }
        }
        return false;
    }

    /** Removes every measurement whose key starts with the prefix and returns what was removed. */
    public List<Measurement> removePrefix(String prefix, long nowMillis) {
        List<Measurement> removed = new ArrayList<>();
        for (int i = measurements.size() - 1; i >= 0; i--) {
            if (measurements.get(i).key.startsWith(prefix)) {
                removed.add(0, measurements.remove(i));
            }
        }
        if (!removed.isEmpty()) {
            timestampMillis = nowMillis;
        }
        return removed;
    }

    /**
     * Clears the measurements <em>and</em> everything derived from them (verdict, suggestion, override),
     * so a bare verdict can never outlive its evidence. Tester notes stay.
     */
    public void clearMeasurements(long nowMillis) {
        measurements.clear();
        suggested = null;
        suggestedBecause = "";
        resultSource = "";
        overrideNote = "";
        if (verdict != Verdict.NOT_IN_BUILD) {
            verdict = Verdict.NOT_RUN;
        }
        timestampMillis = nowMillis;
    }

    public Verdict suggested() {
        return suggested;
    }

    public String suggestedBecause() {
        return suggestedBecause;
    }

    public String resultSource() {
        return resultSource;
    }

    public String overrideNote() {
        return overrideNote;
    }

    /** Low-level setter used by {@link Suggestions} and the store; callers outside should use Suggestions. */
    public void setDecisionState(Verdict suggested, String because, String source, String overrideNote) {
        this.suggested = suggested;
        this.suggestedBecause = because == null ? "" : because;
        this.resultSource = source == null ? "" : source;
        this.overrideNote = overrideNote == null ? "" : overrideNote;
    }
}
