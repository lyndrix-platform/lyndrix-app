package de.famfeser.lyndrix.g0.assist;

import de.famfeser.lyndrix.g0.assist.KeyguardAssessment.Outcome;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * G0-4 a to f, as the design's table defines them ("Android assistant role", pass and fail columns). Each sub-item has
 * its own verdict; all of a, b, c passing selects the target variant, any failure of a, b or c selects the fallback
 * variant B. d, e and f do not select a variant: d is "confirm" (a difference is recorded and the stub is kept), e
 * fails on a wrong or empty screen, f fails when the WebView would start (it blocks I7).
 *
 * <p>Listing in the system's assistant list cannot be read by an app, so "listed" is a <b>declared</b> fact (the
 * tester looked at the list); the harness measures what it can around it: the state of the components after the
 * call, that no reinstall and no reboot happened in between, and whether the app holds the role. Every threshold
 * here (at least {@value #MIN_AFTER_SECONDS} s before the state after a disable counts) is a harness rule.</p>
 *
 * <p>The overall verdict is the worst sub-verdict (fail, then changed, then not run, then pass); the reasons say which
 * sub-item each reason belongs to.</p>
 */
public final class AssistAssessment {

    public static final int MIN_AFTER_SECONDS = 20;

    public final Verdict verdict;
    public final Map<String, Outcome> subs;
    public final String variant;

    private AssistAssessment(Verdict verdict, Map<String, Outcome> subs, String variant) {
        this.verdict = verdict;
        this.subs = subs;
        this.variant = variant;
    }

    public String reasons() {
        StringBuilder sb = new StringBuilder(variant);
        for (Map.Entry<String, Outcome> e : subs.entrySet()) {
            sb.append("; ").append(e.getValue().reason).append(" [").append(e.getValue().verdict.label()).append("]");
        }
        return sb.toString();
    }

    private static Outcome o(Verdict v, String r) {
        return new Outcome(v, r);
    }

    public static AssistAssessment evaluate(Map<String, String> m) {
        Map<String, Outcome> subs = new LinkedHashMap<>();
        subs.put("a", a(m));
        subs.put("b", b(m));
        subs.put("c", c(m));
        subs.put("d", d(m));
        subs.put("e", e(m));
        subs.put("f", f(m));
        boolean anyFail = false;
        boolean anyChanged = false;
        boolean anyOpen = false;
        for (Outcome x : subs.values()) {
            anyFail |= x.verdict == Verdict.FAIL;
            anyChanged |= x.verdict == Verdict.CHANGED;
            anyOpen |= x.verdict == Verdict.NOT_RUN;
        }
        Verdict v = anyFail ? Verdict.FAIL : anyChanged ? Verdict.CHANGED : anyOpen ? Verdict.NOT_RUN : Verdict.PASS;
        return new AssistAssessment(v, subs, variantLine(subs));
    }

    private static String variantLine(Map<String, Outcome> s) {
        Verdict a = s.get("a").verdict;
        Verdict b = s.get("b").verdict;
        Verdict c = s.get("c").verdict;
        if (a == Verdict.FAIL || b == Verdict.FAIL || c == Verdict.FAIL) {
            return "variant: fallback B selected (a, b or c failed; design: the components ship enabled, hint with a deep link only)";
        }
        if (a == Verdict.PASS && b == Verdict.PASS && c == Verdict.PASS) {
            return "variant: target A selectable (a, b and c passed)";
        }
        return "variant: undecided (a, b and c are not all passed yet)";
    }

    private static boolean yes(Map<String, String> m, String k) {
        return "yes".equals(m.get(k));
    }

    private static boolean t(Map<String, String> m, String k) {
        return "true".equals(m.get(k));
    }

    /** The baseline that a, b and d depend on: everything off, and not listed. */
    private static Outcome baselineProblem(Map<String, String> m, String who) {
        if (m.get("measured.base.recorded") == null || m.get("declared.base.listed") == null) {
            return o(Verdict.NOT_RUN, who + " needs the baseline: record it with everything off and declare whether the app is listed");
        }
        if (!t(m, "measured.base.all_components_off")) {
            return o(Verdict.NOT_RUN, who + ": the components were not all off at the baseline; restore and record it again");
        }
        if (yes(m, "declared.base.listed")) {
            return o(Verdict.CHANGED, who + ": the app was listed while every component was disabled in the manifest, so the "
                    + "opt-in the design relies on does not hold on this phone (or the tester's list was another one)");
        }
        return null;
    }

    private static Outcome a(Map<String, String> m) {
        Outcome base = baselineProblem(m, "a");
        if (base != null) {
            return base;
        }
        if (m.get("measured.a.enable_readback_ok") == null) {
            return o(Verdict.NOT_RUN, "a: enable the components (button A) and look at the list");
        }
        if (!t(m, "measured.a.enable_readback_ok")) {
            return o(Verdict.FAIL, "a: setComponentEnabledSetting did not take effect (the components did not read back as enabled)");
        }
        if (!t(m, "measured.a.no_reinstall_no_reboot")) {
            return o(Verdict.NOT_RUN, "a: the app was reinstalled or the phone rebooted between the baseline and the check; repeat from the baseline");
        }
        if (m.get("declared.a.listed") == null) {
            return o(Verdict.NOT_RUN, "a: open the assistant settings and declare whether the app is listed");
        }
        return yes(m, "declared.a.listed")
                ? o(Verdict.PASS, "a: not listed at the baseline, listed after setComponentEnabledSetting(ENABLED) without reinstall or reboot")
                : o(Verdict.FAIL, "a: still not listed after the runtime enable (no reinstall or reboot in between)");
    }

    private static Outcome b(Map<String, String> m) {
        Outcome base = baselineProblem(m, "b");
        if (base != null) {
            return base;
        }
        if (!t(m, "measured.a.enable_readback_ok") || !yes(m, "declared.a.listed")) {
            return o(Verdict.NOT_RUN, "b: needs a: the app must have been listed first");
        }
        if (m.get("measured.b.disable_readback_ok") == null) {
            return o(Verdict.NOT_RUN, "b: disable the components (button B, not selected as assistant) and look at the list");
        }
        if (t(m, "measured.b.holding_before")) {
            return o(Verdict.NOT_RUN, "b: the app held the role when it was disabled; that is c, not b");
        }
        if (!t(m, "measured.b.disable_readback_ok")) {
            return o(Verdict.FAIL, "b: the components did not read back as disabled after the call");
        }
        if (!t(m, "measured.b.no_reinstall_no_reboot")) {
            return o(Verdict.NOT_RUN, "b: reinstall or reboot between enable and disable; repeat");
        }
        if (m.get("declared.b.listed") == null) {
            return o(Verdict.NOT_RUN, "b: open the assistant settings and declare whether the app is still listed");
        }
        return yes(m, "declared.b.listed")
                ? o(Verdict.FAIL, "b: the app stays listed after the components were disabled")
                : o(Verdict.PASS, "b: listed before, gone from the list after the disable");
    }

    private static Outcome c(Map<String, String> m) {
        if (m.get("measured.c.holding_before") == null) {
            return o(Verdict.NOT_RUN, "c: not run (select the app as assistant yourself, then use C1)");
        }
        if (!t(m, "measured.c.holding_before")) {
            return o(Verdict.NOT_RUN, "c: the app did not hold the role when the components were disabled; the test needs the app selected as assistant");
        }
        if (!t(m, "measured.c.disable_readback_ok")) {
            return o(Verdict.FAIL, "c: the components did not read back as disabled");
        }
        String delay = m.get("measured.c.after.delay_s");
        long d = -1;
        try {
            d = Long.parseLong(delay);
        } catch (NumberFormatException | NullPointerException ignored) {
            // no check after the disable yet
        }
        if (d < 0) {
            return o(Verdict.NOT_RUN, "c: check the state after the disable (C2)");
        }
        if (d < MIN_AFTER_SECONDS) {
            return o(Verdict.NOT_RUN, "c: the check after the disable was after " + d + " s; harness rule: at least "
                    + MIN_AFTER_SECONDS + " s, check again (C2)");
        }
        if (t(m, "measured.c.after.holding")) {
            return o(Verdict.FAIL, "c: " + d + " s after the disable the app still counts as the selected assistant (role held "
                    + m.get("measured.c.after.role_held") + ", active service " + m.get("measured.c.after.active_service")
                    + ", selection " + m.get("measured.c.after.assistant_setting") + "): a stale or broken selection");
        }
        String shows = m.get("declared.c.screen_shows");
        if (shows == null || m.get("declared.c.crash_or_dialog") == null) {
            return o(Verdict.NOT_RUN, "c: declare what the assistant settings show now and whether anything crashed (C3)");
        }
        if (yes(m, "declared.c.crash_or_dialog")) {
            return o(Verdict.FAIL, "c: the tester saw a crash, an error dialog or a not-responding message");
        }
        switch (shows) {
            case "default_assistant":
                return o(Verdict.PASS, "c: after the disable the system fell back to its own or the previous assistant; "
                        + "no stale selection " + d + " s later, no crash");
            case "none":
                return o(Verdict.CHANGED, "c: no stale selection and no crash, but the assistant setting shows none instead of a default (design: falls back to its default)");
            default:
                return o(Verdict.FAIL, "c: the assistant settings still show the app or an error (" + shows + ")");
        }
    }

    private static Outcome d(Map<String, String> m) {
        Outcome base = baselineProblem(m, "d");
        if (base != null) {
            return base;
        }
        if (!t(m, "measured.a.enable_readback_ok") || m.get("declared.a.listed") == null) {
            return o(Verdict.NOT_RUN, "d: needs a (the full set, with the recognition service, must have been tried)");
        }
        if (!yes(m, "declared.a.listed")) {
            return o(Verdict.NOT_RUN, "d: with the full set the app was not listed (a failed), so the comparison says nothing");
        }
        if (m.get("measured.d.enable_readback_ok") == null || m.get("declared.d.listed") == null) {
            return o(Verdict.NOT_RUN, "d: enable only the variant without recognitionService (button D) and declare whether it is listed");
        }
        if (!t(m, "measured.d.enable_readback_ok")) {
            return o(Verdict.NOT_RUN, "d: the components of the variant did not read back as enabled");
        }
        return yes(m, "declared.d.listed")
                ? o(Verdict.CHANGED, "d: listed without recognitionService in the voice-interaction XML: the platform does not need it here; "
                        + "record the difference and keep the stub (design)")
                : o(Verdict.PASS, "d: not listed without recognitionService, listed with it (a)");
    }

    private static Outcome e(Map<String, String> m) {
        String e1 = m.get("declared.e1.screen");
        String e2 = m.get("declared.e2.screen");
        if (m.get("measured.e1.resolves") == null) {
            return o(Verdict.NOT_RUN, "e: open the settings with intent 1 (ACTION_VOICE_INPUT_SETTINGS) and declare what it showed");
        }
        if (!t(m, "measured.e1.resolves")) {
            if (m.get("measured.e2.resolves") == null) {
                return o(Verdict.NOT_RUN, "e: intent 1 has no target on this phone; try intent 2 (ACTION_MANAGE_DEFAULT_APPS_SETTINGS)");
            }
            if (!t(m, "measured.e2.resolves") || e2 == null) {
                return e2 == null && t(m, "measured.e2.resolves")
                        ? o(Verdict.NOT_RUN, "e: declare what intent 2 showed")
                        : o(Verdict.FAIL, "e: neither intent has a target on this phone");
            }
            if ("assistant_screen".equals(e2) || "default_apps_overview".equals(e2)) {
                return o(Verdict.CHANGED, "e: intent 1 has no target here; the fallback (intent 2) shows " + e2
                        + ", which is what the design provides the fallback for");
            }
            return o(Verdict.FAIL, "e: intent 1 has no target and the fallback shows " + e2);
        }
        if (e1 == null) {
            return o(Verdict.NOT_RUN, "e: declare what intent 1 showed");
        }
        switch (e1) {
            case "assistant_screen":
                return o(Verdict.PASS, "e: ACTION_VOICE_INPUT_SETTINGS opens the digital-assistant screen");
            case "default_apps_overview":
                return o(Verdict.CHANGED, "e: ACTION_VOICE_INPUT_SETTINGS opens the list of default apps, not the assistant screen itself"
                        + (e2 == null ? "" : " (intent 2: " + e2 + ")"));
            default:
                return o(Verdict.FAIL, "e: ACTION_VOICE_INPUT_SETTINGS opens a wrong or empty screen (" + e1 + ")"
                        + (e2 == null ? "" : " (intent 2: " + e2 + ")"));
        }
    }

    private static Outcome f(Map<String, String> m) {
        Outcome k = KeyguardAssessment.evaluate(m, "f", KeyguardAssessment.OFF);
        return o(k.verdict, "f: " + k.reason);
    }

    /** Helper for the item: the keys a sub-item verdict is stored under in the report. */
    public static List<String> subIds() {
        List<String> l = new ArrayList<>();
        for (String s : new String[] {"a", "b", "c", "d", "e", "f"}) {
            l.add(s);
        }
        return l;
    }
}
