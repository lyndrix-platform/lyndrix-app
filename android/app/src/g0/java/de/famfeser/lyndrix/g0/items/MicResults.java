package de.famfeser.lyndrix.g0.items;

import android.content.Context;
import de.famfeser.lyndrix.g0.G0Store;
import de.famfeser.lyndrix.g0.mic.MicAssessment;
import de.famfeser.lyndrix.g0.mic.PageReport;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.Suggestions;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Writes what the test page activity measured into the G0-5 record and re-evaluates it (main thread). */
public final class MicResults {

    private MicResults() {
    }

    public static void store(Context c, String mode, List<ItemRecord.Measurement> ms, PageReport report) {
        G0Store store = G0Store.get(c);
        ItemRecord r = store.record("G0-5");
        long now = System.currentTimeMillis();
        r.removePrefix("measured." + mode + ".", now);
        for (ItemRecord.Measurement m : ms) {
            r.put(m.key, m.value, now);
        }
        reevaluate(r, now);
        store.save(r);
    }

    static void reevaluate(ItemRecord r, long now) {
        Map<String, String> m = new HashMap<>();
        for (ItemRecord.Measurement x : r.measurements()) {
            m.put(x.key, x.value);
        }
        MicAssessment a = MicAssessment.evaluate(m);
        Suggestions.apply(r, a.verdict, a.reasons.toString(), now);
    }
}
