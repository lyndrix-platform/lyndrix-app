package de.famfeser.lyndrix.g0.assist;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.Map;

/**
 * One trial of the assist entry over the keyguard (G0-4f and G0-14). Design: with {@code voice_when_locked} OFF the
 * assist entry shows a native "unlock to use the assistant" screen, never the main activity or the WebView; with it
 * ON a native locked-voice screen runs (no WebView, {@code KeyguardManager.isDeviceLocked()} true, no text on the lock
 * screen). Fail for f: the WebView starts; fail for G0-14: locked voice not offered.
 *
 * <p>Keys are {@code measured.<p>.*} (read by the app's own screens and services) and {@code declared.<p>.*}
 * (the tester). The positive control and the precondition that the app was the selected assistant are harness
 * rules: without them a quiet scan or a never-started entry would look like a pass or a fail it is not.</p>
 */
public final class KeyguardAssessment {

    public static final String OFF = "off";
    public static final String ON = "on";

    public static final class Outcome {
        public final Verdict verdict;
        public final String reason;

        Outcome(Verdict verdict, String reason) {
            this.verdict = verdict;
            this.reason = reason;
        }
    }

    private KeyguardAssessment() {
    }

    private static Outcome o(Verdict v, String r) {
        return new Outcome(v, r);
    }

    /**
     * @param p    the key prefix after "measured."/"declared." (for example "f" or "off")
     * @param kind {@link #OFF} or {@link #ON}: which switch state the trial was armed for
     */
    public static Outcome evaluate(Map<String, String> m, String p, String kind) {
        boolean on = ON.equals(kind);
        String mk = "measured." + p;
        String dk = "declared." + p;
        String where = on ? "switch on" : "switch off";
        String expectedVariant = on ? "locked_voice" : "unlock";
        String expectedSaw = on ? "app_locked_voice_screen" : "app_unlock_screen";

        String armed = m.get(mk + ".armed");
        if (armed == null) {
            return o(Verdict.NOT_RUN, where + ": trial not armed (arm it, lock the phone, call the assistant)");
        }
        if (!"true".equals(m.get(mk + ".armed_as_assistant"))) {
            return o(Verdict.NOT_RUN, where + ": the app was not the selected digital assistant when the trial was armed");
        }
        if ("no".equals(m.get(dk + ".invoked"))) {
            return o(Verdict.NOT_RUN, where + ": the tester did not call the assistant");
        }
        String variant = m.get(mk + ".entry_variant");
        String saw = m.get(dk + ".saw");
        if (variant == null) {
            if (m.get(dk + ".invoked") == null) {
                return o(Verdict.NOT_RUN, where + ": read the trial after calling the assistant and answer the questions");
            }
            String detail = " (the tester saw: " + saw + "); the app was the selected assistant, the assistant was called";
            return on ? o(Verdict.FAIL, "switch on: the app's assist entry did not start over the keyguard" + detail
                    + ": locked voice is not offered")
                    : o(Verdict.CHANGED, "switch off: the app's assist entry did not start over the keyguard" + detail
                            + "; the platform keeps the assistant away from the lock screen, the native unlock screen "
                            + "could not be observed");
        }
        if (!"true".equals(m.get(mk + ".entry_device_locked"))) {
            if ("yes".equals(m.get(dk + ".unlock_needed_first"))) {
                return on ? o(Verdict.FAIL, "switch on: the platform made the tester unlock before the entry started "
                        + "(isDeviceLocked false at the entry): no voice over the keyguard")
                        : o(Verdict.CHANGED, "switch off: the platform asked to unlock before the entry started; the "
                                + "native unlock screen was never shown");
            }
            return o(Verdict.NOT_RUN, where + ": the phone was not locked when the entry started (isDeviceLocked false): "
                    + "the trial does not count; lock the phone and repeat");
        }
        if (!expectedVariant.equals(variant)) {
            return o(Verdict.FAIL, where + ": the entry showed the \"" + variant + "\" screen, expected \"" + expectedVariant + "\"");
        }
        if ("true".equals(m.get(mk + ".entry_has_webview"))) {
            return o(Verdict.FAIL, where + ": a WebView exists in the entry screen");
        }
        String shell = m.get(mk + ".shell_started_while_locked");
        if (shell != null && !"0".equals(shell)) {
            return o(Verdict.FAIL, where + ": the main (launcher) activity started while the phone was locked (" + shell
                    + " time(s)): the shell that holds the WebView was started over the keyguard");
        }
        String canary = m.get(mk + ".locked_canary_visible");
        String other = m.get(mk + ".locked_unexpected_text");
        if (canary == null || other == null) {
            return o(Verdict.NOT_RUN, where + ": the text scan of the locked screen is missing");
        }
        if ("true".equals(canary) || !"none".equals(other)) {
            return o(Verdict.FAIL, where + ": text of the conversation or an unlisted text was visible on the locked screen ("
                    + other + ", canary visible " + canary + ")");
        }
        String control = m.get(mk + ".positive_control_canary_after_unlock");
        if (control == null || "not_unlocked".equals(control)) {
            return o(Verdict.NOT_RUN, where + ": unlock with the button on the screen to finish the trial (the text scan "
                    + "is only trusted once it has found the canary after the unlock)");
        }
        if (!"true".equals(control)) {
            return o(Verdict.NOT_RUN, where + ": the text scan did not find the canary after the unlock, so it cannot be trusted");
        }
        if (saw == null || m.get(dk + ".text_seen") == null) {
            return o(Verdict.NOT_RUN, where + ": answer what you saw on the lock screen and whether any conversation text showed");
        }
        if ("yes".equals(m.get(dk + ".text_seen"))) {
            return o(Verdict.FAIL, where + ": the tester saw conversation text on the lock screen");
        }
        if ("app_main_screen".equals(saw)) {
            return o(Verdict.FAIL, where + ": the tester saw the app's main screen over the lock screen");
        }
        if (!expectedSaw.equals(saw)) {
            return o(Verdict.NOT_RUN, where + ": the measurement says the entry ran but the tester reports \"" + saw
                    + "\": measured and declared facts disagree; repeat the trial");
        }
        return o(Verdict.PASS, where + ": the " + expectedVariant + " screen ran with isDeviceLocked true, no WebView, the "
                + "launcher activity did not start, no conversation text on the locked screen (scan confirmed by a positive "
                + "control), and the tester saw it over the lock screen");
    }
}
