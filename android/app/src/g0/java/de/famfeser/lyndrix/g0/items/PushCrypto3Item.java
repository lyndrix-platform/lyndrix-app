package de.famfeser.lyndrix.g0.items;

import de.famfeser.lyndrix.g0.G0Store;
import de.famfeser.lyndrix.g0.push.PushLog;
import de.famfeser.lyndrix.g0.push.Rfc8291;
import de.famfeser.lyndrix.g0.push.Rfc8291Vectors;
import java.util.ArrayList;
import java.util.List;

/**
 * G0-3: RFC 8291 encrypted messages end to end: notifications and wakes, through the relay and the
 * distributor, decrypted natively; what arrives raw, how large a message can be, what happens to garbage.
 * The verdict rule is {@link de.famfeser.lyndrix.g0.push.EncryptionAssessment}.
 */
final class PushCrypto3Item extends G0Item {

    PushCrypto3Item() {
        super("G0-3", "Encrypted push end to end");
    }

    @Override
    public boolean autoRefresh() {
        return true;
    }

    @Override
    public String description() {
        return "Design: encrypted messages end to end, notifications and wakes: server-side RFC 8291 encryption, "
                + "the ntfy relay of a binary body, connector 3.x decryption and display; an undecryptable message "
                + "is dropped. Pass: the notification shows the decrypted text; the wake triggers a fetch; garbage "
                + "is dropped. Fail consequence: wake-then-fetch for notifications and a revisit of ADR-0003.\n\n"
                + "This item generates or receives the subscription keys (key source below), shows them for the "
                + "sender tool, and receives what the sender sends: a notification, a wake, messages of growing "
                + "size up to the RFC limit of " + Rfc8291.MAX_PLAINTEXT + " bytes of plaintext (4096 bytes of body), "
                + "and garbage (random bytes, a flipped byte, a message for another key). For every message it "
                + "records the bytes as delivered (length and a hash prefix, taken before decryption), whether and "
                + "how fast they decrypted, and what the app did: a notification is shown and then looked up in "
                + "the system's list of active notifications; a wake starts an HTTPS fetch; an undecryptable "
                + "message must do nothing.\n\n"
                + "Key source \"connector\" uses the library's own keys and decryption (the path the product takes, "
                + "connector 3.x); \"harness\" uses keys and decryption of this app's own plain-Java RFC 8291 code. "
                + "Only a complete run with the connector keys can pass. If the bytes the relay delivers were "
                + "changed, decryption fails (the authentication tag covers everything), so a decrypted message "
                + "proves its bytes arrived unchanged; for garbage the length and hash prefix are in the record "
                + "to compare with the sender's printout.";
    }

    @Override
    public String steps() {
        return "Setup: A. Register (key source connector first), B or C to give the subscription to whoever runs the "
                + "sender, E to allow notifications.\n"
                + "1. Tap 1 \"Start a new run\" before the sender runs.\n"
                + "2. The sender sends its set (notification, wake, sizes, garbage). Watch for the notification.\n"
                + "3. When the sender has finished, tap 2 and paste its last line (G0-RESULT ...).\n"
                + "4. Tap 3 once: the RFC 8291 example is run on this phone's own crypto.\n"
                + "5. Do the same again with the other key source: F unregister, G switch, A register, then "
                + "steps 1 to 3 with the new subscription.\n"
                + "6. Write in the notes what you saw on the screen (was the notification text right?).";
    }

    @Override
    public String limits() {
        return "The product will use a PushService subclass of the connector; this harness uses the connector's "
                + "receiver hook with its own key manager so that the raw bytes can be seen, so the service wiring "
                + "of the product is not exercised. The notification check proves that the system lists a "
                + "notification with the decrypted text, not how it looks on the lock screen. Whether garbage "
                + "reaches the app at all depends on the relay and the distributor; if none arrives the item says "
                + "so and stays partial. The \"fetch\" is the same stand-in request as in G0-1. The messages are "
                + "ones the sender tool makes; they are not the device-bridge plugin's own encryption.";
    }

    @Override
    public List<TestAction> actions() {
        List<TestAction> l = new ArrayList<>(PushActions.subscription());
        l.add(PushActions.newRun("G0-3"));
        l.add(PushActions.senderLine("G0-3"));
        l.add(PushActions.of("3. Run the RFC 8291 example on this phone", this::knownAnswer));
        return l;
    }

    private void knownAnswer(ItemHost host) {
        String result = Rfc8291Vectors.check();
        host.put("check.rfc8291_known_answer", result.isEmpty() ? "ok" : result);
        PushLog.reevaluate(G0Store.get(host.activity()).record("G0-3"), System.currentTimeMillis());
        host.commit();
        host.status(result.isEmpty() ? "the RFC 8291 section 5 example encrypts and decrypts as printed in the RFC"
                : "known-answer check failed: " + result);
    }
}
