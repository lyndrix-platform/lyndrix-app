package de.famfeser.lyndrix.g0;

import android.content.Context;
import android.content.SharedPreferences;
import de.famfeser.lyndrix.g0.items.G0Items;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The recorded state of every G0 item, persisted in SharedPreferences so a test run survives a
 * restart of the app (a tester may reboot the phone or toggle flight mode between steps).
 *
 * <p>Main thread only: every caller (screens, the notification prompt, test callbacks) posts here.</p>
 */
public final class G0Store {

    private static final String PREFS = "g0_state";
    private static G0Store instance;

    private final SharedPreferences prefs;
    private final Map<String, ItemRecord> records = new LinkedHashMap<>();

    private G0Store(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        for (ItemRecord template : G0Items.templates()) {
            records.put(template.id(), load(template));
        }
    }

    public static synchronized G0Store get(Context context) {
        if (instance == null) {
            instance = new G0Store(context);
        }
        return instance;
    }

    public ItemRecord record(String id) {
        return records.get(id);
    }

    public List<ItemRecord> all() {
        return new ArrayList<>(records.values());
    }

    /** Writes the record's current state; call after every change. */
    public void save(ItemRecord r) {
        SharedPreferences.Editor e = prefs.edit();
        String p = r.id() + ".";
        // Drop the old measurement block first so a shrunk list leaves nothing behind.
        int old = prefs.getInt(p + "mcount", 0);
        for (int i = 0; i < old; i++) {
            e.remove(p + "m." + i + ".k").remove(p + "m." + i + ".v");
        }
        e.putString(p + "verdict", r.verdict().jsonName());
        e.putString(p + "notes", r.notes());
        e.putLong(p + "ts", r.timestampMillis());
        e.putString(p + "suggested", r.suggested() == null ? "" : r.suggested().jsonName());
        e.putString(p + "suggested_because", r.suggestedBecause());
        e.putString(p + "source", r.resultSource());
        e.putString(p + "override_note", r.overrideNote());
        e.putInt(p + "mcount", r.measurements().size());
        for (int i = 0; i < r.measurements().size(); i++) {
            e.putString(p + "m." + i + ".k", r.measurements().get(i).key);
            e.putString(p + "m." + i + ".v", r.measurements().get(i).value);
        }
        e.apply();
    }

    private ItemRecord load(ItemRecord template) {
        ItemRecord r = new ItemRecord(template.id(), template.title());
        r.setDecisionOnly(template.decisionOnly());
        if (template.verdict() == Verdict.NOT_IN_BUILD) {
            r.setVerdict(Verdict.NOT_IN_BUILD, 0);
            return r;
        }
        String p = r.id() + ".";
        long ts = prefs.getLong(p + "ts", 0);
        int n = prefs.getInt(p + "mcount", 0);
        for (int i = 0; i < n; i++) {
            r.put(prefs.getString(p + "m." + i + ".k", ""), prefs.getString(p + "m." + i + ".v", ""), ts);
        }
        r.setNotes(prefs.getString(p + "notes", ""), ts);
        r.setVerdict(Verdict.fromJsonName(prefs.getString(p + "verdict", null)), ts);
        String sug = prefs.getString(p + "suggested", "");
        r.setDecisionState(sug.isEmpty() ? null : Verdict.fromJsonName(sug),
                prefs.getString(p + "suggested_because", ""), prefs.getString(p + "source", ""),
                prefs.getString(p + "override_note", ""));
        return r;
    }
}
