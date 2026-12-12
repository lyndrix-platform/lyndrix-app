package de.famfeser.lyndrix.g0.items;

import android.app.Activity;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.List;

/**
 * What a running test may do with the screen it runs on. All methods may be called from any thread
 * except {@link #activity()} and {@link #record()} (main thread).
 */
public interface ItemHost {

    interface PermissionResult {
        void onResult(boolean granted);
    }

    Activity activity();

    /** The item's record as currently stored (main thread; read-only use). */
    ItemRecord record();

    /** Stores one measurement (replacing an earlier value of the same key) and refreshes the screen. */
    void put(String key, String value);

    void putAll(List<ItemRecord.Measurement> measurements);

    /** Shows a transient progress line above the buttons; not part of the report. */
    void status(String line);

    /**
     * Records a suggested result with its reasons. The verdict itself changes only while the tester
     * has not chosen one, or still holds the previous suggestion.
     */
    void suggest(Verdict verdict, String reasons);

    interface TextResult {
        void onText(String text);
    }

    interface YesNoResult {
        void onAnswer(boolean yes);
    }

    interface ChoiceResult {
        void onChoice(int index);
    }

    /**
     * Asks to pick one of several answers (cannot be dismissed without choosing) and reports the index on the main
     * thread. Used for facts only the tester can see; the answers go into the report as declared facts.
     */
    void askChoice(String title, String message, String[] labels, ChoiceResult callback);

    /** Asks a yes/no question that cannot be dismissed and reports the answer on the main thread. */
    void askYesNo(String title, String message, YesNoResult callback);

    /** Removes every measurement whose key starts with one of the prefixes (stale evidence of an earlier run). */
    void removePrefixes(String... prefixes);

    /** Stores the record after the item changed it directly (for example a re-evaluation) and redraws the screen. */
    void commit();

    /** Runs the code on the main thread (the store may only be touched there). */
    void runOnMain(Runnable r);

    /** Removes one measurement. */
    void remove(String key);

    /** Forgets the suggestion made from measurements that were just discarded. */
    void resetSuggestion();

    /** Asks the tester for a mandatory text (blank is refused) and reports it on the main thread. */
    void askText(String title, String hint, TextResult callback);

    /** Asks for a runtime permission and reports the answer on the main thread. */
    void requestPermission(String permission, PermissionResult callback);
}
