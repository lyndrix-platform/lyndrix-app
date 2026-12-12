package de.famfeser.lyndrix.g0.assist;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.service.voice.VoiceInteractionSession;

/**
 * The session the system shows when the assistant is called. It draws nothing itself: it opens the native assist
 * entry activity in the assistant's task. {@code onHandleAssist} and {@code onHandleScreenshot} are not overridden
 * (the default does nothing), and the service has switched the delivery of both off; screen content is never read.
 */
public class AssistSession extends VoiceInteractionSession {

    private static AssistSession current;
    private final Context context;

    AssistSession(Context context) {
        super(context);
        this.context = context;
    }

    /** Closes the session's window (the entry activity calls this when it is closed). */
    static void hideCurrent() {
        AssistSession s = current;
        if (s != null) {
            s.hide();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        current = this;
    }

    @Override
    public void onDestroy() {
        if (current == this) {
            current = null;
        }
        super.onDestroy();
    }

    @Override
    public void onShow(Bundle args, int showFlags) {
        super.onShow(args, showFlags);
        AssistPrefs prefs = AssistPrefs.get(context);
        prefs.countSessionShow();
        prefs.trialPutIfArmed("session_show_flags", String.valueOf(showFlags));
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            setUiEnabled(false); // only the native entry activity is shown, not an empty session window
        }
        try {
            Intent entry = new Intent(context, AssistEntryActivity.class).putExtra(AssistEntryActivity.EXTRA_VIA, "session");
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                startAssistantActivity(entry);
            } else {
                // Older phones: a plain start from the service; the entry activity is showWhenLocked either way.
                context.startActivity(entry.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        } catch (RuntimeException e) {
            prefs.trialPutIfArmed("session_start_entry_error", e.getClass().getSimpleName());
        }
    }
}
