package de.famfeser.lyndrix.g0.items;

import android.os.Build;
import de.famfeser.lyndrix.BuildConfig;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * G0-10: the framework line decision. The item records the versions this build was made with and gives the
 * supervisor a place to write the decision. There is no pass rule: the design asks for a decision.
 */
final class Framework10Item extends G0Item {

    Framework10Item() {
        super("G0-10", "App framework version decision");
    }

    @Override
    public boolean hasVerdict() {
        return false;
    }

    @Override
    public String description() {
        return "Design: decide between staying on the Capacitor 7.x line with a risk note, or moving to a patched "
                + "release (8.3.9, 8.7.0 or 9.2.0) with a trusted origin. This item records what this build is made "
                + "of and holds the decision, which the supervisor takes. It has no pass rule and no measured result.";
    }

    @Override
    public String steps() {
        return "1. Tap 1 \"Record the versions of this build\".\n"
                + "2. The supervisor reads the list below and the notes of the other items, takes the decision and "
                + "types it with button 2 (stay on 7.x with a risk note, or move to which patched release, and why).\n"
                + "3. The decision and the versions go into the report.";
    }

    @Override
    public String limits() {
        return "The versions are read from the build (package files and Gradle), not from the installed libraries at "
                + "run time; a value shown as unknown could not be read when the app was built. The item does not "
                + "assess any vulnerability: that judgement, and the decision, belong to the supervisor.";
    }

    @Override
    public List<TestAction> actions() {
        return Arrays.asList(
                PushActions.of("1. Record the versions of this build", this::record),
                PushActions.of("2. Write the decision (supervisor)", host -> host.askText("Decision",
                        "Decided by the supervisor: which line and why", text -> {
                            host.put("decision.text", text);
                            host.put("decision.decided_by", "the supervisor (as typed by the tester)");
                            host.status("decision recorded");
                        })));
    }

    private void record(ItemHost host) {
        List<de.famfeser.lyndrix.g0.report.ItemRecord.Measurement> ms = new ArrayList<>();
        for (String part : BuildConfig.G0_FRAMEWORK.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                ms.add(new de.famfeser.lyndrix.g0.report.ItemRecord.Measurement("build." + part.substring(0, eq).trim(),
                        part.substring(eq + 1).trim()));
            }
        }
        ms.add(new de.famfeser.lyndrix.g0.report.ItemRecord.Measurement("device.sdk_int", String.valueOf(Build.VERSION.SDK_INT)));
        ms.add(new de.famfeser.lyndrix.g0.report.ItemRecord.Measurement("build.version_name", BuildConfig.VERSION_NAME));
        host.putAll(ms);
        host.status("versions recorded");
    }
}
