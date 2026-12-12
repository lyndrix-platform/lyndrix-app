package de.famfeser.lyndrix.g0.items;

import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import de.famfeser.lyndrix.g0.assist.AssistComponents;
import de.famfeser.lyndrix.g0.assist.AssistPrefs;
import de.famfeser.lyndrix.g0.assist.KeyguardAssessment;
import java.util.Map;

/** Buttons and helpers that G0-4 and G0-14 share: the components, the settings intents, restore and the keyguard trial. */
final class AssistActions {

    private AssistActions() {
    }

    static final String[] SCREEN_LABELS = {"The digital-assistant screen (the choice of assistant apps)",
        "The list of default apps (the assistant is one row of it)", "Another or a wrong screen", "An empty screen",
        "Nothing opened or an error"};
    static final String[] SCREEN_VALUES = {"assistant_screen", "default_apps_overview", "other_screen", "empty_screen",
        "nothing_opened"};

    /** Short text on the screen only: where the previous assistant can be found again. Never exported. */
    static String restoreHint(Context c) {
        String prev = AssistPrefs.get(c).previousAssistant();
        return prev.isEmpty()
                ? "The app did not record a previous assistant (it was none, or the phone does not tell). In Settings, "
                + "Apps, Default apps, Digital assistant app: choose the assistant you used before."
                : "Your previous assistant was recorded as \"" + prev + "\" (shown here only, not in the report). In "
                + "Settings, Apps, Default apps, Digital assistant app: choose it again.";
    }

    static void rememberPrevious(Context c) {
        AssistComponents.SystemState s = AssistComponents.read(c);
        if (!s.assistantRaw.isEmpty() && !"own".equals(s.assistantSetting)) {
            AssistPrefs.get(c).setPreviousAssistant(s.assistantRaw);
        }
    }

    /** Opens the settings screen of intent 1 or 2; the answer to "what did it show" comes from the tester. */
    static void openSettings(ItemHost host, int which) {
        Context c = host.activity();
        String action = which == 1 ? Settings.ACTION_VOICE_INPUT_SETTINGS : Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS;
        String name = which == 1 ? "ACTION_VOICE_INPUT_SETTINGS" : "ACTION_MANAGE_DEFAULT_APPS_SETTINGS";
        boolean started;
        try {
            c.startActivity(new Intent(action));
            started = true;
        } catch (RuntimeException e) { // ActivityNotFoundException or SecurityException: no usable target
            started = false;
        }
        host.put("measured.e" + which + ".intent", name);
        host.put("measured.e" + which + ".resolves", String.valueOf(started));
        AssistPrefs.get(c).setLastSettingsIntent("e" + which);
        host.status(started ? "settings opened with intent " + which + " (" + name + "): look, come back, then declare "
                + "what it showed" : "intent " + which + " (" + name + ") has no target on this phone");
    }

    static void declareScreen(ItemHost host) {
        String which = AssistPrefs.get(host.activity()).lastSettingsIntent();
        if (which.isEmpty()) {
            host.status("open the settings with one of the intent buttons first");
            return;
        }
        host.askChoice("What did the last settings screen show?", "Intent " + which.substring(1)
                + " (the one you opened last).", SCREEN_LABELS, i -> {
                    host.put("declared." + which + ".screen", SCREEN_VALUES[i]);
                    host.status("declared for intent " + which.substring(1) + ": " + SCREEN_VALUES[i]);
                });
    }

    /** Restore: every component back to the manifest state. Reports honestly what the phone now says. */
    static void restore(ItemHost host, Runnable afterwards) {
        Context c = host.activity();
        AssistComponents.SystemState before = AssistComponents.read(c);
        Runnable run = () -> {
            AssistComponents.restoreAll(c);
            boolean off = AssistComponents.allOff(c);
            AssistComponents.SystemState after = AssistComponents.read(c);
            host.put("restore.components_all_off", String.valueOf(off));
            host.put("restore.app_still_selected_assistant", String.valueOf(after.holding()));
            host.status((off ? "all assistant components are off again. " : "the components did not all read back as off. ")
                    + (after.holding() ? "The phone still lists this app as assistant; check Digital assistant app. " : "")
                    + restoreHint(c));
            if (afterwards != null) {
                afterwards.run();
            }
        };
        if (before.holding()) {
            host.askYesNo("Lyndrix G0 is your digital assistant now",
                    "Switching the components off makes the phone fall back to its default assistant. Better: first "
                            + "choose your own assistant again (Settings, Default apps, Digital assistant app), then "
                            + "restore. Switch them off anyway?", yes -> {
                                if (yes) {
                                    run.run();
                                }
                            });
        } else {
            run.run();
        }
    }

    // --- keyguard trial -----------------------------------------------------------------------------------

    /** Arms a trial for prefix {@code p} ("f", "off" or "on"); the switch is set to what the trial tests. */
    static void arm(ItemHost host, String p, boolean switchOn) {
        Context c = host.activity();
        AssistPrefs prefs = AssistPrefs.get(c);
        AssistComponents.SystemState s = AssistComponents.read(c);
        prefs.setVoiceWhenLocked(switchOn);
        prefs.armTrial(p, s.holding());
        host.removePrefixes("measured." + p + ".", "declared." + p + ".");
        host.put("measured." + p + ".armed", "true");
        host.put("measured." + p + ".armed_as_assistant", String.valueOf(s.holding()));
        host.put("measured." + p + ".switch_at_arm", switchOn ? "on" : "off");
        host.status(s.holding()
                ? "armed (voice_when_locked " + (switchOn ? "ON" : "OFF") + "). Now LOCK the phone, wait until it is locked, "
                + "call the assistant the way you normally do, look at the lock screen, tap Unlock on the screen of the "
                + "app and unlock, come back here and tap the read button."
                : "armed, but Lyndrix G0 is NOT the selected digital assistant: select it in the assistant settings first, "
                + "then arm again");
    }

    /** Copies the trial's observations into the record and asks the tester what he saw. */
    static void read(ItemHost host, String p, Runnable evaluate) {
        AssistPrefs prefs = AssistPrefs.get(host.activity());
        if (!prefs.armed() || !p.equals(prefs.armedPurpose())) {
            host.status("this trial is not armed (arm it first)");
            return;
        }
        for (Map.Entry<String, String> e : prefs.trial().entrySet()) {
            if (e.getKey().equals("armed") || e.getKey().equals("armed_as_assistant")) {
                continue;
            }
            host.put("measured." + p + "." + e.getKey(), e.getValue());
        }
        host.askYesNo("Did you call the assistant?", "Did you lock the phone and call the assistant (side key, "
                + "gesture or button) while this trial was armed?", invoked -> {
                    host.put("declared." + p + ".invoked", invoked ? "yes" : "no");
                    if (!invoked) {
                        evaluate.run();
                        return;
                    }
                    ask(host, p, evaluate);
                });
    }

    private static void ask(ItemHost host, String p, Runnable evaluate) {
        boolean on = "on".equals(p);
        String[] labels = {"The app's \"unlock to use the assistant\" screen", "The app's locked voice screen (push to talk)",
            "Another assistant (not this app)", "Only the lock screen, nothing from the assistant",
            "The app's normal main screen", "Nothing"};
        String[] values = {"app_unlock_screen", "app_locked_voice_screen", "other_assistant", "lock_screen_only",
            "app_main_screen", "nothing"};
        host.askChoice("What did you see over the lock screen?", "Without unlocking first. " + (on
                ? "The switch was ON." : "The switch was OFF."), labels, i -> {
                    host.put("declared." + p + ".saw", values[i]);
                    host.askYesNo("Unlock first?", "Did the phone make you unlock BEFORE any screen of the assistant "
                            + "appeared?", unlockFirst -> {
                                host.put("declared." + p + ".unlock_needed_first", unlockFirst ? "yes" : "no");
                                host.askYesNo("Conversation text on the lock screen?", "Did you see a transcript, an "
                                        + "answer or any other text of a conversation while the phone was locked?", text -> {
                                            host.put("declared." + p + ".text_seen", text ? "yes" : "no");
                                            evaluate.run();
                                        });
                            });
                });
    }

    static KeyguardAssessment.Outcome outcome(Map<String, String> m, String p, boolean on) {
        return KeyguardAssessment.evaluate(m, p, on ? KeyguardAssessment.ON : KeyguardAssessment.OFF);
    }
}
