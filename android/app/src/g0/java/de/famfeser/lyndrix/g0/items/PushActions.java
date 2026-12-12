package de.famfeser.lyndrix.g0.items;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.FileProvider;
import de.famfeser.lyndrix.g0.G0Store;
import de.famfeser.lyndrix.g0.push.EncryptionAssessment;
import de.famfeser.lyndrix.g0.push.HarnessKeyManager;
import de.famfeser.lyndrix.g0.push.PushLog;
import de.famfeser.lyndrix.g0.push.PushPrefs;
import de.famfeser.lyndrix.g0.push.SenderSummary;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.Json;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.unifiedpush.android.connector.UnifiedPush;

/**
 * Buttons that G0-1, G0-3 and G0-9 share: registering with the UnifiedPush distributor, showing and exporting
 * the subscription for the sender tool, starting a numbered run and recording the sender's result line.
 */
final class PushActions {

    interface Run {
        void run(ItemHost host);
    }

    private PushActions() {
    }

    static TestAction of(String label, Run body) {
        return new TestAction() {
            @Override
            public String label() {
                return label;
            }

            @Override
            public void run(ItemHost host) {
                body.run(host);
            }
        };
    }

    /** Registration, subscription and state buttons, the same on every push item. */
    static List<TestAction> subscription() {
        List<TestAction> l = new ArrayList<>();
        l.add(of("A. Register with the UnifiedPush distributor", PushActions::register));
        l.add(of("B. Show the subscription (address and keys for the sender)", PushActions::show));
        l.add(of("C. Share the subscription as a file for the sender", PushActions::share));
        l.add(of("D. Check registration, notifications and battery state", PushActions::checkState));
        l.add(of("E. Allow notifications (Android 13 and later)", PushActions::allowNotifications));
        l.add(of("F. Unregister", PushActions::unregister));
        l.add(of("G. Switch the key source (connector / harness)", PushActions::switchKeySource));
        return l;
    }

    // --- registration --------------------------------------------------------------------------------------

    private static void register(ItemHost host) {
        Context c = host.activity();
        PushPrefs prefs = PushPrefs.get(c);
        if (!prefs.endpoint().isEmpty()) {
            host.status("already registered; use F to unregister first if you want a new subscription");
            return;
        }
        List<String> distributors = new ArrayList<>();
        for (String d : UnifiedPush.getDistributors(c)) {
            if (!d.equals(c.getPackageName())) {
                distributors.add(d);
            }
        }
        if (distributors.isEmpty()) {
            host.status("no UnifiedPush distributor is installed: install the ntfy app first (see the checklist)");
            return;
        }
        if (distributors.size() == 1) {
            doRegister(host, distributors.get(0));
            return;
        }
        new AlertDialog.Builder(host.activity()).setTitle("Which distributor?")
                .setItems(distributors.toArray(new String[0]), (d, which) -> doRegister(host, distributors.get(which)))
                .setNegativeButton("Cancel", null).show();
    }

    private static void doRegister(ItemHost host, String distributor) {
        Context c = host.activity();
        PushPrefs prefs = PushPrefs.get(c);
        UnifiedPush.saveDistributor(c, distributor);
        prefs.setDistributor(distributor);
        if (EncryptionAssessment.SOURCE_HARNESS.equals(prefs.keySource())) {
            prefs.generateHarnessKeys();
        }
        UnifiedPush.register(c, PushPrefs.INSTANCE, "Lyndrix G0 test", null, new HarnessKeyManager(c));
        host.status("registration requested from " + distributor + " with key source \"" + prefs.keySource()
                + "\"; the address arrives from the distributor in a moment (tap D to check)");
        PushLog.recordRegistration(c, "registration requested");
        host.remove("subscription.error");
    }

    private static void unregister(ItemHost host) {
        Context c = host.activity();
        PushPrefs prefs = PushPrefs.get(c);
        UnifiedPush.unregister(c, PushPrefs.INSTANCE, new HarnessKeyManager(c));
        prefs.clearEndpoint();
        PushLog.recordRegistration(c, "unregistered by the tester");
        host.status("unregistered; the keys of this subscription are deleted");
    }

    private static void switchKeySource(ItemHost host) {
        Context c = host.activity();
        PushPrefs prefs = PushPrefs.get(c);
        if (!prefs.endpoint().isEmpty()) {
            host.status("unregister first (F): the keys belong to the registration");
            return;
        }
        String next = EncryptionAssessment.SOURCE_CONNECTOR.equals(prefs.keySource())
                ? EncryptionAssessment.SOURCE_HARNESS : EncryptionAssessment.SOURCE_CONNECTOR;
        prefs.setKeySource(next);
        PushLog.recordRegistration(c, "key source switched");
        host.status("key source is now \"" + next + "\" (" + ("connector".equals(next)
                ? "the library's own keys and decryption: the product path"
                : "keys and decryption of this app's plain-Java RFC 8291 code") + "); register again with A");
    }

    // --- subscription ---------------------------------------------------------------------------------------

    private static Map<String, Object> subscription(Context c) {
        PushPrefs prefs = PushPrefs.get(c);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", "lyndrix-g0-subscription-1");
        m.put("endpoint", prefs.endpoint());
        m.put("p256dh", prefs.publicKeyB64());
        m.put("auth", prefs.authB64());
        m.put("key_source", prefs.keySource());
        m.put("created_at_epoch_ms", prefs.registeredAt());
        return m;
    }

    private static void show(ItemHost host) {
        Context c = host.activity();
        PushPrefs prefs = PushPrefs.get(c);
        if (prefs.endpoint().isEmpty()) {
            host.status("not registered yet (A), or the distributor has not answered");
            return;
        }
        TextView t = new TextView(c);
        t.setTextIsSelectable(true);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        int pad = (int) (16 * c.getResources().getDisplayMetrics().density);
        t.setPadding(pad, pad, pad, pad);
        t.setText("endpoint:\n" + prefs.endpoint() + "\n\np256dh (receiver public key):\n" + prefs.publicKeyB64()
                + "\n\nauth (secret):\n" + prefs.authB64() + "\n\nkey source: " + prefs.keySource()
                + "\n\nThese belong to a throwaway test subscription. The auth secret and the address are secrets: "
                + "give them only to whoever runs the sender tool.");
        new AlertDialog.Builder(host.activity()).setTitle("Subscription").setView(t)
                .setPositiveButton("Close", null).show();
    }

    private static void share(ItemHost host) {
        Context c = host.activity();
        if (PushPrefs.get(c).endpoint().isEmpty()) {
            host.status("not registered yet (A), or the distributor has not answered");
            return;
        }
        try {
            File dir = new File(c.getFilesDir(), "g0-reports");
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IOException("cannot create " + dir);
            }
            File f = new File(dir, "g0-subscription.json");
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(Json.write(subscription(c)).getBytes(StandardCharsets.UTF_8));
            }
            Uri u = FileProvider.getUriForFile(c, c.getPackageName() + ".g0share", f);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("application/json");
            send.putExtra(Intent.EXTRA_STREAM, u);
            send.putExtra(Intent.EXTRA_SUBJECT, "Lyndrix G0 push subscription (secret, throwaway)");
            send.setClipData(ClipData.newRawUri("G0 subscription", u));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            c.startActivity(Intent.createChooser(send, "Send the subscription to the sender's computer"));
            host.status("subscription file written (g0-subscription.json); share it only with the person running the sender");
        } catch (IOException | RuntimeException e) {
            host.status("could not share: " + e.getMessage());
        }
    }

    private static void allowNotifications(ItemHost host) {
        if (Build.VERSION.SDK_INT < 33) {
            host.status("nothing to allow on this Android version (notifications are on unless switched off in settings): "
                    + NotificationManagerCompat.from(host.activity()).areNotificationsEnabled());
            return;
        }
        host.requestPermission(Manifest.permission.POST_NOTIFICATIONS,
                granted -> host.status("notification permission " + (granted ? "granted" : "refused")));
    }

    private static void checkState(ItemHost host) {
        Activity a = host.activity();
        PushPrefs prefs = PushPrefs.get(a);
        PowerManager pm = (PowerManager) a.getSystemService(Context.POWER_SERVICE);
        List<ItemRecord.Measurement> ms = new ArrayList<>();
        ms.add(new ItemRecord.Measurement("state.key_source", prefs.keySource()));
        ms.add(new ItemRecord.Measurement("state.registered", String.valueOf(!prefs.endpoint().isEmpty())));
        String ack = UnifiedPush.getAckDistributor(a);
        ms.add(new ItemRecord.Measurement("state.distributor_acknowledged", ack == null ? "none" : ack));
        ms.add(new ItemRecord.Measurement("state.notifications_enabled",
                String.valueOf(NotificationManagerCompat.from(a).areNotificationsEnabled())));
        ms.add(new ItemRecord.Measurement("state.battery_optimisation_off_for_test_app",
                String.valueOf(pm != null && pm.isIgnoringBatteryOptimizations(a.getPackageName()))));
        String dist = prefs.distributor();
        ms.add(new ItemRecord.Measurement("state.battery_optimisation_off_for_distributor",
                dist.isEmpty() ? "unknown (no distributor chosen)"
                        : String.valueOf(pm != null && pm.isIgnoringBatteryOptimizations(dist))));
        ms.add(new ItemRecord.Measurement("state.checked_at_epoch_ms", String.valueOf(System.currentTimeMillis())));
        host.putAll(ms);
        host.status("registered: " + !prefs.endpoint().isEmpty() + ", distributor: " + (ack == null ? "none" : ack)
                + ", key source: " + prefs.keySource());
    }

    // --- runs and sender summaries ------------------------------------------------------------------------------

    /** Starts a numbered run: messages that arrive from now on belong to it. */
    static TestAction newRun(String itemId) {
        return of("1. Start a new run (press before you run the sender)", host -> {
            Context c = host.activity();
            int n = PushPrefs.get(c).newSession(itemId);
            host.put("session." + n + ".started", de.famfeser.lyndrix.g0.report.ReportWriter.iso(System.currentTimeMillis())
                    + " key source " + PushPrefs.get(c).keySource());
            PushLog.reevaluate(G0Store.get(c).record(itemId), System.currentTimeMillis());
            host.commit();
            host.status("run " + n + " started; run the sender now, then record its last line (button 2)");
        });
    }

    /** The tester pastes the sender's G0-RESULT line; it binds to the current run. */
    static TestAction senderLine(String itemId, String... required) {
        return senderLineButton("2. Record the sender's result line", itemId, required);
    }

    static TestAction senderLineButton(String label, String itemId, String... required) {
        return of(label, host -> host.askText("Sender result line",
                "Paste the last line the sender printed (it starts with G0-RESULT), or type it: G0-RESULT item="
                        + itemId + " run=<run id> sent=<count>", text -> {
                    SenderSummary s = SenderSummary.parse(text);
                    for (String key : required) {
                        if (s != null && s.get(key).isEmpty()) {
                            host.status("the line has no " + key + "= (the run id and the number of messages sent are "
                                    + "needed to count lost wakes)");
                            return;
                        }
                    }
                    if (s == null || !itemId.equals(s.item())) {
                        host.status("that is not a " + itemId + " result line (it must start with G0-RESULT item="
                                + itemId + ")");
                        return;
                    }
                    int session = PushPrefs.get(host.activity()).session(itemId);
                    if (session == 0) {
                        host.status("start a run first (button 1)");
                        return;
                    }
                    host.put("sender.session." + session, s.line());
                    PushLog.reevaluate(G0Store.get(host.activity()).record(itemId), System.currentTimeMillis());
                    host.commit();
                    host.status("sender line recorded for run " + session);
                }));
    }

    static void openBatterySettings(ItemHost host) {
        try {
            host.activity().startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (RuntimeException e) {
            host.status("the settings screen could not be opened: " + e.getMessage());
        }
    }
}
