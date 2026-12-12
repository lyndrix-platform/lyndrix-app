package de.famfeser.lyndrix.g0.items;

import android.content.Context;
import android.os.PowerManager;
import de.famfeser.lyndrix.g0.G0Store;
import de.famfeser.lyndrix.g0.push.ClockOffset;
import de.famfeser.lyndrix.g0.push.PushLog;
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
 * fetch" took. A night is one run: the tester starts it in the evening (the phone measures its clock against the
 * server) and closes it in the morning (again); the sender's result line says how many messages were sent. The
 * verdict rule is {@link WakeAssessment}.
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
                + "optimisation state of this app AND of the distributor, the app's standby bucket, the process "
                + "state, the minutes since the last screen-off, the priority the sender used, and the planned "
                + "state you declared. After a wake the app makes one small HTTPS request to the push server "
                + "(its health address): wake-to-fetch is the time from the sender's stamp to the end of that "
                + "request, with the measured clock difference between phone and sender removed.\n\n"
                + "A night is one run. In the evening you start it (button 1): the phone measures its clock against "
                + "the server's. In the morning you close it (button 4): the phone measures again. The sender "
                + "measures its own clock the same way and prints how many messages it sent; you record that line "
                + "(button 5), so wakes that never arrived are counted. A night without that line, or whose clocks "
                + "are unknown or drifted by more than " + (WakeAssessment.MAX_CLOCK_DRIFT_MS / 1000) + " s, cannot "
                + "pass.\n\n"
                + "How the result is judged: the judged condition is screen off for at least "
                + WakeAssessment.MIN_IDLE_MINUTES + " minutes (counted from the last screen-off the app saw), not "
                + "charging, battery optimisation off for this app and the distributor. It needs at least "
                + WakeAssessment.MIN_WAKES + " wakes over at least " + WakeAssessment.MIN_NIGHTS + " nights. As a "
                + "harness rule (the design gives no number) at least " + WakeAssessment.MIN_DOZE_WAKES + " wakes must "
                + "have been received while the phone reported Doze, and the p95 of those must also be "
                + (WakeAssessment.P95_LIMIT_MS / 1000) + " s or less; with fewer the result is \"changed: not enough "
                + "wakes in Doze to judge\". The same without the exemption is measured too "
                + "(the design asks for the trials but names " + WakeAssessment.NO_THRESHOLD + "); screen on, "
                + "charging and short screen-off waits are reported only (" + WakeAssessment.NO_THRESHOLD + "). A "
                + "night in which nothing arrived although the sender sent is a failure of its condition.";
    }

    @Override
    public String steps() {
        return "Setup, once: A. Register, then B or C to give the subscription to whoever runs the sender, D to "
                + "check the state. Install the distributor (ntfy) first and add the test server's read-only login "
                + "in it.\n"
                + "Each night (four in all: two with the battery exemption for this app AND the distributor, two "
                + "without):\n"
                + "1. Evening: set the exemption for tonight (button 3 opens the system list), tap 2 once to say "
                + "which app state you plan to leave it in, then tap 1 \"Start a night\" LAST (it measures the "
                + "clock and notes the exemptions), lock the phone, unplug it, put it down.\n"
                + "2. The sender runs with a start delay of at least 30 minutes.\n"
                + "3. Morning: open this item, tap 4 \"Close the night\" (second clock measurement), then 5 to "
                + "record the sender's last line. Read the numbers in the measurements below.\n"
                + "Do the closing and recording before the next evening's start.";
    }

    @Override
    public String limits() {
        return "Wake-to-fetch here ends at a request to the push server, not to the Lyndrix backend, so the "
                + "backend's share is not measured. The clock correction is as good as the Date header of the "
                + "server allows (the phone waits for the server's second to change, which pins the offset to a "
                + "few tens of milliseconds); a night with an unknown or drifting offset is invalid. Doze is not "
                + "forced: the item only shows that it was in effect (isDeviceIdleMode true at receipt) for some "
                + "wakes. The app sees screen-off and screen-on events only while its process lives; a screen-on "
                + "while it was dead leaves no trace except the state of the messages that follow. The distributor "
                + "is a third-party app with its own battery settings; the OEM's own task killer (on Samsung \"deep "
                + "sleeping apps\") is not modelled, but a night with nothing received is reported as such. The app "
                + "state is a plan you declared before locking, not an observation (the observed process state is "
                + "recorded per message). One phone, one network, one server: the result is a measurement of this "
                + "setup, not a guarantee.";
    }

    @Override
    public List<TestAction> actions() {
        List<TestAction> l = new ArrayList<>(PushActions.subscription());
        l.add(PushActions.of("1. Start a night (evening, last step before locking)", this::startNight));
        l.add(PushActions.of("2. Plan the app state you leave it in", this::declare));
        l.add(PushActions.of("3. Open the system's battery optimisation list", PushActions::openBatterySettings));
        l.add(PushActions.of("4. Close the night (morning: measure the clock again)", this::closeNight));
        l.add(PushActions.senderLineButton("5. Record the sender's result line", "G0-1", "run", "sent"));
        l.add(PushActions.of("6. Show this phone's clock", this::clock));
        return l;
    }

    private void startNight(ItemHost host) {
        Context c = host.activity();
        PushPrefs prefs = PushPrefs.get(c);
        PushLog.watchScreen(c);
        long now = System.currentTimeMillis();
        int n = prefs.newSession("G0-1");
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        int app = pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName()) ? 1 : 0;
        String dist = prefs.distributor();
        int distEx = dist.isEmpty() || pm == null ? -1 : pm.isIgnoringBatteryOptimizations(dist) ? 1 : 0;
        String p = "session." + n + ".";
        host.put(p + "started", ReportWriter.iso(now) + "; key source " + prefs.keySource() + "; planned state "
                + prefs.declaredState());
        host.put(p + "exempt_app", String.valueOf(app));
        host.put(p + "exempt_dist", String.valueOf(distEx));
        host.put(p + "night", PushLog.nightOf(now));
        host.status("night " + n + " started; measuring the phone's clock against the server (a few seconds) ...");
        measure(host, n, "start");
    }

    private void closeNight(ItemHost host) {
        int n = PushPrefs.get(host.activity()).session("G0-1");
        if (n == 0) {
            host.status("no night has been started");
            return;
        }
        host.status("measuring the phone's clock against the server (a few seconds) ...");
        measure(host, n, "end");
    }

    private void measure(ItemHost host, int night, String when) {
        Context c = host.activity();
        new Thread(() -> {
            ClockOffset.Estimate e = PushLog.measureClock(c);
            String p = "session." + night + ".";
            host.put(p + "clock_phone_" + when + "_ms", e == null ? "unknown" : String.valueOf(e.offsetMs));
            host.put(p + "clock_phone_" + when + "_uncertainty_ms", e == null ? "unknown" : String.valueOf(e.uncertaintyMs));
            host.runOnMain(() -> {
                PushLog.reevaluate(G0Store.get(c).record("G0-1"), System.currentTimeMillis());
                host.commit();
            });
            host.status(e == null
                    ? "the phone's clock could not be measured (server unreachable or no usable answer): the night is "
                            + "invalid until it is measured, tap again with the server reachable"
                    : (when.equals("start") ? "night " + night + " started: clock measured (phone minus server "
                            + e.offsetMs + " ms). Lock the phone now, unplug it and leave it alone."
                            : "night " + night + " closed: clock measured (phone minus server " + e.offsetMs
                            + " ms). Now record the sender's line (button 5)."));
        }, "g0-clock").start();
    }

    private void declare(ItemHost host) {
        new androidx.appcompat.app.AlertDialog.Builder(host.activity()).setTitle("State you plan to leave the app in")
                .setItems(STATES, (d, which) -> {
                    PushPrefs.get(host.activity()).setDeclaredState(STATES[which]);
                    host.put("planned_state", STATES[which]);
                    host.status("planned: " + STATES[which] + " (a plan, not an observation)");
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
