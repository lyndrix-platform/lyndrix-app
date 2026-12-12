package de.famfeser.lyndrix.g0.push;

import android.content.Context;
import de.famfeser.lyndrix.g0.G0Store;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import de.famfeser.lyndrix.g0.report.Suggestions;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Writes received messages into the item records and re-evaluates the suggested verdict. Main thread only,
 * like {@link G0Store}. The records hold one {@code msg.NNNN} line per message, so the report contains
 * everything the verdict is computed from.
 */
public final class PushLog {

    public static final String G0_1 = "G0-1";
    public static final String G0_3 = "G0-3";
    public static final String G0_9 = "G0-9";
    private static final String[] PUSH_ITEMS = {G0_1, G0_3, G0_9};

    private PushLog() {
    }

    public static void append(Context c, String itemId, PushEvent ev) {
        G0Store store = G0Store.get(c);
        ItemRecord r = store.record(itemId);
        if (r == null) {
            return;
        }
        long now = System.currentTimeMillis();
        int n = PushPrefs.get(c).nextCounter(itemId);
        r.put(String.format(Locale.ROOT, "msg.%04d", n), ev.toLine(), now);
        reevaluate(r, now);
        store.save(r);
    }

    /** Writes who the harness is registered with into every push item (the endpoint itself stays out of the report). */
    public static void recordRegistration(Context c, String event) {
        G0Store store = G0Store.get(c);
        PushPrefs prefs = PushPrefs.get(c);
        long now = System.currentTimeMillis();
        for (String id : PUSH_ITEMS) {
            ItemRecord r = store.record(id);
            r.put("subscription.last_event", event + " at " + de.famfeser.lyndrix.g0.report.ReportWriter.iso(now), now);
            r.put("subscription.key_source", prefs.keySource(), now);
            r.put("subscription.distributor", prefs.distributor().isEmpty() ? "none" : prefs.distributor(), now);
            r.put("subscription.endpoint", prefs.endpoint().isEmpty() ? "none"
                    : "registered (sha256 " + sha16(prefs.endpoint()) + "; the address itself is not exported)", now);
            r.put("subscription.temporary_endpoint", String.valueOf(prefs.temporaryEndpoint()), now);
            r.put("subscription.fetch_url_set", String.valueOf(!prefs.fetchUrl().isEmpty()), now);
            store.save(r);
        }
    }

    static String sha16(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return de.famfeser.lyndrix.g0.crypto.Hex.hex(d).substring(0, 12);
        } catch (NoSuchAlgorithmException e) {
            return "n/a";
        }
    }

    public static List<PushEvent> events(ItemRecord r) {
        List<PushEvent> out = new ArrayList<>();
        for (Measurement m : r.measurements()) {
            if (m.key.startsWith("msg.")) {
                out.add(PushEvent.parse(m.value));
            }
        }
        return out;
    }

    /** Sender result lines the tester recorded, by session number ({@code sender.session.N}). */
    public static Map<Integer, SenderSummary> senderSummaries(ItemRecord r) {
        Map<Integer, SenderSummary> out = new HashMap<>();
        for (Measurement m : r.measurements()) {
            if (m.key.startsWith("sender.session.")) {
                try {
                    out.put(Integer.parseInt(m.key.substring("sender.session.".length())), SenderSummary.parse(m.value));
                } catch (NumberFormatException ignored) {
                    // not one of ours
                }
            }
        }
        return out;
    }

    /** Recomputes the numbers and the suggested verdict of a push item from its recorded messages. */
    public static void reevaluate(ItemRecord r, long now) {
        List<Measurement> summary;
        Verdict verdict;
        String reason;
        List<PushEvent> events = events(r);
        switch (r.id()) {
            case G0_1: {
                WakeAssessment.Result a = WakeAssessment.evaluate(events);
                summary = a.summary;
                verdict = a.verdict;
                reason = a.reason;
                break;
            }
            case G0_3: {
                EncryptionAssessment.Result a = EncryptionAssessment.evaluate(events, senderSummaries(r));
                summary = a.summary;
                verdict = a.verdict;
                reason = a.reason;
                String known = valueOf(r, "check.rfc8291_known_answer");
                if (known != null && !"ok".equals(known)) {
                    // The phone's own crypto does not reproduce the RFC example: nothing else can be trusted.
                    verdict = Verdict.FAIL;
                    reason = "the RFC 8291 example fails on this phone: " + known;
                }
                break;
            }
            case G0_9: {
                int session = currentSession(r);
                List<PushEvent> inSession = new ArrayList<>();
                for (PushEvent e : events) {
                    if (e.getLong("session", 0) == session) {
                        inSession.add(e);
                    }
                }
                PublishAssessment.Result a = PublishAssessment.evaluate(inSession, senderSummaries(r).get(session));
                summary = a.summary;
                verdict = a.verdict;
                reason = a.reason;
                break;
            }
            default:
                return;
        }
        r.removePrefix("criterion.", now);
        r.removePrefix("summary.", now);
        r.removePrefix("arrived.", now);
        r.removePrefix("sender.status.", now);
        for (Measurement m : summary) {
            r.put(m.key, m.value, now);
        }
        Suggestions.apply(r, verdict, reason, now);
    }

    private static String valueOf(ItemRecord r, String key) {
        for (Measurement m : r.measurements()) {
            if (m.key.equals(key)) {
                return m.value;
            }
        }
        return null;
    }

    /** The newest session number found in the record's run markers ({@code session.N.started}). */
    private static int currentSession(ItemRecord r) {
        int best = 0;
        for (Measurement m : r.measurements()) {
            if (m.key.startsWith("session.") && m.key.endsWith(".started")) {
                try {
                    best = Math.max(best, Integer.parseInt(m.key.substring(8, m.key.length() - 8)));
                } catch (NumberFormatException ignored) {
                    // not ours
                }
            }
        }
        return best;
    }
}
