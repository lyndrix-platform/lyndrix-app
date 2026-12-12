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

    public ItemRecord(String id, String title) {
        this.id = id;
        this.title = title;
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

    public void clearMeasurements(long nowMillis) {
        measurements.clear();
        timestampMillis = nowMillis;
    }
}
