package de.famfeser.lyndrix.g0.push;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import org.unifiedpush.android.connector.data.PushMessage;

/**
 * What the harness does with one message the connector handed over: classify it, record the phone's state,
 * act the way the product would (show a notification, fetch after a wake) and store the event. Runs on the
 * receiver's worker thread; the store is written on the main thread.
 */
final class PushIntake {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private PushIntake() {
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
            // The connector could not open it: it must be dropped, not acted on.
            ev.put("outcome", "undecryptable").put("acted", false).put("error", raw.error)
                    .put("plain_len", 0);
            item = prefs.activeItem();
        } else {
            PushPayload p = PushPayload.parse(message.getContent());
            ev.put("plain_len", message.getContent().length);
            if (p == null) {
                ev.put("outcome", "unparsed");
                item = prefs.activeItem();
            } else {
                ev.put("outcome", "decrypted").put("kind", p.kind).put("run", p.run).put("seq", p.seq)
                        .put("total", p.total).put("sent", p.sentAtMs).put("prio", p.priority).put("label", p.label);
                item = itemOf(p.kind, prefs);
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
        if ("G0-3".equals(item) || "G0-9".equals(item)) {
            ev.put("session", prefs.session(item));
        }
        final String target = item;
        MAIN.post(() -> PushLog.append(app, target, ev));
    }

    static String itemOf(String kind, PushPrefs prefs) {
        switch (kind) {
            case PushPayload.KIND_TIMING:
                return "G0-1";
            case PushPayload.KIND_RIGHTS:
                return "G0-9";
            default:
                return "G0-3";
        }
    }
}
