package de.famfeser.lyndrix.g0.assist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class AssistAssessmentTest {

    private static Map<String, String> good() {
        Map<String, String> m = new HashMap<>();
        m.put("measured.base.recorded", "true");
        m.put("measured.base.all_components_off", "true");
        m.put("declared.base.listed", "no");
        m.put("measured.a.enable_readback_ok", "true");
        m.put("measured.a.no_reinstall_no_reboot", "true");
        m.put("declared.a.listed", "yes");
        m.put("measured.b.holding_before", "false");
        m.put("measured.b.disable_readback_ok", "true");
        m.put("measured.b.no_reinstall_no_reboot", "true");
        m.put("declared.b.listed", "no");
        m.put("measured.c.holding_before", "true");
        m.put("measured.c.disable_readback_ok", "true");
        m.put("measured.c.after.delay_s", "45");
        m.put("measured.c.after.holding", "false");
        m.put("declared.c.screen_shows", "default_assistant");
        m.put("declared.c.crash_or_dialog", "no");
        m.put("measured.d.enable_readback_ok", "true");
        m.put("declared.d.listed", "no");
        m.put("measured.e1.resolves", "true");
        m.put("declared.e1.screen", "assistant_screen");
        for (Map.Entry<String, String> e : KeyguardAssessmentTest.good("off").entrySet()) {
            m.put(e.getKey().replace(".p.", ".f."), e.getValue());
        }
        return m;
    }

    private static void sub(Map<String, String> m, String id, Verdict v, String part) {
        AssistAssessment a = AssistAssessment.evaluate(m);
        assertEquals(a.reasons(), v, a.subs.get(id).verdict);
        assertTrue(a.reasons(), a.subs.get(id).reason.contains(part));
    }

    @Test
    public void everythingGoodPassesAndSelectsTheTargetVariant() {
        AssistAssessment a = AssistAssessment.evaluate(good());
        assertEquals(a.reasons(), Verdict.PASS, a.verdict);
        assertTrue(a.variant, a.variant.contains("target A selectable"));
    }

    @Test
    public void nothingDoneIsNotRunAndUndecided() {
        AssistAssessment a = AssistAssessment.evaluate(new HashMap<>());
        assertEquals(Verdict.NOT_RUN, a.verdict);
        assertTrue(a.variant, a.variant.contains("undecided"));
    }

    // --- a ---------------------------------------------------------------------------------------------

    @Test
    public void aNotListedAfterEnableFailsAndSelectsTheFallback() {
        Map<String, String> m = good();
        m.put("declared.a.listed", "no");
        sub(m, "a", Verdict.FAIL, "still not listed");
        assertTrue(AssistAssessment.evaluate(m).variant.contains("fallback B"));
        assertEquals(Verdict.FAIL, AssistAssessment.evaluate(m).verdict);
    }

    @Test
    public void aNeedsABaselineThatIsOffAndNotListed() {
        Map<String, String> m = good();
        m.remove("measured.base.recorded");
        sub(m, "a", Verdict.NOT_RUN, "needs the baseline");
        m = good();
        m.put("measured.base.all_components_off", "false");
        sub(m, "a", Verdict.NOT_RUN, "not all off");
    }

    @Test
    public void listedWhileDisabledIsChangedBecauseTheOptInDoesNotHold() {
        Map<String, String> m = good();
        m.put("declared.base.listed", "yes");
        sub(m, "a", Verdict.CHANGED, "listed while every component was disabled");
        sub(m, "b", Verdict.CHANGED, "listed while every component was disabled");
    }

    @Test
    public void aWithAReinstallOrRebootDoesNotCount() {
        Map<String, String> m = good();
        m.put("measured.a.no_reinstall_no_reboot", "false");
        sub(m, "a", Verdict.NOT_RUN, "reinstalled or the phone rebooted");
    }

    @Test
    public void aEnableThatDidNotTakeEffectFails() {
        Map<String, String> m = good();
        m.put("measured.a.enable_readback_ok", "false");
        sub(m, "a", Verdict.FAIL, "did not take effect");
    }

    @Test
    public void aWithoutTheDeclarationIsOpen() {
        Map<String, String> m = good();
        m.remove("declared.a.listed");
        sub(m, "a", Verdict.NOT_RUN, "declare whether the app is listed");
    }

    // --- b ---------------------------------------------------------------------------------------------

    @Test
    public void bStillListedAfterDisableFails() {
        Map<String, String> m = good();
        m.put("declared.b.listed", "yes");
        sub(m, "b", Verdict.FAIL, "stays listed");
    }

    @Test
    public void bNeedsAToHavePassedAndMustNotHoldTheRole() {
        Map<String, String> m = good();
        m.put("declared.a.listed", "no");
        sub(m, "b", Verdict.NOT_RUN, "needs a");
        m = good();
        m.put("measured.b.holding_before", "true");
        sub(m, "b", Verdict.NOT_RUN, "that is c");
    }

    @Test
    public void bDisableThatDidNotReadBackFails() {
        Map<String, String> m = good();
        m.put("measured.b.disable_readback_ok", "false");
        sub(m, "b", Verdict.FAIL, "did not read back as disabled");
    }

    // --- c ---------------------------------------------------------------------------------------------

    @Test
    public void cNeedsTheRoleHeldAndACheckAfterTheDelay() {
        Map<String, String> m = good();
        m.put("measured.c.holding_before", "false");
        sub(m, "c", Verdict.NOT_RUN, "did not hold the role");
        m = good();
        m.put("measured.c.after.delay_s", "19");
        sub(m, "c", Verdict.NOT_RUN, "at least 20 s");
        m.put("measured.c.after.delay_s", "20");
        sub(m, "c", Verdict.PASS, "no stale selection");
        m.remove("measured.c.after.delay_s");
        sub(m, "c", Verdict.NOT_RUN, "check the state after the disable");
    }

    @Test
    public void cStaleSelectionFails() {
        Map<String, String> m = good();
        m.put("measured.c.after.holding", "true");
        sub(m, "c", Verdict.FAIL, "stale or broken selection");
        assertTrue(AssistAssessment.evaluate(m).variant.contains("fallback B"));
    }

    @Test
    public void cCrashOrStillShowingTheAppFails() {
        Map<String, String> m = good();
        m.put("declared.c.crash_or_dialog", "yes");
        sub(m, "c", Verdict.FAIL, "crash");
        m = good();
        m.put("declared.c.screen_shows", "still_ours");
        sub(m, "c", Verdict.FAIL, "still show the app");
    }

    @Test
    public void cFallingBackToNoneIsChanged() {
        Map<String, String> m = good();
        m.put("declared.c.screen_shows", "none");
        sub(m, "c", Verdict.CHANGED, "shows none");
    }

    @Test
    public void cDisableThatDidNotReadBackFails() {
        Map<String, String> m = good();
        m.put("measured.c.disable_readback_ok", "false");
        sub(m, "c", Verdict.FAIL, "did not read back");
    }

    // --- d ---------------------------------------------------------------------------------------------

    @Test
    public void dListedWithoutRecognitionServiceIsChangedNotFail() {
        Map<String, String> m = good();
        m.put("declared.d.listed", "yes");
        sub(m, "d", Verdict.CHANGED, "keep the stub");
        assertEquals(Verdict.CHANGED, AssistAssessment.evaluate(m).verdict);
        assertTrue(AssistAssessment.evaluate(m).variant.contains("target A selectable"));
    }

    @Test
    public void dMeansNothingWhenTheFullSetWasNotListed() {
        Map<String, String> m = good();
        m.put("declared.a.listed", "no");
        sub(m, "d", Verdict.NOT_RUN, "a failed");
    }

    @Test
    public void dNeedsItsOwnRunAndDeclaration() {
        Map<String, String> m = good();
        m.remove("declared.d.listed");
        sub(m, "d", Verdict.NOT_RUN, "button D");
    }

    // --- e ---------------------------------------------------------------------------------------------

    @Test
    public void eWrongOrEmptyScreenFails() {
        Map<String, String> m = good();
        m.put("declared.e1.screen", "empty_screen");
        sub(m, "e", Verdict.FAIL, "wrong or empty screen");
        m.put("declared.e1.screen", "other_screen");
        sub(m, "e", Verdict.FAIL, "wrong or empty screen");
    }

    @Test
    public void eDefaultAppsOverviewIsChanged() {
        Map<String, String> m = good();
        m.put("declared.e1.screen", "default_apps_overview");
        sub(m, "e", Verdict.CHANGED, "list of default apps");
    }

    @Test
    public void eFirstIntentWithoutTargetUsesTheFallback() {
        Map<String, String> m = good();
        m.put("measured.e1.resolves", "false");
        m.remove("declared.e1.screen");
        sub(m, "e", Verdict.NOT_RUN, "try intent 2");
        m.put("measured.e2.resolves", "true");
        sub(m, "e", Verdict.NOT_RUN, "declare what intent 2 showed");
        m.put("declared.e2.screen", "default_apps_overview");
        sub(m, "e", Verdict.CHANGED, "fallback");
        m.put("declared.e2.screen", "other_screen");
        sub(m, "e", Verdict.FAIL, "fallback shows");
        m.put("measured.e2.resolves", "false");
        sub(m, "e", Verdict.FAIL, "neither intent");
    }

    @Test
    public void eNeedsADeclaration() {
        Map<String, String> m = good();
        m.remove("declared.e1.screen");
        sub(m, "e", Verdict.NOT_RUN, "declare what intent 1 showed");
        m.remove("measured.e1.resolves");
        sub(m, "e", Verdict.NOT_RUN, "open the settings");
    }

    // --- f ---------------------------------------------------------------------------------------------

    @Test
    public void fFollowsTheKeyguardTrialWithTheSwitchOff() {
        Map<String, String> m = good();
        m.put("measured.f.entry_has_webview", "true");
        sub(m, "f", Verdict.FAIL, "WebView");
        assertEquals(Verdict.FAIL, AssistAssessment.evaluate(m).verdict);
        assertTrue(AssistAssessment.evaluate(m).variant.contains("target A selectable"));
    }

    @Test
    public void aFailBeatsAChangeAndAChangeBeatsAnOpenItem() {
        Map<String, String> m = good();
        m.put("declared.d.listed", "yes");
        m.put("declared.e1.screen", "empty_screen");
        assertEquals(Verdict.FAIL, AssistAssessment.evaluate(m).verdict);
        m = good();
        m.put("declared.d.listed", "yes");
        m.remove("declared.e1.screen");
        assertEquals(Verdict.CHANGED, AssistAssessment.evaluate(m).verdict);
    }
}
