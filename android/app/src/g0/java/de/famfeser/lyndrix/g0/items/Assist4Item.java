package de.famfeser.lyndrix.g0.items;

import android.content.ComponentName;
import android.content.Context;
import de.famfeser.lyndrix.g0.assist.AssistAssessment;
import de.famfeser.lyndrix.g0.assist.AssistComponents;
import de.famfeser.lyndrix.g0.assist.AssistPrefs;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * G0-4 a to f: assistant listing with components that are disabled in the manifest and enabled at run time (design 11.3).
 * The app never asks for the role and never selects itself: the system's settings screen is opened and the tester
 * decides. Everything the item enables can be switched off again with the restore button.
 */
final class Assist4Item extends G0Item {

    Assist4Item() {
        super("G0-4", "Assistant role listing (a to f)");
    }

    @Override
    public String description() {
        return "Design (device bridge 11.3): the app must appear in Android's list of digital assistants only while a plugin "
                + "uses the feature. The voice-interaction service, its session service, a recognition-service stub and the "
                + "ASSIST activity ship disabled and are enabled with setComponentEnabledSetting at run time.\n"
                + "a: listed after the runtime enable, without reinstall or reboot. b: gone from the list after the disable. "
                + "c: disabling while the app holds the role: the system falls back cleanly to its default (no stuck state, no "
                + "crash). d: listing fails without recognitionService and works with it. e: the settings intent opens the "
                + "digital-assistant screen. f: what shows over the keyguard: the native unlock screen, no WebView.\n"
                + "All of a, b, c passing selects the target variant, any failure of a, b or c selects fallback variant B.\n\n"
                + "THIS ITEM CAN CHANGE YOUR DIGITAL ASSISTANT SETTING. It never selects itself and never opens a role dialog: "
                + "you choose in the system's own screen, and the RESTORE button (R) switches every component off again. Note "
                + "your current assistant first (the app also records it on the phone and shows it on the restore button). "
                + "Harness rules (the design gives no numbers): the state after a disable counts only 20 s later; whether the "
                + "app is \"listed\" is what you see in the list (an app cannot read that list).";
    }

    @Override
    public String steps() {
        return "Before: note which assistant is selected now (Settings, Apps, Default apps, Digital assistant app). "
                + "Do not run G0-12 while the components are on (a second speech recognizer would show up there).\n\n"
                + "1. \"1. Baseline\": everything off. Then \"S1. Open settings (intent 1)\", look at the list of digital assistants, "
                + "come back, \"S3. Declare: is Lyndrix G0 listed?\" (must be No).\n"
                + "2. a: \"A. Enable the components\". Do NOT reinstall or reboot. \"S1\" again, look, \"S3\" (must be Yes). "
                + "For this step only look; do not select anything yet.\n"
                + "3. e: \"S1\" shows intent 1; \"S2\" intent 2 (the fallback). After each, \"S4. Declare what the screen showed\".\n"
                + "4. b: \"B. Disable the components\" (the app must NOT be selected as assistant now). \"S1\", look, \"S3\" "
                + "(must be No).\n"
                + "5. d: \"D. Enable only the variant without recognitionService\". \"S1\", look, \"S3\". Then \"B\" again.\n"
                + "6. c (needs your decision): \"A\" again; in \"S1\" choose Lyndrix G0 as digital assistant yourself. Then "
                + "\"C1. Disable while selected\", wait 20 seconds or more, \"C2. Check the state\", open \"S1\" to see what the "
                + "phone shows now, \"C3. Declare\".\n"
                + "7. f: \"A\", select Lyndrix G0 as assistant, \"F1. Arm\" (switch off), lock the phone, call the assistant, "
                + "look at the lock screen, tap Unlock on the app's screen, \"F2. Read\" and answer the questions.\n"
                + "8. ALWAYS at the end: \"R. RESTORE\", then choose your own assistant again in the system screen (the button "
                + "shows where). \"S0. Show state\" must say the app is not selected and all components are off.";
    }

    @Override
    public String limits() {
        return "A pass does not prove that the listing works on other phones or builds (the design asks for one more vendor "
                + "build if available), that the platform lists the app on every Android release, or that the role can be "
                + "held across reboots and updates. \"Listed\" and the screens are declared by the tester; the measured part "
                + "is the component state, that no reinstall or reboot happened in between, and the role and active-service "
                + "state. The app is not run as the product: the recognition service recognises nothing and the entry is a "
                + "native test screen. Which assistant the phone falls back to in c is what the phone shows, not a guarantee "
                + "for other settings. f measures the harness's own screens (a WebView stand-in does not exist in this build); "
                + "it shows what the platform starts, not what the product's code would do.";
    }

    @Override
    public List<TestAction> actions() {
        return Arrays.asList(
                action("S0. Show state (components, role, selected assistant)", this::show),
                action("1. Baseline: everything off, record the state", this::baseline),
                action("S1. Open settings with intent 1 (voice input settings)", h -> AssistActions.openSettings(h, 1)),
                action("S2. Open settings with intent 2 (default apps, the fallback)", h -> AssistActions.openSettings(h, 2)),
                action("S3. Declare: is Lyndrix G0 listed as digital assistant?", this::declareListed),
                action("S4. Declare what the last settings screen showed", h -> {
                    AssistActions.declareScreen(h);
                }),
                action("A. Enable the components (service, session, recognition stub, ASSIST activity)", this::enableFull),
                action("B. Disable the components (not selected as assistant)", this::disable),
                action("C1. Disable while Lyndrix G0 is the selected assistant", this::disableWhileHolding),
                action("C2. Check the state after the disable (20 s or more later)", this::checkAfter),
                action("C3. Declare what the assistant settings show now", this::declareAfter),
                action("D. Enable only the variant without recognitionService", this::enableWithoutRecognition),
                action("F1. Arm the keyguard observation (switch off)", h -> {
                    AssistActions.arm(h, "f", false);
                    evaluate(h);
                }),
                action("F2. Read the keyguard observation", h -> AssistActions.read(h, "f", () -> evaluate(h))),
                action("R. RESTORE: switch every component off", h -> AssistActions.restore(h, () -> evaluate(h))));
    }

    // --- steps ---------------------------------------------------------------------------------------------

    private void show(ItemHost host) {
        Context c = host.activity();
        AssistComponents.SystemState s = AssistComponents.read(c);
        host.put("state.components", AssistComponents.describe(c));
        host.put("state.role_available", s.roleAvailable);
        host.put("state.role_held", s.roleHeld);
        host.put("state.active_voice_interaction_service", String.valueOf(s.activeFull || s.activeNoRecognition));
        host.put("state.assistant_setting", s.assistantSetting);
        host.put("state.app_counts_as_selected_assistant", String.valueOf(s.holding()));
        host.status((s.holding() ? "Lyndrix G0 IS the selected assistant. " : "Lyndrix G0 is not the selected assistant. ")
                + "Components: " + AssistComponents.describe(c) + ". " + AssistActions.restoreHint(c));
    }

    private void baseline(ItemHost host) {
        Context c = host.activity();
        AssistActions.rememberPrevious(c);
        boolean off = AssistComponents.allOff(c);
        AssistComponents.SystemState s = AssistComponents.read(c);
        AssistPrefs p = AssistPrefs.get(c);
        p.setBase(AssistComponents.lastUpdateTime(c), AssistComponents.bootCount(c));
        p.setStage("base");
        host.removePrefixes("measured.base.", "declared.base.");
        host.put("measured.base.recorded", "true");
        host.put("measured.base.all_components_off", String.valueOf(off));
        host.put("measured.base.components", AssistComponents.describe(c));
        host.put("measured.base.role_available", s.roleAvailable);
        host.put("measured.base.role_held", s.roleHeld);
        host.put("measured.base.app_selected_assistant", String.valueOf(s.holding()));
        host.put("measured.base.last_update_time", String.valueOf(AssistComponents.lastUpdateTime(c)));
        host.put("measured.base.boot_count", String.valueOf(AssistComponents.bootCount(c)));
        host.status(off ? "baseline recorded, everything is off. Open the settings (S1) and declare (S3)."
                : "NOT everything is off: use R (restore) and record the baseline again");
        evaluate(host);
    }

    private void declareListed(ItemHost host) {
        Context c = host.activity();
        AssistPrefs p = AssistPrefs.get(c);
        String stage = p.stage();
        if (!Arrays.asList("base", "a", "b", "d").contains(stage)) {
            host.status("use step 1, A, B or D first: the answer belongs to the last of them");
            return;
        }
        host.askChoice("Is Lyndrix G0 listed?", "Step \"" + stage + "\". Look at the list of digital assistant apps in the "
                + "system settings (after S1). Is \"Lyndrix G0\" in it?", new String[] {"Yes, it is listed", "No, it is not listed"}, i -> {
                    String key = "base".equals(stage) ? "base" : stage;
                    host.put("declared." + key + ".listed", i == 0 ? "yes" : "no");
                    if (!"base".equals(stage)) {
                        boolean same = AssistComponents.lastUpdateTime(c) == p.baseLastUpdate()
                                && AssistComponents.bootCount(c) == p.baseBootCount() && p.baseLastUpdate() > 0;
                        host.put("measured." + key + ".no_reinstall_no_reboot", String.valueOf(same));
                        host.put("measured." + key + ".last_update_time", String.valueOf(AssistComponents.lastUpdateTime(c)));
                        host.put("measured." + key + ".boot_count", String.valueOf(AssistComponents.bootCount(c)));
                    }
                    evaluate(host);
                });
    }

    private void enableFull(ItemHost host) {
        Context c = host.activity();
        AssistActions.rememberPrevious(c);
        AssistComponents.setExactly(c, AssistComponents.fullSet(c));
        AssistPrefs.get(c).setStage("a");
        host.removePrefixes("measured.a.", "declared.a.");
        host.put("measured.a.enable_readback_ok", String.valueOf(AssistComponents.readsBackAs(c, AssistComponents.fullSet(c))));
        host.put("measured.a.components", AssistComponents.describe(c));
        host.put("measured.a.pm_resolves_voice_service", String.valueOf(AssistComponents.pmResolvesVoiceService(c)));
        host.status("components enabled; the phone's assistant setting is unchanged. Open the settings (S1), look, declare (S3).");
        evaluate(host);
    }

    private void disable(ItemHost host) {
        Context c = host.activity();
        AssistComponents.SystemState s = AssistComponents.read(c);
        if (s.holding()) {
            host.status("Lyndrix G0 is the selected assistant: this is test c. Use C1, or choose your own assistant first.");
            return;
        }
        AssistComponents.setExactly(c, new ComponentName[0]);
        AssistPrefs.get(c).setStage("b");
        host.removePrefixes("measured.b.", "declared.b.");
        host.put("measured.b.holding_before", "false");
        host.put("measured.b.disable_readback_ok", String.valueOf(AssistComponents.allOff(c)));
        host.put("measured.b.components", AssistComponents.describe(c));
        host.put("measured.b.pm_resolves_voice_service", String.valueOf(AssistComponents.pmResolvesVoiceService(c)));
        host.status("components disabled. Open the settings (S1), look, declare (S3).");
        evaluate(host);
    }

    private void disableWhileHolding(ItemHost host) {
        Context c = host.activity();
        AssistComponents.SystemState s = AssistComponents.read(c);
        if (!s.holding()) {
            host.status("Lyndrix G0 is not the selected assistant. Enable (A), choose it in the system screen (S1), then repeat.");
            return;
        }
        host.askYesNo("Disable while selected", "The phone will fall back to its own default assistant. " + AssistActions.restoreHint(c)
                + "\n\nContinue?", yes -> {
                    if (!yes) {
                        return;
                    }
                    AssistComponents.setExactly(c, new ComponentName[0]);
                    AssistPrefs p = AssistPrefs.get(c);
                    p.setStage("c");
                    p.setDisabledWhileHoldingAt(System.currentTimeMillis());
                    host.removePrefixes("measured.c.", "declared.c.");
                    host.put("measured.c.holding_before", "true");
                    host.put("measured.c.role_held_before", s.roleHeld);
                    host.put("measured.c.disable_readback_ok", String.valueOf(AssistComponents.allOff(c)));
                    readAfter(host);
                    host.status("disabled while selected. Wait 20 s or more, then C2, then look at the settings (S1) and C3.");
                });
    }

    private void checkAfter(ItemHost host) {
        if (AssistPrefs.get(host.activity()).disabledWhileHoldingAt() == 0 || host.record().measurements().isEmpty()) {
            host.status("run C1 first");
            return;
        }
        readAfter(host);
    }

    private void readAfter(ItemHost host) {
        Context c = host.activity();
        long at = AssistPrefs.get(c).disabledWhileHoldingAt();
        AssistComponents.SystemState s = AssistComponents.read(c);
        long delay = Math.max(0, (System.currentTimeMillis() - at) / 1000);
        host.put("measured.c.after.delay_s", String.valueOf(delay));
        host.put("measured.c.after.role_held", s.roleHeld);
        host.put("measured.c.after.active_service", String.valueOf(s.activeFull || s.activeNoRecognition));
        host.put("measured.c.after.assistant_setting", s.assistantSetting);
        host.put("measured.c.after.voice_interaction_setting", s.voiceInteractionSetting);
        host.put("measured.c.after.holding", String.valueOf(s.holding()));
        host.put("measured.c.after.app_alive", "true");
        host.status("state " + delay + " s after the disable: app counts as selected assistant = " + s.holding());
        evaluate(host);
    }

    private void declareAfter(ItemHost host) {
        host.askChoice("What do the assistant settings show now?", "Open the digital assistant screen (S1) and look at the "
                + "selected assistant.", new String[] {"The system's default or my previous assistant",
                    "None", "Still Lyndrix G0, or an error"}, i -> {
                        host.put("declared.c.screen_shows", new String[] {"default_assistant", "none", "still_ours"}[i]);
                        host.askYesNo("Crash or error?", "Since the disable: did the app crash, did an error dialog or a "
                                + "\"not responding\" message appear, or did the phone behave oddly?", yes -> {
                                    host.put("declared.c.crash_or_dialog", yes ? "yes" : "no");
                                    evaluate(host);
                                });
                    });
    }

    private void enableWithoutRecognition(ItemHost host) {
        Context c = host.activity();
        AssistActions.rememberPrevious(c);
        AssistComponents.setExactly(c, AssistComponents.withoutRecognition(c));
        AssistPrefs.get(c).setStage("d");
        host.removePrefixes("measured.d.", "declared.d.");
        host.put("measured.d.enable_readback_ok", String.valueOf(AssistComponents.readsBackAs(c, AssistComponents.withoutRecognition(c))));
        host.put("measured.d.components", AssistComponents.describe(c));
        host.status("only the variant without recognitionService is on. Open the settings (S1), look, declare (S3).");
        evaluate(host);
    }

    // --- assessment ----------------------------------------------------------------------------------------

    private static void evaluate(ItemHost host) {
        AssistAssessment a = AssistAssessment.evaluate(asMap(host.record()));
        for (Map.Entry<String, de.famfeser.lyndrix.g0.assist.KeyguardAssessment.Outcome> e : a.subs.entrySet()) {
            host.put("result." + e.getKey(), e.getValue().verdict.label() + ": " + e.getValue().reason);
        }
        host.put("result.variant", a.variant);
        host.suggest(a.verdict, a.reasons());
    }

    private static Map<String, String> asMap(ItemRecord r) {
        Map<String, String> m = new HashMap<>();
        for (ItemRecord.Measurement x : r.measurements()) {
            m.put(x.key, x.value);
        }
        return m;
    }
}
