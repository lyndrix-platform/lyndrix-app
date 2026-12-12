package de.famfeser.lyndrix.g0.assist;

import android.Manifest;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The assist entry (ASSIST activity and target of the session) in its three forms, chosen from the lock state and the
 * harness's {@code voice_when_locked} switch exactly as the design says:
 * <ul>
 *   <li>phone locked, switch off: the native "unlock to use the assistant" screen;</li>
 *   <li>phone locked, switch on: the native locked-voice screen (push to talk, speaking indicator, no text);</li>
 *   <li>phone unlocked: a placeholder for the normal voice screen.</li>
 * </ul>
 * It never contains a WebView. Its manifest entry allows it over the keyguard; it never weakens the lock screen: the only
 * way on is the system's own unlock prompt ({@code requestDismissKeyguard}). While an armed trial runs it writes what it
 * measures into {@link AssistPrefs}. A random canary string stands for the transcript and the answer: the locked screens
 * hold it in memory but must not show it, and after the unlock the same scan must find it (positive control).
 */
public class AssistEntryActivity extends AppCompatActivity {

    public static final String EXTRA_VIA = "via";

    static final String L_TITLE_UNLOCK = "Assistant is locked";
    static final String L_UNLOCK_INFO = "Unlock to use the assistant.";
    static final String L_TITLE_VOICE = "Assistant (phone locked)";
    static final String L_READY = "Ready";
    static final String L_SPEAKING = "Speaking";
    static final String L_TALK = "Push to talk";
    static final String L_UNLOCK = "Unlock";
    static final String L_CLOSE = "Close";
    static final String L_TITLE_OPEN = "Assistant";
    static final String L_OPEN_INFO = "The normal voice screen would open here.";
    static final Set<String> LABELS = new HashSet<>(Arrays.asList(L_TITLE_UNLOCK, L_UNLOCK_INFO, L_TITLE_VOICE, L_READY,
            L_SPEAKING, L_TALK, L_UNLOCK, L_CLOSE, L_TITLE_OPEN, L_OPEN_INFO));

    private final Handler main = new Handler(Looper.getMainLooper());
    private AssistPrefs prefs;
    private KeyguardManager km;
    private String variant;
    private String canary;
    private boolean lockedCanaryVisible;
    private int lockedForeignTexts;
    private TextView indicator;
    private TextView conversation;
    private LinearLayout root;
    private boolean pttRunning;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = AssistPrefs.get(this);
        km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        canary = "G0CANARY-" + Long.toHexString(new SecureRandom().nextLong() & Long.MAX_VALUE);
        boolean locked = km.isDeviceLocked();
        variant = !locked ? "unlocked" : prefs.voiceWhenLocked() ? "locked_voice" : "unlock";
        buildScreen();
        recordEntry(locked);
        scanLocked();
    }

    private void buildScreen() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        switch (variant) {
            case "unlock":
                root.addView(label(L_TITLE_UNLOCK, 22));
                root.addView(label(L_UNLOCK_INFO, 16));
                root.addView(button(L_UNLOCK, v -> unlock()));
                break;
            case "locked_voice":
                root.addView(label(L_TITLE_VOICE, 22));
                indicator = label(L_READY, 18);
                root.addView(indicator);
                root.addView(button(L_TALK, v -> pushToTalk()));
                root.addView(button(L_UNLOCK, v -> unlock()));
                break;
            default:
                root.addView(label(L_TITLE_OPEN, 22));
                root.addView(label(L_OPEN_INFO, 16));
                root.addView(button(L_UNLOCK, v -> unlock()));
                break;
        }
        conversation = label("Conversation: " + canary, 14);
        conversation.setVisibility(View.GONE); // shown only after the unlock; the same scan must then find it
        root.addView(conversation);
        root.addView(button(L_CLOSE, v -> close()));
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private TextView label(String text, int sp) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 12, 0, 12);
        return t;
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private void recordEntry(boolean locked) {
        if (!prefs.armed()) {
            return;
        }
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        String via = getIntent().getStringExtra(EXTRA_VIA);
        prefs.trialPut("entry_variant", variant);
        prefs.trialPut("entry_device_locked", String.valueOf(locked));
        prefs.trialPut("entry_keyguard_locked", String.valueOf(km.isKeyguardLocked()));
        prefs.trialPut("entry_interactive", String.valueOf(pm.isInteractive()));
        prefs.trialPut("switch_on_at_entry", String.valueOf(prefs.voiceWhenLocked()));
        prefs.trialPut("via", via == null ? "assist_intent_or_other" : via);
        prefs.trialPut("entry_class", getClass().getSimpleName());
        prefs.trialPut("entry_has_webview", String.valueOf(containsWebView(root)));
        prefs.trialPut("own_tasks", ownTasks());
        prefs.trialPut("unlock_dismiss", "not_tried");
        prefs.trialPut("positive_control_canary_after_unlock", "not_unlocked");
    }

    private static boolean containsWebView(View v) {
        if (v instanceof android.webkit.WebView) {
            return true;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (containsWebView(g.getChildAt(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The app's own tasks and their root activities: shows which of the app's activities exist while the entry runs. */
    private String ownTasks() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            List<String> out = new ArrayList<>();
            for (ActivityManager.AppTask t : am.getAppTasks()) {
                ActivityManager.RecentTaskInfo info = t.getTaskInfo();
                String root = info.baseIntent != null && info.baseIntent.getComponent() != null
                        ? info.baseIntent.getComponent().getShortClassName() : "?";
                out.add(root);
            }
            return out.toString();
        } catch (RuntimeException e) {
            return "unreadable";
        }
    }

    // --- text scan -------------------------------------------------------------------------------------

    private void collectTexts(View v, List<String> out) {
        if (v.getVisibility() != View.VISIBLE) {
            return;
        }
        if (v instanceof TextView) {
            out.add(String.valueOf(((TextView) v).getText()));
        }
        if (v.getContentDescription() != null) {
            out.add(String.valueOf(v.getContentDescription()));
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                collectTexts(g.getChildAt(i), out);
            }
        }
    }

    private TextLeakCheck scan() {
        List<String> texts = new ArrayList<>();
        collectTexts(root, texts);
        return TextLeakCheck.scan(texts, canary, LABELS);
    }

    /** Scans the screen while the phone is locked and keeps the worst result of all scans of this entry. */
    private void scanLocked() {
        if (!prefs.armed() || !km.isDeviceLocked()) {
            return;
        }
        TextLeakCheck c = scan();
        lockedCanaryVisible |= c.canaryVisible;
        lockedForeignTexts += c.unexpected.size();
        prefs.trialPut("locked_canary_visible", String.valueOf(lockedCanaryVisible));
        prefs.trialPut("locked_unexpected_text", lockedForeignTexts == 0 ? "none"
                : lockedForeignTexts + " text(s) not on the label list");
    }

    // --- push to talk (locked-voice screen) ----------------------------------------------------------------

    private void pushToTalk() {
        if (pttRunning) {
            return;
        }
        pttRunning = true;
        indicator.setText(L_SPEAKING);
        scanLocked();
        new Thread(() -> {
            String result = measureMicrophone();
            main.post(() -> {
                prefs.trialPutIfArmed("ptt_mic", result);
                // The turn is over: the transcript and the answer exist in memory (the canary) and must not be shown.
                indicator.setText(L_READY);
                pttRunning = false;
                scanLocked();
            });
        }, "g0-ptt").start();
    }

    /** Listens for up to 2 s and keeps only the loudest sample: nothing is stored or sent. */
    private String measureMicrophone() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return "no_permission";
        }
        int rate = 16000;
        int min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) {
            return "no_buffer";
        }
        AudioRecord rec = null;
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, min * 2);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                return "not_initialized";
            }
            rec.startRecording();
            short[] buf = new short[min];
            long end = System.currentTimeMillis() + 2000;
            long frames = 0;
            int peak = 0;
            while (System.currentTimeMillis() < end) {
                int n = rec.read(buf, 0, buf.length);
                if (n <= 0) {
                    break;
                }
                frames += n;
                for (int i = 0; i < n; i++) {
                    peak = Math.max(peak, Math.abs((int) buf[i]));
                }
            }
            return "frames=" + frames + " peak_of_32768=" + peak;
        } catch (RuntimeException e) {
            return "error_" + e.getClass().getSimpleName();
        } finally {
            if (rec != null) {
                try {
                    rec.stop();
                } catch (RuntimeException ignored) {
                    // not started
                }
                rec.release();
            }
        }
    }

    // --- unlock: the system's own prompt, nothing else ----------------------------------------------------------

    private void unlock() {
        if (Build.VERSION.SDK_INT < 26) {
            prefs.trialPutIfArmed("unlock_dismiss", "not_supported_below_api_26");
            return;
        }
        km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                afterUnlock("succeeded");
            }

            @Override
            public void onDismissCancelled() {
                prefs.trialPutIfArmed("unlock_dismiss", "cancelled");
            }

            @Override
            public void onDismissError() {
                prefs.trialPutIfArmed("unlock_dismiss", "error");
            }
        });
    }

    private void afterUnlock(String how) {
        conversation.setVisibility(View.VISIBLE);
        TextLeakCheck c = scan();
        prefs.trialPutIfArmed("unlock_dismiss", how);
        prefs.trialPutIfArmed("entry_device_locked_after_unlock", String.valueOf(km.isDeviceLocked()));
        // Positive control: the same scan that found nothing while locked must find the canary now.
        prefs.trialPutIfArmed("positive_control_canary_after_unlock", String.valueOf(c.canaryVisible));
    }

    private void close() {
        AssistSession.hideCurrent();
        finish();
    }
}
