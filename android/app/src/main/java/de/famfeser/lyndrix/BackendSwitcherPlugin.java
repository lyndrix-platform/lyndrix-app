package de.famfeser.lyndrix;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.webkit.WebView;

import androidx.webkit.WebViewFeature;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.WebViewListener;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Bridge surface for choosing which Lyndrix instance the app talks to at runtime.
 *
 * <p>The JS side ({@code lyndrix-ui/src/lib/nativeBridge.ts}) calls these methods from the
 * native-only settings tab. Switching the origin persists the new value and recreates the Activity
 * so {@link MainActivity#onCreate} rebuilds the bridge against the new host (the only Android-safe
 * way to move the bridge — see the class doc on {@link MainActivity}).</p>
 *
 * <p>It also keeps an SSO login inside the WebView: Capacitor hands every foreign host to the
 * external browser, which would leave the session token there instead of in the app. When the
 * server's SSO start page redirects to the identity provider, https navigations stay in the WebView
 * until a server page is reached again (see {@link SsoRoundTrip}).</p>
 *
 * <p>Foreign pages must not reach native code. The plugin message bridge is bound to the server
 * origin; a WebView that cannot do that ({@code WEB_MESSAGE_LISTENER} missing) keeps no foreign page,
 * so SSO opens externally there. Capacitor's cookie and HTTP interfaces would be visible to every
 * page and are removed in {@link #load()}.</p>
 */
@CapacitorPlugin(name = "BackendSwitcher")
public class BackendSwitcherPlugin extends Plugin {

    public static final String PREFS_NAME = "lyndrix";
    public static final String KEY_SERVER_URL = "serverUrl";

    private SsoRoundTrip sso;

    @Override
    public void load() {
        // Core plugins load before this one and the first page is loaded afterwards, so these are
        // gone before any page sees them. The UI does not use CapacitorCookies or CapacitorHttp, and
        // Capacitor's injected script skips both when the interface is absent.
        WebView webView = bridge.getWebView();
        webView.removeJavascriptInterface("CapacitorCookiesAndroidInterface");
        webView.removeJavascriptInterface("CapacitorHttpAndroidInterface");

        // The same condition under which Capacitor binds its message bridge to the allowed origins.
        sso = new SsoRoundTrip(WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                && !bridge.getConfig().isUsingLegacyBridge());
    }

    private SharedPreferences prefs() {
        return getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** The persisted server origin, or {@code null} while the user has not picked one yet. */
    static String savedOrigin(SharedPreferences prefs) {
        return ServerOrigin.normalize(prefs.getString(KEY_SERVER_URL, null));
    }

    /**
     * Registered by {@link MainActivity} once the bridge exists: {@code Bridge.Builder#create}
     * replaces the listener list after the plugins have loaded, so {@code load()} is too early.
     */
    WebViewListener pageListener() {
        return new WebViewListener() {
            // onPageLoaded, not onPageStarted: only the final page of a redirect chain finishes.
            @Override
            public void onPageLoaded(WebView webView) {
                sso.pageLoaded(webView.getUrl(), savedOrigin(prefs()));
            }
        };
    }

    /** {@code false} keeps the URL in the WebView; {@code null} applies Capacitor's default. */
    @Override
    public Boolean shouldOverrideLoad(Uri url) {
        return sso.keepsInApp(url.toString(), savedOrigin(prefs())) ? Boolean.FALSE : null;
    }

    /** Returns the active origin, the flavor default, and whether a user override is in effect. */
    @PluginMethod
    public void getServerUrl(PluginCall call) {
        String def = BuildConfig.DEFAULT_SERVER_URL;
        String saved = savedOrigin(prefs());
        String current = saved != null ? saved : def;
        JSObject ret = new JSObject();
        ret.put("url", current);
        ret.put("default", def);
        ret.put("isCustom", !current.equals(def));
        call.resolve(ret);
    }

    /** Persists a new https origin and recreates the Activity to rebind the bridge to it. */
    @PluginMethod
    public void setServerUrl(PluginCall call) {
        String url = call.getString("url");
        if (url == null || url.trim().isEmpty()) {
            call.reject("url is required");
            return;
        }
        String origin = ServerOrigin.normalize(url);
        if (origin == null) {
            call.reject("url must be a valid https:// origin");
            return;
        }
        prefs().edit().putString(KEY_SERVER_URL, origin).commit();
        call.resolve();
        recreateActivity();
    }

    /** Sets the origin back to the flavor default and reloads (does not return to the picker). */
    @PluginMethod
    public void resetServerUrl(PluginCall call) {
        prefs().edit().putString(KEY_SERVER_URL, BuildConfig.DEFAULT_SERVER_URL).commit();
        JSObject ret = new JSObject();
        ret.put("url", BuildConfig.DEFAULT_SERVER_URL);
        call.resolve(ret);
        recreateActivity();
    }

    /** App identity/version for display in the native settings tab. */
    @PluginMethod
    public void getInfo(PluginCall call) {
        JSObject ret = new JSObject();
        try {
            Context ctx = getContext();
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            long versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? pi.getLongVersionCode()
                    : pi.versionCode;
            ret.put("packageName", ctx.getPackageName());
            ret.put("versionName", pi.versionName);
            ret.put("versionCode", versionCode);
        } catch (PackageManager.NameNotFoundException e) {
            call.reject("Unable to read package info", e);
            return;
        }
        call.resolve(ret);
    }

    private void recreateActivity() {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> getActivity().recreate());
        }
    }
}
