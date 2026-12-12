package de.famfeser.lyndrix.g0.items;

import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.List;

/** The list of G0 items in design order. Items without a test here are shown as "not in this build". */
public final class G0Items {

    private static final List<G0Item> ITEMS = new ArrayList<>();

    static {
        ITEMS.add(new PushWake1Item());
        ITEMS.add(new G0Item.NotInBuild("G0-2", "Location service start from a push",
                "Foreground service for location started from the background, tap-to-share, background location."));
        ITEMS.add(new PushCrypto3Item());
        ITEMS.add(new G0Item.NotInBuild("G0-4", "Assistant role listing (a to f)",
                "Digital-assistant list behaviour with runtime-enabled components, settings intent, keyguard observation."));
        ITEMS.add(new G0Item.NotInBuild("G0-5", "Microphone from the remote-loaded UI",
                "getUserMedia, AudioWorklet and audio focus in the page loaded from the server."));
        ITEMS.add(new G0Item.NotInBuild("G0-6", "Wi-Fi name, activity and step permissions",
                "Permission sets on Android 13 and 14 and the activity and step APIs without Play Services."));
        ITEMS.add(new Crypto7Item());
        ITEMS.add(new Backup8Item());
        ITEMS.add(new PublishRights9Item());
        ITEMS.add(new Framework10Item());
        ITEMS.add(new G0Item.NotInBuild("G0-11", "Background answers and periodic reports",
                "Idle mode, Doze, the 15-minute floor of periodic work and background sensor access."));
        ITEMS.add(new Speech12Item());
        ITEMS.add(new Presence13Item());
        ITEMS.add(new G0Item.NotInBuild("G0-14", "Assist entry over the keyguard",
                "Native unlock screen and locked-voice screen with voice_when_locked off and on."));
    }

    private G0Items() {
    }

    public static List<G0Item> all() {
        return ITEMS;
    }

    public static G0Item byId(String id) {
        for (G0Item i : ITEMS) {
            if (i.id().equals(id)) {
                return i;
            }
        }
        return null;
    }

    /** Fresh, empty records in list order (the store fills them from disk). */
    public static List<ItemRecord> templates() {
        List<ItemRecord> out = new ArrayList<>();
        for (G0Item i : ITEMS) {
            ItemRecord r = new ItemRecord(i.id(), i.title());
            if (!i.inBuild()) {
                r.setVerdict(Verdict.NOT_IN_BUILD, 0);
            }
            r.setDecisionOnly(!i.hasVerdict());
            out.add(r);
        }
        return out;
    }
}
