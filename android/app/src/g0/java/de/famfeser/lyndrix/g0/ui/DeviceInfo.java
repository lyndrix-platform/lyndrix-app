package de.famfeser.lyndrix.g0.ui;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.content.pm.PackageInfoCompat;
import de.famfeser.lyndrix.BuildConfig;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Facts about the phone and the build that go into every report. No identifiers of the owner or the phone. */
final class DeviceInfo {

    private DeviceInfo() {
    }

    static Map<String, String> device(Context c) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("manufacturer", Build.MANUFACTURER);
        m.put("brand", Build.BRAND);
        m.put("model", Build.MODEL);
        m.put("device", Build.DEVICE);
        m.put("android_release", Build.VERSION.RELEASE);
        m.put("sdk_int", String.valueOf(Build.VERSION.SDK_INT));
        m.put("security_patch", Build.VERSION.SECURITY_PATCH);
        m.put("build_display", Build.DISPLAY);
        m.put("locale", Locale.getDefault().toLanguageTag());
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        m.put("screen_lock_set", String.valueOf(km != null && km.isDeviceSecure()));
        return m;
    }

    static Map<String, String> app(Context c) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("application_id", c.getPackageName());
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            m.put("version_name", String.valueOf(pi.versionName));
            m.put("version_code", String.valueOf(PackageInfoCompat.getLongVersionCode(pi)));
        } catch (PackageManager.NameNotFoundException e) {
            m.put("version_name", "unknown");
        }
        m.put("flavor", BuildConfig.FLAVOR);
        m.put("build_type", BuildConfig.BUILD_TYPE);
        m.put("commit", BuildConfig.G0_COMMIT);
        return m;
    }
}
