package de.famfeser.lyndrix.g0.items;

import android.content.Context;
import de.famfeser.lyndrix.g0.assist.AssistComponents;
import de.famfeser.lyndrix.g0.assist.AssistPrefs;
import de.famfeser.lyndrix.g0.assist.KeyguardAssessment;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * G0-14: the assist entry over the keyguard with the locked-phone switch {@code voice_when_locked} off (native unlock
 * screen) and on (native locked-voice screen, {@code isDeviceLocked()} true, no WebView, no text on the lock screen).
 * The harness never weakens the lock screen and never asks to remove it: the only way on is the system's unlock prompt.
 */
final class Keyguard14Item extends G0Item {

    Keyguard14Item() {
        super("G0-14", "Assist entry over the keyguard");
    }

    @Override
    public String description() {
        return "Design (device bridge 11.3, ADR-0013): with voice_when_locked OFF the assist entry over the keyguard shows a "
                + "native \"unlock to use the assistant\" screen and never starts the main activity or the WebView; with it ON "
                + "a native locked-voice screen runs (push to talk, speaking indicator, KeyguardManager.isDeviceLocked() true, "
                + "no WebView) and no text of the conversation is shown on the lock screen. Fail: locked voice is not offered "
                + "and the switch is hidden.\n\n"
                + "Pass needs both trials, each on a really locked phone with the app selected as digital assistant: the right "
                + "screen for the switch state, isDeviceLocked true at the entry, no WebView in the screen, the launcher "
                + "activity (the stand-in for the shell that holds the WebView) not started while locked, no conversation text "
                + "on the locked screen (a scan of the screen's own texts against a random canary, trusted only after it has "
                + "found the canary once the phone is unlocked: harness rule), and you saw the screen over the lock screen. "
                + "The harness never weakens the lock screen and never asks you to remove it. voice_when_locked is a plain "
                + "switch of this test (the design's authentication to turn it on belongs to the product).";
    }

    @Override
    public String steps() {
        return "Preparation: a screen lock is set (it must be). Do G0-4 steps 1 to 2 first or use button 1 here, then choose "
                + "Lyndrix G0 as digital assistant yourself (button 2), and make sure the way you call the assistant (side key "
                + "long press, corner swipe, ...) starts the digital assistant app: if it starts another assistant, change that "
                + "phone setting yourself (and note it, it is yours to change back).\n\n"
                + "1. \"1. Enable the components\" (same as G0-4 A). 2. \"2. Open the assistant settings\": select Lyndrix G0.\n"
                + "OFF trial: 3. \"3. Arm: switch OFF\". Lock the phone and wait until it is locked. Call the assistant. Look at "
                + "the lock screen WITHOUT unlocking: what shows? Then tap \"Unlock\" on the app's screen and unlock. Come back "
                + "here, \"4. Read the OFF trial\", answer the questions.\n"
                + "ON trial: 5. \"5. Arm: switch ON\", the same, then \"6. Read the ON trial\". On the locked-voice screen tap "
                + "\"Push to talk\", speak a few words (the microphone level is only measured, nothing is stored or sent), look "
                + "for any text, then unlock with the button.\n"
                + "At the end: \"R. RESTORE\" and choose your own assistant again (the button shows where). The switch is "
                + "also set back to OFF by restore.";
    }

    @Override
    public String limits() {
        return "Only the harness's own native screens are tested: the product's locked-voice code, its session handling and "
                + "its server calls are not run, and no WebView exists in this build, so \"no WebView\" means that the "
                + "platform did not start the launcher activity (the stand-in for the shell) and that the entry has none. "
                + "\"No text on the lock screen\" covers the entry screen, not notifications, the assistant's own windows or "
                + "other apps. The tester declares what he saw on the lock screen. One phone, one Android build, one way of "
                + "calling the assistant; other triggers (hotword, headset button) may differ. Trust agents (a connected "
                + "watch, a trusted place) can make the phone count as unlocked: isDeviceLocked is recorded, and an unlocked "
                + "trial does not count. The microphone level on the locked-voice screen is an extra observation, not part of "
                + "the design's rule.";
    }

    @Override
    public List<TestAction> actions() {
        return Arrays.asList(
                action("1. Enable the assistant components", this::enable),
                action("2. Open the assistant settings (choose Lyndrix G0 yourself)", h -> AssistActions.openSettings(h, 1)),
                action("3. Arm the OFF trial (voice_when_locked off)", h -> {
                    AssistActions.arm(h, "off", false);
                    evaluate(h);
                }),
                action("4. Read the OFF trial", h -> AssistActions.read(h, "off", () -> evaluate(h))),
                action("5. Arm the ON trial (voice_when_locked on)", h -> {
                    AssistActions.arm(h, "on", true);
                    evaluate(h);
                }),
                action("6. Read the ON trial", h -> AssistActions.read(h, "on", () -> evaluate(h))),
                action("R. RESTORE: components off, switch off", h -> {
                    AssistPrefs.get(h.activity()).setVoiceWhenLocked(false);
                    AssistActions.restore(h, () -> evaluate(h));
                }));
    }

    private void enable(ItemHost host) {
        Context c = host.activity();
        AssistActions.rememberPrevious(c);
        AssistComponents.setExactly(c, AssistComponents.fullSet(c));
        host.put("measured.setup.components", AssistComponents.describe(c));
        host.put("measured.setup.readback_ok", String.valueOf(AssistComponents.readsBackAs(c, AssistComponents.fullSet(c))));
        host.status("components enabled; the assistant setting is unchanged. Select Lyndrix G0 yourself (button 2). "
                + AssistActions.restoreHint(c));
    }

    static void evaluate(ItemHost host) {
        Map<String, String> m = new HashMap<>();
        for (ItemRecord.Measurement x : host.record().measurements()) {
            m.put(x.key, x.value);
        }
        KeyguardAssessment.Outcome off = AssistActions.outcome(m, "off", false);
        KeyguardAssessment.Outcome on = AssistActions.outcome(m, "on", true);
        host.put("result.off", off.verdict.label() + ": " + off.reason);
        host.put("result.on", on.verdict.label() + ": " + on.reason);
        Verdict v;
        if (off.verdict == Verdict.FAIL || on.verdict == Verdict.FAIL) {
            v = Verdict.FAIL;
        } else if (off.verdict == Verdict.CHANGED || on.verdict == Verdict.CHANGED) {
            v = Verdict.CHANGED;
        } else if (off.verdict == Verdict.NOT_RUN || on.verdict == Verdict.NOT_RUN) {
            v = Verdict.NOT_RUN;
        } else {
            v = Verdict.PASS;
        }
        host.suggest(v, "OFF: " + off.reason + " [" + off.verdict.label() + "]; ON: " + on.reason + " ["
                + on.verdict.label() + "]");
    }
}
