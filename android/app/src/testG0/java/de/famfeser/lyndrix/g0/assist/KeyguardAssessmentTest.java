package de.famfeser.lyndrix.g0.assist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.assist.KeyguardAssessment.Outcome;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class KeyguardAssessmentTest {

    /** A good trial for the switch state {@code kind} under the prefix "p". */
    static Map<String, String> good(String kind) {
        boolean on = KeyguardAssessment.ON.equals(kind);
        Map<String, String> m = new HashMap<>();
        m.put("measured.p.armed", "true");
        m.put("measured.p.armed_as_assistant", "true");
        m.put("measured.p.entry_variant", on ? "locked_voice" : "unlock");
        m.put("measured.p.entry_device_locked", "true");
        m.put("measured.p.entry_has_webview", "false");
        m.put("measured.p.shell_started_while_locked", "0");
        m.put("measured.p.locked_canary_visible", "false");
        m.put("measured.p.locked_unexpected_text", "none");
        m.put("measured.p.positive_control_canary_after_unlock", "true");
        m.put("declared.p.invoked", "yes");
        m.put("declared.p.saw", on ? "app_locked_voice_screen" : "app_unlock_screen");
        m.put("declared.p.text_seen", "no");
        return m;
    }

    private static void check(Verdict v, Map<String, String> m, String kind, String part) {
        Outcome o = KeyguardAssessment.evaluate(m, "p", kind);
        assertEquals(o.reason, v, o.verdict);
        assertTrue(o.reason, o.reason.contains(part));
    }

    @Test
    public void goodTrialsPassForBothSwitchStates() {
        check(Verdict.PASS, good("off"), "off", "unlock screen ran with isDeviceLocked true");
        check(Verdict.PASS, good("on"), "on", "locked_voice screen ran with isDeviceLocked true");
    }

    @Test
    public void aTrialThatWasNotArmedOrNotAsAssistantIsNotRun() {
        check(Verdict.NOT_RUN, new HashMap<>(), "off", "not armed");
        Map<String, String> m = good("off");
        m.put("measured.p.armed_as_assistant", "false");
        check(Verdict.NOT_RUN, m, "off", "not the selected digital assistant");
    }

    @Test
    public void ifTheTesterDidNotCallTheAssistantNothingIsConcluded() {
        Map<String, String> m = good("on");
        m.put("declared.p.invoked", "no");
        m.remove("measured.p.entry_variant");
        check(Verdict.NOT_RUN, m, "on", "did not call the assistant");
    }

    @Test
    public void noEntryAfterTheCallFailsOnAndChangesOff() {
        Map<String, String> m = good("on");
        m.remove("measured.p.entry_variant");
        m.put("declared.p.saw", "nothing");
        check(Verdict.FAIL, m, "on", "locked voice is not offered");
        m = good("off");
        m.remove("measured.p.entry_variant");
        m.put("declared.p.saw", "lock_screen_only");
        check(Verdict.CHANGED, m, "off", "could not be observed");
    }

    @Test
    public void anUnlockedPhoneDoesNotCountUnlessThePlatformForcedTheUnlock() {
        Map<String, String> m = good("off");
        m.put("measured.p.entry_device_locked", "false");
        check(Verdict.NOT_RUN, m, "off", "trial does not count");
        m.put("declared.p.unlock_needed_first", "yes");
        check(Verdict.CHANGED, m, "off", "asked to unlock before the entry started");
        m = good("on");
        m.put("measured.p.entry_device_locked", "false");
        m.put("declared.p.unlock_needed_first", "yes");
        check(Verdict.FAIL, m, "on", "no voice over the keyguard");
    }

    @Test
    public void theWrongScreenForTheSwitchStateFails() {
        Map<String, String> m = good("off");
        m.put("measured.p.entry_variant", "locked_voice");
        check(Verdict.FAIL, m, "off", "expected \"unlock\"");
        m = good("on");
        m.put("measured.p.entry_variant", "unlock");
        check(Verdict.FAIL, m, "on", "expected \"locked_voice\"");
    }

    @Test
    public void aWebViewOrTheLauncherActivityOverTheKeyguardFails() {
        Map<String, String> m = good("off");
        m.put("measured.p.entry_has_webview", "true");
        check(Verdict.FAIL, m, "off", "WebView");
        m = good("off");
        m.put("measured.p.shell_started_while_locked", "1");
        check(Verdict.FAIL, m, "off", "launcher) activity started while the phone was locked");
    }

    @Test
    public void conversationTextOnTheLockedScreenFails() {
        Map<String, String> m = good("on");
        m.put("measured.p.locked_canary_visible", "true");
        check(Verdict.FAIL, m, "on", "visible on the locked screen");
        m = good("on");
        m.put("measured.p.locked_unexpected_text", "1 text(s) not on the label list");
        check(Verdict.FAIL, m, "on", "unlisted text");
        m = good("on");
        m.put("declared.p.text_seen", "yes");
        check(Verdict.FAIL, m, "on", "saw conversation text");
    }

    @Test
    public void aMissingTextScanIsOpen() {
        Map<String, String> m = good("on");
        m.remove("measured.p.locked_canary_visible");
        check(Verdict.NOT_RUN, m, "on", "scan of the locked screen is missing");
    }

    @Test
    public void theScanIsOnlyTrustedAfterThePositiveControl() {
        Map<String, String> m = good("on");
        m.remove("measured.p.positive_control_canary_after_unlock");
        check(Verdict.NOT_RUN, m, "on", "unlock with the button");
        m.put("measured.p.positive_control_canary_after_unlock", "not_unlocked");
        check(Verdict.NOT_RUN, m, "on", "unlock with the button");
        m.put("measured.p.positive_control_canary_after_unlock", "false");
        check(Verdict.NOT_RUN, m, "on", "cannot be trusted");
    }

    @Test
    public void whatTheTesterSawMustMatchWhatWasMeasured() {
        Map<String, String> m = good("on");
        m.remove("declared.p.saw");
        check(Verdict.NOT_RUN, m, "on", "answer what you saw");
        m = good("on");
        m.put("declared.p.saw", "other_assistant");
        check(Verdict.NOT_RUN, m, "on", "disagree");
        m.put("declared.p.saw", "app_main_screen");
        check(Verdict.FAIL, m, "on", "main screen over the lock screen");
    }
}
