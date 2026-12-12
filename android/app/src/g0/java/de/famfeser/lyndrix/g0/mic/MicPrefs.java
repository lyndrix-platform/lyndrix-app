package de.famfeser.lyndrix.g0.mic;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The test page's address and the pinned certificate fingerprint, typed in by the tester. They stay in the app's private
 * preferences and are never exported: the report holds only a short hash of the origin and its scheme.
 */
public final class MicPrefs {

    private final SharedPreferences sp;

    private MicPrefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences("g0_mic", Context.MODE_PRIVATE);
    }

    public static MicPrefs get(Context c) {
        return new MicPrefs(c);
    }

    /** Normalised https origin, or "" if none is set. */
    public String origin() {
        return sp.getString("origin", "");
    }

    public void setOrigin(String origin) {
        sp.edit().putString("origin", origin).apply();
    }

    /** 64 lower-case hex digits, or "" if none is set. */
    public String fingerprint() {
        return sp.getString("fingerprint", "");
    }

    public void setFingerprint(String fp) {
        sp.edit().putString("fingerprint", fp).apply();
    }

    public boolean configured() {
        return !origin().isEmpty() && !fingerprint().isEmpty();
    }
}
