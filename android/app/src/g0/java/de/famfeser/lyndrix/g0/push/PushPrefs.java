package de.famfeser.lyndrix.g0.push;

import android.content.Context;
import android.content.SharedPreferences;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import de.famfeser.lyndrix.g0.crypto.Hex;
import de.famfeser.lyndrix.g0.crypto.P256;

/**
 * State of the push items that has to survive a dead process (a message wakes the app with no screen open):
 * the registration, the harness's own subscription keys, counters, the idle phase and the declared app state.
 * Test keys only: they protect a throwaway subscription on a throwaway server, so they live in plain private
 * preferences. This file is deliberately not part of any backup rule.
 */
public final class PushPrefs {

    public static final String INSTANCE = "g0";
    private static final String FILE = "g0_push";

    private final SharedPreferences sp;

    private PushPrefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static PushPrefs get(Context c) {
        return new PushPrefs(c);
    }

    // --- key source ---------------------------------------------------------------------------------

    public String keySource() {
        return sp.getString("key_source", EncryptionAssessment.SOURCE_CONNECTOR);
    }

    public void setKeySource(String source) {
        sp.edit().putString("key_source", source).apply();
    }

    // --- harness subscription keys (key source "harness") ---------------------------------------------

    /** Creates the keys of the harness key source if there are none yet. */
    public synchronized void generateHarnessKeys() {
        if (sp.contains("h_priv")) {
            return;
        }
        try {
            SecureRandom rnd = new SecureRandom();
            KeyPair kp = P256.generate(rnd);
            byte[] auth = new byte[Rfc8291.AUTH_LENGTH];
            rnd.nextBytes(auth);
            sp.edit().putString("h_priv", ((ECPrivateKey) kp.getPrivate()).getS().toString(16))
                    .putString("h_pub", Hex.base64Url(P256.encodePoint((ECPublicKey) kp.getPublic())))
                    .putString("h_auth", Hex.base64Url(auth)).apply();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean hasHarnessKeys() {
        return sp.contains("h_priv");
    }

    public void deleteHarnessKeys() {
        sp.edit().remove("h_priv").remove("h_pub").remove("h_auth").apply();
    }

    public ECPrivateKey harnessPrivate() throws java.security.GeneralSecurityException {
        return P256.privateFromScalar(new BigInteger(sp.getString("h_priv", "0"), 16));
    }

    public String harnessPublicB64() {
        return sp.getString("h_pub", "");
    }

    public String harnessAuthB64() {
        return sp.getString("h_auth", "");
    }

    // --- registration -------------------------------------------------------------------------------------

    public void setEndpoint(String endpoint, String publicKeyB64, String authB64, boolean temporary, String distributor,
                            long at) {
        sp.edit().putString("endpoint", endpoint).putString("pub", publicKeyB64).putString("auth", authB64)
                .putBoolean("temporary", temporary).putString("distributor", distributor).putLong("registered_at", at)
                .putString("fetch_url", fetchUrlOf(endpoint)).apply();
    }

    public void clearEndpoint() {
        sp.edit().remove("endpoint").remove("pub").remove("auth").remove("temporary").remove("registered_at")
                .remove("fetch_url").apply();
    }

    public String endpoint() {
        return sp.getString("endpoint", "");
    }

    public String publicKeyB64() {
        return sp.getString("pub", "");
    }

    public String authB64() {
        return sp.getString("auth", "");
    }

    public boolean temporaryEndpoint() {
        return sp.getBoolean("temporary", false);
    }

    public String distributor() {
        return sp.getString("distributor", "");
    }

    public long registeredAt() {
        return sp.getLong("registered_at", 0);
    }

    public String fetchUrl() {
        return sp.getString("fetch_url", "");
    }

    public void setDistributor(String pkg) {
        sp.edit().putString("distributor", pkg).apply();
    }

    /** The server's health URL on the same origin as the endpoint: the harness's stand-in for "the fetch". */
    static String fetchUrlOf(String endpoint) {
        try {
            java.net.URL u = new java.net.URL(endpoint);
            String proto = u.getProtocol();
            if (!"http".equals(proto) && !"https".equals(proto)) {
                return "";
            }
            return proto + "://" + u.getHost() + (u.getPort() >= 0 ? ":" + u.getPort() : "") + "/v1/health";
        } catch (java.net.MalformedURLException e) {
            return "";
        }
    }

    // --- screen events and declared state (G0-1) ------------------------------------------------------------------

    /** The screen went off (seen by the app's own receiver while its process lived). */
    public void screenOff(long now) {
        sp.edit().putLong("screen_off_at", now).apply();
    }

    /** The screen went on, or the tester opened the app: any idle time before it is broken. */
    public void screenOn(long now) {
        sp.edit().putLong("screen_on_at", now).apply();
    }

    /** The tester opened the app: the screen was on. */
    public void appOpened() {
        screenOn(System.currentTimeMillis());
    }

    /** Minutes since the last screen-off event the app saw, or -1 (see {@link ScreenClock}). */
    public long screenOffMinutes(long now) {
        return ScreenClock.minutesOff(sp.getLong("screen_off_at", 0), sp.getLong("screen_on_at", 0), now);
    }

    public String declaredState() {
        return sp.getString("declared_state", "not declared");
    }

    public void setDeclaredState(String s) {
        sp.edit().putString("declared_state", s).apply();
    }

    // --- sessions and counters -----------------------------------------------------------------------------------

    public synchronized int nextCounter(String item) {
        int n = sp.getInt("count." + item, 0) + 1;
        sp.edit().putInt("count." + item, n).apply();
        return n;
    }

    public int session(String item) {
        return sp.getInt("session." + item, 0);
    }

    public synchronized int newSession(String item) {
        int n = session(item) + 1;
        sp.edit().putInt("session." + item, n).putString("active_item", item).apply();
        return n;
    }

    /** The item that last started a run; messages that cannot be assigned by their content go there. */
    public String activeItem() {
        return sp.getString("active_item", "G0-3");
    }

    public void setActiveItem(String item) {
        sp.edit().putString("active_item", item).apply();
    }
}
