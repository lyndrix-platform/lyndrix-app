package de.famfeser.lyndrix.g0.push;

import android.app.ActivityManager;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Reads the phone's power and process state at the moment a message arrived and writes it into the event. */
final class SystemSnapshot {

    private SystemSnapshot() {
    }

    static void into(Context c, PushEvent ev, long receivedAt) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        PushPrefs prefs = PushPrefs.get(c);
        boolean interactive = pm != null && pm.isInteractive();
        ev.put("interactive", interactive);
        ev.put("idle", pm != null && pm.isDeviceIdleMode());
        ev.put("light_idle", Build.VERSION.SDK_INT >= 33 && pm != null && pm.isLightDeviceIdleMode());
        ev.put("power_save", pm != null && pm.isPowerSaveMode());
        ev.put("charging", charging(c));
        ev.put("exempt_app", tri(pm, c.getPackageName()));
        String dist = prefs.distributor();
        ev.put("exempt_dist", dist.isEmpty() ? -1 : tri(pm, dist));
        ev.put("bucket", standbyBucket(c));
        ev.put("importance", importance(c));
        ev.put("proc_up_ms", processUptimeMs());
        ev.put("idle_min", prefs.idleMinutes(receivedAt));
        ev.put("declared", prefs.declaredState());
        ev.put("night", night(receivedAt));
        ev.put("sdk", Build.VERSION.SDK_INT);
    }

    static int tri(PowerManager pm, String pkg) {
        if (pm == null) {
            return -1;
        }
        return pm.isIgnoringBatteryOptimizations(pkg) ? 1 : 0;
    }

    static boolean charging(Context c) {
        Intent i = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) {
            return false;
        }
        return i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    /** Local date of the time minus 12 hours: a night belongs to one date, from noon to noon. */
    static String night(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(millis - 12L * 3600 * 1000));
    }

    static String standbyBucket(Context c) {
        if (Build.VERSION.SDK_INT < 28) {
            return "n/a";
        }
        UsageStatsManager usm = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) {
            return "n/a";
        }
        switch (usm.getAppStandbyBucket()) {
            case 10:
                return "active";
            case 20:
                return "working_set";
            case 30:
                return "frequent";
            case 40:
                return "rare";
            case 45:
                return "restricted";
            case 50:
                return "never";
            default:
                return "other";
        }
    }

    static String importance(Context c) {
        ActivityManager.RunningAppProcessInfo info = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(info);
        switch (info.importance) {
            case ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND:
                return "foreground";
            case ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE:
                return "foreground_service";
            case ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE:
                return "visible";
            case ActivityManager.RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE:
                return "perceptible";
            case ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE:
                return "service";
            case ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED:
                return "cached";
            default:
                return "other_" + info.importance;
        }
    }

    /** Age of this process; a small value on a message means the message started the process. */
    static long processUptimeMs() {
        if (Build.VERSION.SDK_INT < 24) {
            return -1;
        }
        return SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime();
    }
}
