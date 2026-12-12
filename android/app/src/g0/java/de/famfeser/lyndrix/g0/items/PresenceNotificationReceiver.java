package de.famfeser.lyndrix.g0.items;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Posts the delayed G0-13 notification (see {@link PresenceNotifications#schedule}). */
public final class PresenceNotificationReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String variant = intent.getStringExtra(PresenceNotifications.EXTRA_VARIANT);
        PresenceNotifications.post(context, "B".equals(variant) ? "B" : "A", "posted by the alarm receiver after the delay");
    }
}
