package de.famfeser.lyndrix.g0.push;

import android.content.Context;
import org.unifiedpush.android.connector.data.PushMessage;

/**
 * What the harness does with one message the connector handed over: classify it, record the phone's state, act the
 * way the product would (show a notification, fetch after a wake) and build the event. Runs on the receiver's worker
 * thread; the receiver stores the event on the main thread once the connector has finished (see
 * {@link G0PushReceiver}), so that what the receiver did with an undecryptable message can be measured around the
 * whole connector call.
 */
final class PushIntake {

    /** An event waiting to be stored, and the item it belongs to. */
    static final class Pending {
        final String item;
        final PushEvent event;

        Pending(String item, PushEvent event) {
            this.item = item;
            this.event = event;
        }

        boolean undecryptable() {
            return "undecryptable".equals(event.get("outcome"));
        }
    }

    private static final ThreadLocal<Pending> PENDING = new ThreadLocal<>();

    private PushIntake() {
    }

    static Pending takePending() {
        Pending p = PENDING.get();
        PENDING.remove();
        return p;
    }

    static void handle(Context c, long receivedAt, PushMessage message, RawCapture.Raw raw) {
        Context app = c.getApplicationContext();
        PushPrefs prefs = PushPrefs.get(app);
        PushEvent ev = new PushEvent().put("t", receivedAt).put("session", 0)
                .put("key_source", raw.keySource.isEmpty() ? prefs.keySource() : raw.keySource)
                .put("raw_len", raw.length > 0 ? raw.length : message.getContent().length)
                .put("raw_sha", raw.sha256Prefix).put("decrypt_ms", raw.decryptMs);
        String item;
        if (!message.getDecrypted()) {
            // The connector could not open it. What the receiver then does is measured by the receiver around the
            // connector call (acted_notification, acted_fetch); nothing is assumed here.
            ev.put("outcome", "undecryptable").put("error", raw.error).put("plain_len", 0);
            item = itemForUndecryptable(prefs);
        } else {
            PushPayload p = PushPayload.parse(message.getContent());
            ev.put("plain_len", message.getContent().length);
            if (p == null) {
                ev.put("outcome", "unparsed");
                item = itemForUndecryptable(prefs);
            } else {
                ev.put("outcome", "decrypted").put("kind", p.kind).put("run", p.run).put("seq", p.seq)
                        .put("total", p.total).put("sent", p.sentAtMs).put("prio", p.priority).put("label", p.label);
                item = itemOf(p.kind);
                if (PushPayload.KIND_TIMING.equals(p.kind) || PushPayload.KIND_WAKE.equals(p.kind)) {
                    SystemSnapshot.into(app, ev, receivedAt);
                    ev.put("fetch_started", true);
                    Fetcher.Outcome f = Fetcher.get(prefs.fetchUrl());
                    ev.put("fetch", f.ok ? "ok" : "failed").put("fetch_done", f.doneAtMs).put("fetch_ms", f.durationMs)
                            .put("fetch_error", f.error);
                } else if (PushPayload.KIND_NOTIFICATION.equals(p.kind)) {
                    PushNotifier.Outcome n = PushNotifier.show(app, p.seq, p.label, p.text);
                    ev.put("notif", n.shown ? "shown" : "not_shown").put("notif_text_ok", n.textOk)
                            .put("notif_reason", n.reason);
                }
            }
        }
        if (PushLog.G0_1.equals(item) || PushLog.G0_3.equals(item) || PushLog.G0_9.equals(item)) {
            ev.put("session", prefs.session(item));
        }
        PENDING.set(new Pending(item, ev));
    }

    static String itemOf(String kind) {
        switch (kind) {
            case PushPayload.KIND_TIMING:
                return PushLog.G0_1;
            case PushPayload.KIND_RIGHTS:
                return PushLog.G0_9;
            default:
                return PushLog.G0_3;
        }
    }

    /**
     * Messages that cannot be read belong to the encryption item, except during a timing night, where a broken
     * message is evidence about that night. They never land in the log of a rights run (the sender of that run sends
     * no garbage).
     */
    static String itemForUndecryptable(PushPrefs prefs) {
        return PushLog.G0_1.equals(prefs.activeItem()) ? PushLog.G0_1 : PushLog.G0_3;
    }
}
