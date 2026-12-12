package de.famfeser.lyndrix.g0.items;

import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import de.famfeser.lyndrix.g0.G0Store;
import de.famfeser.lyndrix.g0.crypto.PresenceAssessment;
import de.famfeser.lyndrix.g0.report.ItemRecord;

/**
 * The notification with an action that opens the confirmation prompt (G0-13). Two variants differ only
 * in the activity the action starts: A is an ordinary activity, B is declared to show over the keyguard.
 * The action's PendingIntent starts the activity directly (no receiver or service in between), as the
 * design's native approval screen will.
 */
final class PresenceNotifications {

    static final String EXTRA_VARIANT = "g0_variant";
    private static final String CHANNEL = "g0_presence";

    private PresenceNotifications() {
    }

    static Class<?> activityFor(String variant) {
        return "B".equals(variant) ? PresencePromptLockedActivity.class : PresencePromptActivity.class;
    }

    /**
     * Posts the notification and records the phone's state at post time into the G0-13 record, so the
     * "locked" case is proven by a measurement and not by the tester's note. The variant's earlier
     * notif.* results are dropped first: one variant always holds exactly one run.
     *
     * @return false when notifications are switched off for the app
     */
    static boolean post(Context ctx, String variant, String via) {
        NotificationManagerCompat nm = NotificationManagerCompat.from(ctx);
        if (!nm.areNotificationsEnabled()) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "G0 presence test", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Test notification with a confirmation action");
            nm.createNotificationChannel(ch);
        }
        Intent intent = new Intent(ctx, activityFor(variant)).putExtra(EXTRA_VARIANT, variant)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, "B".equals(variant) ? 2 : 1, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle("G0-13 approval waiting (variant " + variant + ")")
                .setContentText("Tap the action to confirm with fingerprint or screen lock")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                // Public so the lock screen shows the text and the action, not a hidden-content stub.
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .addAction(0, "Confirm (variant " + variant + ")", pi);
        try {
            nm.notify("B".equals(variant) ? 1302 : 1301, b.build());
        } catch (SecurityException e) {
            return false; // POST_NOTIFICATIONS not granted
        }
        recordPostState(ctx, variant, via);
        return true;
    }

    private static void recordPostState(Context ctx, String variant, String via) {
        G0Store store = G0Store.get(ctx);
        ItemRecord rec = store.record("G0-13");
        String p = "notif." + variant + ".";
        long now = System.currentTimeMillis();
        rec.removePrefix(p, now);
        KeyguardManager km = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        rec.put(p + "posted_at_epoch_ms", String.valueOf(now), now);
        rec.put(p + "posted_via", via, now);
        rec.put(p + PresenceAssessment.POSTED_DEVICE_LOCKED, String.valueOf(km != null && km.isDeviceLocked()), now);
        rec.put(p + "posted_keyguard_locked", String.valueOf(km != null && km.isKeyguardLocked()), now);
        rec.put(p + "posted_interactive", String.valueOf(pm != null && pm.isInteractive()), now);
        Presence13Item.reevaluate(rec, now);
        store.save(rec);
    }

    /** Posts the notification after a delay through the alarm service, so the phone can be locked meanwhile. */
    static void schedule(Context ctx, String variant, long delayMs) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(ctx, PresenceNotificationReceiver.class).putExtra(EXTRA_VARIANT, variant);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, "B".equals(variant) ? 12 : 11, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        // Inexact on purpose: no exact-alarm permission is requested. A few seconds of slack is fine here.
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs, pi);
    }
}
