package de.famfeser.lyndrix.g0.push;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.PowerManager;
import androidx.core.content.ContextCompat;

/**
 * Notes when the screen goes off and on while the app's process lives, so the idle time of G0-1 is counted from
 * the last screen-off. Registered when an item screen opens and when a push message starts the process. A
 * screen-on while the process was dead is not seen; messages that arrive with the screen on are recorded as such.
 */
final class ScreenWatcher {

    private static boolean registered;

    private ScreenWatcher() {
    }

    static synchronized void ensure(Context c) {
        Context app = c.getApplicationContext();
        PushPrefs prefs = PushPrefs.get(app);
        PowerManager pm = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
        if (pm != null && pm.isInteractive()) {
            prefs.screenOn(System.currentTimeMillis());
        }
        if (registered) {
            return;
        }
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        ContextCompat.registerReceiver(app, new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                long now = System.currentTimeMillis();
                if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                    prefs.screenOff(now);
                } else if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                    prefs.screenOn(now);
                }
            }
        }, f, ContextCompat.RECEIVER_NOT_EXPORTED);
        registered = true;
    }
}
