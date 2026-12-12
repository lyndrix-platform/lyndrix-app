package de.famfeser.lyndrix.g0.items;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.Bundle;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import de.famfeser.lyndrix.g0.G0Store;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import java.util.List;

/**
 * Target of the notification action (variant A, an ordinary activity). It records what state the phone
 * was in when it started (was the keyguard still up?), then opens the BiometricPrompt with the key and
 * records the outcome under {@code notif.<variant>.} in the G0-13 item. Variant B only differs in its
 * manifest flags, see {@link PresencePromptLockedActivity}.
 */
public class PresencePromptActivity extends AppCompatActivity {

    private TextView status;
    private boolean prompted;

    String variant() {
        return "A";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        TextView title = new TextView(this);
        title.setTextSize(20);
        title.setText("G0-13 confirmation prompt, variant " + variant());
        status = new TextView(this);
        status.setPadding(0, pad, 0, pad);
        status.setText("Opening the prompt ...");
        Button close = new Button(this);
        close.setText("Close");
        close.setOnClickListener(v -> finish());
        root.addView(title);
        root.addView(status);
        root.addView(close);
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prompted) {
            return;
        }
        prompted = true;
        String p = "notif." + variant() + ".";
        G0Store store = G0Store.get(this);
        ItemRecord rec = store.record("G0-13");
        long now = System.currentTimeMillis();
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        rec.put(p + "activity_started_at_epoch_ms", String.valueOf(now), now);
        String posted = null;
        for (Measurement m : rec.measurements()) {
            if (m.key.equals(p + "posted_at_epoch_ms")) {
                posted = m.value;
            }
        }
        if (posted != null) {
            try {
                rec.put(p + "post_to_prompt_ms", String.valueOf(now - Long.parseLong(posted)), now);
            } catch (NumberFormatException ignored) {
                // no usable post time recorded
            }
        }
        rec.put(p + "keyguard_locked_at_start", String.valueOf(km.isKeyguardLocked()), now);
        rec.put(p + "device_locked_at_start", String.valueOf(km.isDeviceLocked()), now);
        // A run posted while locked only counts as the locked case if the phone was still locked when the prompt
        // appeared; if the tester unlocked first (the normal route for variant A), it is recorded as "unlocked first".
        boolean postedLocked = false;
        for (Measurement m : rec.measurements()) {
            if (m.key.equals(p + "posted_device_locked")) {
                postedLocked = "true".equals(m.value);
            }
        }
        rec.put(p + "unlocked_first", String.valueOf(postedLocked && !km.isDeviceLocked()), now);
        rec.put(p + "screen_interactive_at_start", String.valueOf(pm.isInteractive()), now);
        store.save(rec);
        PresenceKey.signWithPrompt(this, "Confirm approval (variant " + variant() + ")", (st, outcome) -> {
            ItemRecord r = G0Store.get(this).record("G0-13");
            long t = System.currentTimeMillis();
            KeyguardManager km2 = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            r.put(p + "device_locked_at_signing", String.valueOf(km2.isDeviceLocked()), t);
            r.put(p + "keyguard_locked_at_signing", String.valueOf(km2.isKeyguardLocked()), t);
            List<Measurement> ms = PresenceKey.describe(p, st, outcome);
            for (Measurement m : ms) {
                r.put(m.key, m.value, t);
            }
            Presence13Item.reevaluate(r, t);
            G0Store.get(this).save(r);
            status.setText(outcome.signed
                    ? "Signed. Verified with the public key: " + outcome.verified
                    : "Not signed: " + outcome.failure);
        });
    }
}
