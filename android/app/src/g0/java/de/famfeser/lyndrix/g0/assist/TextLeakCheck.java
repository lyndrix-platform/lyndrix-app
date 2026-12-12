package de.famfeser.lyndrix.g0.assist;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * The "no text on the lock screen" check of the harness's own screens: given every text a screen shows (the app
 * collects them from its view tree), is the canary (a random string standing for the transcript or the answer)
 * visible, and is any text shown that is not on the list of fixed interface labels. It is tested against a positive
 * control: after the unlock the same scan must find the canary, otherwise the scan is not trusted.
 */
public final class TextLeakCheck {

    public final boolean canaryVisible;
    public final List<String> unexpected;

    private TextLeakCheck(boolean canaryVisible, List<String> unexpected) {
        this.canaryVisible = canaryVisible;
        this.unexpected = unexpected;
    }

    public static TextLeakCheck scan(Collection<String> visibleTexts, String canary, Set<String> allowedLabels) {
        boolean seen = false;
        List<String> other = new ArrayList<>();
        for (String t : visibleTexts) {
            if (t == null || t.trim().isEmpty()) {
                continue;
            }
            if (canary != null && !canary.isEmpty() && t.contains(canary)) {
                seen = true;
            } else if (!allowedLabels.contains(t.trim())) {
                other.add(t.trim());
            }
        }
        return new TextLeakCheck(seen, other);
    }

    /** What goes into the report: only the number of foreign texts, never the texts themselves. */
    public String unexpectedSummary() {
        return unexpected.isEmpty() ? "none" : unexpected.size() + " text(s) not on the label list";
    }
}
