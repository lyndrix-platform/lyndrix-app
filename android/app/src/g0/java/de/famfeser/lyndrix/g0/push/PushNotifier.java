package de.famfeser.lyndrix.g0.push;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.service.notification.StatusBarNotification;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

/** Shows a decrypted notification and checks afterwards that the system really holds it with that text. */
final class PushNotifier {

    private static final String CHANNEL = "g0_push";

    static final class Outcome {
        boolean shown;
        boolean textOk;
        String reason = "";
    }

    /** Notifications this class posted since the process began (for measuring what a receiver did). */
    static final java.util.concurrent.atomic.AtomicInteger POSTED = new java.util.concurrent.atomic.AtomicInteger();

    private PushNotifier() {
    }

    /** How many notifications of this app the system lists right now (asked of the system, not counted by us). */
    static int activeCount(Context c) {
        NotificationManager sys = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        return sys == null ? 0 : sys.getActiveNotifications().length;
    }

    static Outcome show(Context c, int seq, String title, String text) {
        Outcome o = new Outcome();
        NotificationManagerCompat nm = NotificationManagerCompat.from(c);
        if (!nm.areNotificationsEnabled()) {
            o.reason = "notifications are not allowed for the app (Android 13 and later: allow them in the item)";
            return o;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "G0 push test", NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(ch);
        }
        int id = 2000 + ((seq % 900) + 900) % 900;
        Notification n = new NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .build();
        POSTED.incrementAndGet();
        try {
            nm.notify(id, n);
        } catch (SecurityException e) {
            o.reason = "POST_NOTIFICATIONS not granted";
            return o;
        }
        NotificationManager sys = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (sys != null) {
            for (StatusBarNotification s : sys.getActiveNotifications()) {
                if (s.getId() == id && c.getPackageName().equals(s.getPackageName())) {
                    o.shown = true;
                    CharSequence t = s.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
                    CharSequence b = s.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT);
                    o.textOk = title.contentEquals(t == null ? "" : t) && text.contentEquals(b == null ? "" : b);
                }
            }
        }
        if (!o.shown) {
            o.reason = "the system does not list the notification as active";
        } else if (!o.textOk) {
            o.reason = "the listed notification has other text than the decrypted message";
        }
        return o;
    }
}
