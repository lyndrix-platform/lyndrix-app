package de.famfeser.lyndrix.g0.items;

import java.util.ArrayList;
import java.util.List;

/**
 * G0-9: who can publish to a push topic. The sender tool tries four cases against a throwaway server; this item
 * shows what arrived. The verdict rule is {@link de.famfeser.lyndrix.g0.push.PublishAssessment}.
 */
final class PublishRights9Item extends G0Item {

    PublishRights9Item() {
        super("G0-9", "Who can publish to push topics");
    }

    @Override
    public boolean autoRefresh() {
        return true;
    }

    @Override
    public String description() {
        return "Design: ntfy publish rights. The core publishes with its own token, anonymous publishing is "
                + "denied, and UnifiedPush delivery still works. Pass: delivery works. Fail consequence: accept "
                + "anonymous publishing to push topics and state it (ADR-0003). The test server is a throwaway "
                + "server with authentication on a development host, never the production server.\n\n"
                + "This item shows the subscription (topic address and keys) for the sender tool. The sender then "
                + "tries four cases against the throwaway server: publish with the server token, publish "
                + "anonymously, publish with a wrong token, and subscribe anonymously to the topic. Every message "
                + "it manages to publish is encrypted for this phone and labelled with its case, so this item "
                + "records exactly which cases arrived. The sender prints the server's answer for every case in "
                + "its last line, which you record here: arrivals and answers together decide.";
    }

    @Override
    public String steps() {
        return "Setup: A. Register, B or C to give the subscription to whoever runs the sender. The distributor "
                + "(ntfy) must be able to read the topic: it needs the read-only user of the throwaway server.\n"
                + "1. Tap 1 \"Start a new run\" before the sender runs.\n"
                + "2. The sender runs its four cases (about 15 seconds).\n"
                + "3. Tap 2 and paste the sender's last line (G0-RESULT item=G0-9 ...).\n"
                + "4. Read \"arrived.*\" in the measurements: only \"token\" may be true.\n"
                + "5. Optional: the supervisor switches the server to anonymous write access (the documented "
                + "UnifiedPush setup) and the run is repeated; the cases then show what that changes.";
    }

    @Override
    public String limits() {
        return "It shows the behaviour of one throwaway server version with one access setup; a production server "
                + "with another proxy, a different version or other rules can behave differently. The phone "
                + "cannot see a message that never arrived, which is why the sender's own statuses are part of the "
                + "rule. An arrival is read as \"accepted and relayed\"; a missing arrival only counts as a "
                + "denial together with a 401 or 403 from the server. Rate limits of the server can mask a case "
                + "(status 429); the item then stays \"not run\".";
    }

    @Override
    public List<TestAction> actions() {
        List<TestAction> l = new ArrayList<>(PushActions.subscription());
        l.add(PushActions.newRun("G0-9"));
        l.add(PushActions.senderLine("G0-9"));
        return l;
    }
}
