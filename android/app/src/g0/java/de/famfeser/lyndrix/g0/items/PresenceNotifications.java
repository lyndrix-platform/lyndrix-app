package de.famfeser.lyndrix.g0.items;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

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

    /** @return false when notifications are switched off for the app */
    static boolean post(Context ctx, String variant) {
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
        return true;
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
