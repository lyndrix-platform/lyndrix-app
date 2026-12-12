package de.famfeser.lyndrix.g0.items;

import android.content.Context;
import android.os.PowerManager;
import de.famfeser.lyndrix.g0.push.PushPrefs;
import de.famfeser.lyndrix.g0.push.WakeAssessment;
import de.famfeser.lyndrix.g0.report.ReportWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * G0-1: UnifiedPush wake under Doze. The harness registers with the distributor, receives the sender's timing
 * messages, and for every message records the phone's power and process state and how long the "wake, then
 * fetch" took. The verdict rule is {@link WakeAssessment}.
 */
final class PushWake1Item extends G0Item {

    private static final String[] STATES = {
        "foreground (the app is open)", "background (left with Home)", "swiped away from recents",
        "after a reboot, app not opened", "other (say what in the notes)"
    };

    PushWake1Item() {
        super("G0-1", "Push wake under Doze");
    }

    @Override
    public boolean autoRefresh() {
        return true;
    }

    @Override
    public String description() {
        return "Design: a UnifiedPush/ntfy wake with the screen off for 30 minutes or more, with and without "
                + "battery-optimisation exemption, at least 30 wakes over two nights per condition. Pass: p95 "
                + "wake-to-fetch " + (WakeAssessment.P95_LIMIT_MS / 1000) + " s or less with exemption. Fail "
                + "consequence: revisit FCM.\n\n"
                + "This item registers with the UnifiedPush distributor, shows the address and keys for the sender "
                + "tool, and records every message the sender stamps with its clock: sent-at, received-at, whether "
                + "the screen was on, whether the phone was in Doze (isDeviceIdleMode), charging, the battery "
                + "optimisation state of this app and of the distributor, the app's standby bucket, the process "
                + "state, the minutes since you started the idle phase, the priority the sender used, and the "
                + "state you declared. After a wake the app makes one small HTTPS request to the push server "
                + "(its health address): wake-to-fetch is the time from the sender's stamp to the end of that "
                + "request.\n\n"
                + "How the result is judged: the judged condition is screen off, not charging, at least "
                + WakeAssessment.MIN_IDLE_MINUTES + " minutes after you pressed \"Start the idle phase\" without "
                + "opening this app again, battery optimisation off for this app. It needs at least "
                + WakeAssessment.MIN_WAKES + " wakes over at least " + WakeAssessment.MIN_NIGHTS + " nights, and at "
                + "least one of them received while the phone reported Doze. The same without the exemption is "
                + "measured too (the design asks for the trials but names " + WakeAssessment.NO_THRESHOLD
                + "); screen on and short screen-off waits are reported only (" + WakeAssessment.NO_THRESHOLD
                + "). A wake that never arrived or whose fetch failed counts as \"never\".";
    }

    @Override
    public String steps() {
        return "Setup, once: A. Register, then B or C to give the subscription to whoever runs the sender, D to "
                + "check the state. Install the distributor (ntfy) first and, if the throwaway server needs a "
                + "login, add its read-only user in the distributor.\n"
                + "Each run:\n"
                + "1. Tap 1 \"Start the idle phase\", then lock the phone, unplug it, put it down and do not touch "
                + "it. The sender is started with a start delay of at least 30 minutes.\n"
                + "2. Tap 2 once to declare the app state you left the app in.\n"
                + "3. Next morning read the numbers in the measurements below, tap D, and write what you did in the "
                + "notes (which night, battery optimisation on or off for the app).\n"
                + "Two nights with the app's battery optimisation off (tap 3 to open the system list) and two "
                + "nights with it on (the default).";
    }

    @Override
    public String limits() {
        return "Wake-to-fetch here ends at a request to the push server, not to the Lyndrix backend, so the "
                + "backend's share is not measured. The delay depends on the sender's and the phone's clocks being "
                + "right (a wake that arrives before it was sent invalidates the run). Doze is not forced: the "
                + "item only shows that it was in effect (isDeviceIdleMode true at receipt) for some wakes. The "
                + "distributor is a third-party app with its own battery settings; the OEM's own task killer "
                + "(on Samsung \"deep sleeping apps\") is not modelled. Messages sent with the screen on are a "
                + "baseline, not Doze. \"Swiped away\" and \"after reboot\" are your declaration; the app can "
                + "only see that its process was young when a message arrived. One phone, one network, one "
                + "server: the result is a measurement of this setup, not a guarantee.";
    }

    @Override
    public List<TestAction> actions() {
        List<TestAction> l = new ArrayList<>(PushActions.subscription());
        l.add(PushActions.of("1. Start the idle phase (then lock the phone)", this::startIdle));
        l.add(PushActions.of("2. Declare the state you left the app in", this::declare));
        l.add(PushActions.of("3. Open the system's battery optimisation list", PushActions::openBatterySettings));
        l.add(PushActions.of("4. Show this phone's clock (compare with the sender's)", this::clock));
        return l;
    }

    private void startIdle(ItemHost host) {
        Context c = host.activity();
        PushPrefs prefs = PushPrefs.get(c);
        long now = System.currentTimeMillis();
        prefs.startIdlePhase(now);
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        int n = prefs.nextCounter("G0-1.phase");
        host.put("idle_phase." + n, "started " + ReportWriter.iso(now) + "; battery optimisation off for the test app: "
                + (pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName())) + "; key source "
                + prefs.keySource() + "; declared state " + prefs.declaredState());
        host.status("idle phase " + n + " started: lock the phone now and leave it alone. Opening this app again ends "
                + "the phase (the wakes after that are not counted as idle).");
    }

    private void declare(ItemHost host) {
        new androidx.appcompat.app.AlertDialog.Builder(host.activity()).setTitle("State of the app now")
                .setItems(STATES, (d, which) -> {
                    PushPrefs.get(host.activity()).setDeclaredState(STATES[which]);
                    host.put("declared_state", STATES[which]);
                    host.status("declared: " + STATES[which]);
                }).setNegativeButton("Cancel", null).show();
    }

    private void clock(ItemHost host) {
        long now = System.currentTimeMillis();
        String s = String.format(Locale.ROOT, "%s (%d ms since the epoch, zone %s)", ReportWriter.iso(now), now,
                TimeZone.getDefault().getID());
        host.put("clock.phone_utc_last_check", s);
        host.status("phone clock: " + s);
    }
}
