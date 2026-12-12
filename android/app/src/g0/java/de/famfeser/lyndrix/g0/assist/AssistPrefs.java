package de.famfeser.lyndrix.g0.assist;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * State of the assistant items that has to survive a dead process (the system starts the assist entry in a fresh
 * process): the device-local {@code voice_when_locked} switch of the harness, the current step, the first-time
 * values for "no reinstall, no reboot", the previous assistant (kept here on the phone only, never exported) and
 * the observations of the armed keyguard trial. Test state only; this file is not part of any backup rule.
 */
public final class AssistPrefs {

    private static final String FILE = "g0_assist";
    private static final String TRIAL = "t.";

    private final SharedPreferences sp;

    private AssistPrefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static AssistPrefs get(Context c) {
        return new AssistPrefs(c);
    }

    /** The harness's {@code voice_when_locked}: default off, as in the design. Plain switch, see the checklist. */
    public boolean voiceWhenLocked() {
        return sp.getBoolean("voice_when_locked", false);
    }

    public void setVoiceWhenLocked(boolean on) {
        sp.edit().putBoolean("voice_when_locked", on).apply();
    }

    public String stage() {
        return sp.getString("stage", "");
    }

    public void setStage(String stage) {
        sp.edit().putString("stage", stage).apply();
    }

    public long baseLastUpdate() {
        return sp.getLong("base_last_update", -1);
    }

    public long baseBootCount() {
        return sp.getLong("base_boot_count", -1);
    }

    public void setBase(long lastUpdate, long bootCount) {
        sp.edit().putLong("base_last_update", lastUpdate).putLong("base_boot_count", bootCount).apply();
    }

    /** The assistant that was selected before the harness took over: shown on the screen, never in the report. */
    public String previousAssistant() {
        return sp.getString("previous_assistant", "");
    }

    public void setPreviousAssistant(String raw) {
        sp.edit().putString("previous_assistant", raw).apply();
    }

    public long disabledWhileHoldingAt() {
        return sp.getLong("c_disabled_at", 0);
    }

    public void setDisabledWhileHoldingAt(long millis) {
        sp.edit().putLong("c_disabled_at", millis).apply();
    }

    public String lastSettingsIntent() {
        return sp.getString("last_settings_intent", "");
    }

    public void setLastSettingsIntent(String which) {
        sp.edit().putString("last_settings_intent", which).apply();
    }

    // --- keyguard trial ---------------------------------------------------------------------------------

    /** Starts a new trial: forgets the observations of the last one. */
    public void armTrial(String purpose, boolean armedAsAssistant) {
        SharedPreferences.Editor e = sp.edit();
        for (String k : sp.getAll().keySet()) {
            if (k.startsWith(TRIAL)) {
                e.remove(k);
            }
        }
        e.putString("armed_purpose", purpose);
        e.putString(TRIAL + "armed", "true");
        e.putString(TRIAL + "armed_as_assistant", String.valueOf(armedAsAssistant));
        e.putString(TRIAL + "shell_started_while_locked", "0");
        e.apply();
    }

    public String armedPurpose() {
        return sp.getString("armed_purpose", "");
    }

    public boolean armed() {
        return !armedPurpose().isEmpty();
    }

    public void trialPut(String key, String value) {
        sp.edit().putString(TRIAL + key, value).apply();
    }

    /** Records an observation of a service or session, only while a trial is armed. */
    public void trialPutIfArmed(String key, String value) {
        if (armed()) {
            trialPut(key, value);
        }
    }

    public String trialGet(String key) {
        return sp.getString(TRIAL + key, null);
    }

    /** All observations of the trial, in key order. */
    public Map<String, String> trial() {
        Map<String, String> m = new LinkedHashMap<>();
        for (Map.Entry<String, ?> e : new java.util.TreeMap<>(sp.getAll()).entrySet()) {
            if (e.getKey().startsWith(TRIAL) && e.getValue() instanceof String) {
                m.put(e.getKey().substring(TRIAL.length()), (String) e.getValue());
            }
        }
        return m;
    }

    public void countSessionShow() {
        int n = 0;
        try {
            n = Integer.parseInt(String.valueOf(trialGet("session_show_count")));
        } catch (NumberFormatException ignored) {
            // first one
        }
        if (armed()) {
            trialPut("session_show_count", String.valueOf(n + 1));
        }
    }

    /**
     * Called from the launcher activity of the harness, which stands in for the app's main (WebView shell) activity:
     * if the platform brings it up while an armed trial runs on a locked phone, the shell was started over the keyguard.
     */
    public static void onShellStart(Context c) {
        AssistPrefs p = get(c);
        if (!p.armed()) {
            return;
        }
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        if (km != null && km.isDeviceLocked()) {
            int n = 0;
            try {
                n = Integer.parseInt(String.valueOf(p.trialGet("shell_started_while_locked")));
            } catch (NumberFormatException ignored) {
                // none counted yet
            }
            p.trialPut("shell_started_while_locked", String.valueOf(n + 1));
        }
    }
}
