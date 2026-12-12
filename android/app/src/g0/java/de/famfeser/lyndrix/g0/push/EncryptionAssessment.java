package de.famfeser.lyndrix.g0.push;

import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Suggested verdict of G0-3 (encrypted messages end to end). The design table says: "server-side RFC 8291
 * encryption, ntfy relay of a binary body, connector 3.x decryption and display; an undecryptable message is
 * dropped" with the pass "notification shows decrypted text; wake triggers a fetch; garbage is dropped".
 *
 * <p>Two key sources exist because the harness has to see the raw bytes the relay delivers, which the connector's
 * ready-made service does not allow: {@code connector} uses the library's own key manager (the path the product
 * takes, Tink based decryption of connector 3.x), {@code harness} uses keys generated and decrypted by this
 * app's plain-Java RFC 8291 code. Both run behind the same receiver that records the raw message first. Only a
 * complete run with the connector keys can pass; a complete run with the harness keys alone proves the relay and
 * the format, and is reported as partial.</p>
 */
public final class EncryptionAssessment {

    public static final String SOURCE_CONNECTOR = "connector";
    public static final String SOURCE_HARNESS = "harness";

    public static final class Result {
        public final Verdict verdict;
        public final String reason;
        public final List<Measurement> summary;

        Result(Verdict verdict, String reason, List<Measurement> summary) {
            this.verdict = verdict;
            this.reason = reason;
            this.summary = summary;
        }
    }

    /** What one run (session) with one key source showed. */
    static final class Run {
        String source;
        int session;
        int validDecrypted;
        int undecryptable;
        int unparsed;
        boolean notificationShown;
        boolean wakeFetched;
        boolean actedOnGarbage;
        /** Undecryptable arrivals whose "acted" fields were not measured (should not happen with this build). */
        int dropNotMeasured;
        boolean wakeFetchOk;
        int garbageMatched;
        int probeMatched;
        /** Over-limit probes that arrived cut to the record size (the server accepted them and truncated the body). */
        int probeTruncated;
        int unexplained;
        long maxPlain;
        long maxRaw;
        final List<Long> garbageLengths = new ArrayList<>();
        SenderSummary sender;
        String problem = "";
        boolean fail;
        boolean complete;
        String missing = "";
    }

    private EncryptionAssessment() {
    }

    /**
     * @param events    all recorded messages of the item, in arrival order
     * @param summaries the sender summaries the tester recorded, by session number
     */
    public static Result evaluate(List<PushEvent> events, Map<Integer, SenderSummary> summaries) {
        Run connector = latest(events, summaries, SOURCE_CONNECTOR);
        Run harness = latest(events, summaries, SOURCE_HARNESS);
        List<Measurement> out = new ArrayList<>();
        out.add(new Measurement("criterion.pass", "notification shows decrypted text; wake triggers a fetch; garbage "
                + "is dropped (design); connector 3.x key manager decides"));
        out.add(new Measurement("criterion.size", "RFC 8291 limit: " + Rfc8291.MAX_PLAINTEXT
                + " bytes of plaintext in 4096 bytes of body; the largest size that survived is measured"));
        describe(out, connector);
        describe(out, harness);
        if (connector == null && harness == null) {
            return new Result(Verdict.NOT_RUN, "no push message recorded yet", out);
        }
        if (connector != null) {
            String also = harness == null ? "" : "; harness keys: " + (harness.fail ? "problem" : harness.complete
                    ? "complete" : "incomplete");
            if (connector.fail) {
                return new Result(Verdict.FAIL, "with the connector's keys: " + connector.problem + also
                        + "; the design's fallback is wake-then-fetch for notifications and a revisit of ADR-0003", out);
            }
            if (connector.complete) {
                return new Result(Verdict.PASS, "with the connector's keys: notification shown with the decrypted "
                        + "text, wake triggered a fetch, garbage \"dropped\" (flagged undecryptable by the connector and nothing shown or requested while the receiver handled it; the product's own service code is not run); largest plaintext decrypted "
                        + connector.maxPlain + " bytes" + also, out);
            }
            if (connector.notificationShown && connector.wakeFetched && connector.problem.isEmpty()
                    && connector.sender == null) {
                return new Result(Verdict.CHANGED, "partial: notification and wake worked with the connector's keys, "
                        + "but no sender summary was recorded, so lost or extra messages cannot be ruled out" + also, out);
            }
            if (connector.notificationShown && connector.wakeFetched && connector.problem.isEmpty()
                    && connector.undecryptable == 0 && connector.sender != null
                    && connector.sender.getInt("garbage", 0) > 0) {
                return new Result(Verdict.CHANGED, "partial: notification and wake worked, but none of the "
                        + connector.sender.getInt("garbage", 0) + " garbage messages reached the app, so the "
                        + "dropping of undecryptable messages was not exercised (the relay or the distributor "
                        + "may filter them)" + also, out);
            }
            return new Result(Verdict.NOT_RUN, "not complete with the connector's keys: " + connector.missing + also, out);
        }
        if (harness.fail) {
            return new Result(Verdict.FAIL, "with the harness keys: " + harness.problem
                    + "; the design's fallback is wake-then-fetch for notifications and a revisit of ADR-0003", out);
        }
        if (harness.complete) {
            return new Result(Verdict.CHANGED, "partial: the relay and RFC 8291 decryption with the harness's own "
                    + "keys work; the connector 3.x key manager (the product path) was not run: register again "
                    + "with key source \"connector\" and repeat", out);
        }
        return new Result(Verdict.NOT_RUN, "not complete with the harness keys: " + harness.missing, out);
    }

    private static Run latest(List<PushEvent> events, Map<Integer, SenderSummary> summaries, String source) {
        int session = -1;
        for (PushEvent e : events) {
            if (source.equals(e.get("key_source"))) {
                session = (int) Math.max(session, e.getLong("session", 0));
            }
        }
        if (session < 0) {
            return null;
        }
        Run r = new Run();
        r.source = source;
        r.session = session;
        r.sender = summaries == null ? null : summaries.get(session);
        Set<String> seen = new HashSet<>();
        boolean sizeSeen = false;
        for (PushEvent e : events) {
            if (!source.equals(e.get("key_source")) || e.getLong("session", 0) != session) {
                continue;
            }
            String outcome = e.get("outcome");
            if ("decrypted".equals(outcome)) {
                if (!seen.add(e.get("run") + "/" + e.get("kind") + "/" + e.get("seq"))) {
                    continue; // the distributor delivered it twice
                }
                r.validDecrypted++;
                r.maxPlain = Math.max(r.maxPlain, e.getLong("plain_len", 0));
                r.maxRaw = Math.max(r.maxRaw, e.getLong("raw_len", 0));
                if (PushPayload.KIND_NOTIFICATION.equals(e.get("kind")) && "shown".equals(e.get("notif"))
                        && e.getBool("notif_text_ok")) {
                    r.notificationShown = true;
                }
                if (PushPayload.KIND_WAKE.equals(e.get("kind")) && e.getBool("fetch_started")) {
                    r.wakeFetched = true;
                    r.wakeFetchOk |= "ok".equals(e.get("fetch"));
                }
                sizeSeen |= PushPayload.KIND_SIZE.equals(e.get("kind"));
            } else if ("undecryptable".equals(outcome)) {
                r.undecryptable++;
                r.garbageLengths.add(e.getLong("raw_len", 0));
                if (!e.has("acted")) {
                    r.dropNotMeasured++;
                } else if (e.getBool("acted")) {
                    r.actedOnGarbage = true;
                }
                String sha = e.get("raw_sha");
                if (r.sender != null && contains(r.sender.get("garbage_sha"), sha)) {
                    r.garbageMatched++;
                } else if (r.sender != null && contains(r.sender.get("probe_sha"), sha)) {
                    r.probeMatched++;
                } else if (r.sender != null && e.getLong("raw_len", 0) == Rfc8291.RECORD_SIZE
                        && r.probeTruncated < r.sender.getInt("probe", 0)) {
                    // Measured against the pinned server: a body over 4096 bytes is accepted and delivered cut to
                    // 4096 bytes, so its hash differs from the one the sender printed and it cannot decrypt. That is
                    // the probe, explained by its length; at most as many arrivals as probes were sent count so.
                    r.probeTruncated++;
                } else {
                    r.unexplained++;
                }
            } else if ("unparsed".equals(outcome)) {
                r.unparsed++;
            }
        }
        judge(r, sizeSeen);
        return r;
    }

    private static void judge(Run r, boolean sizeSeen) {
        StringBuilder missing = new StringBuilder();
        if (r.actedOnGarbage) {
            r.fail = true;
            r.problem = "an undecryptable message was acted on (the receiver showed a notification or started a "
                    + "request while handling it)";
            return;
        }
        SenderSummary s = r.sender;
        if (s != null) {
            int expValid = s.getInt("valid", 0);
            int expGarbage = s.getInt("garbage", 0);
            int probes = s.getInt("probe", 0);
            if (r.validDecrypted < expValid && r.unexplained > 0) {
                r.fail = true;
                r.problem = r.unexplained + " undecryptable message(s) match none of the garbage or probe messages the "
                        + "sender printed (by the hash of the delivered bytes) while only " + r.validDecrypted + " of "
                        + expValid + " valid messages decrypted: a valid message was changed on its way (relay or "
                        + "distributor); the sender sent " + expGarbage + " garbage and " + probes + " probes";
                return;
            }
            if (r.validDecrypted < expValid) {
                missing.append(expValid - r.validDecrypted).append(" of ").append(expValid)
                        .append(" valid messages have not arrived (wait, or the sender was not run to the end); ");
            }
            if (expGarbage > 0 && s.get("garbage_sha").isEmpty()) {
                missing.append("the sender line has no garbage_sha list, so the garbage that arrived cannot be told "
                        + "from other undecryptable bytes; ");
            } else if (r.garbageMatched < expGarbage) {
                missing.append("garbage messages arrived (matched by hash): ").append(r.garbageMatched).append(" of ")
                        .append(expGarbage).append("; ");
            }
            if (r.dropNotMeasured > 0) {
                missing.append(r.dropNotMeasured).append(" undecryptable arrival(s) without a measured reaction; ");
            }
        } else {
            missing.append("no sender summary recorded; ");
        }
        if (!r.notificationShown) {
            missing.append("no notification shown with the decrypted text; ");
        }
        if (!r.wakeFetched) {
            missing.append("no wake that started a fetch; ");
        }
        if (!sizeSeen) {
            missing.append("no size message; ");
        }
        r.missing = missing.toString().trim();
        r.complete = s != null && r.notificationShown && r.wakeFetched && sizeSeen
                && r.validDecrypted >= s.getInt("valid", 0) && r.garbageMatched >= s.getInt("garbage", 0)
                && !s.get("garbage_sha").isEmpty() && r.dropNotMeasured == 0;
        if (!r.complete && r.missing.isEmpty()) {
            r.missing = "incomplete";
        }
    }

    private static boolean contains(String commaList, String item) {
        if (commaList.isEmpty() || item.isEmpty()) {
            return false;
        }
        for (String p : commaList.split(",")) {
            if (p.equals(item)) {
                return true;
            }
        }
        return false;
    }

    private static void describe(List<Measurement> out, Run r) {
        if (r == null) {
            return;
        }
        String p = "summary." + r.source + ".";
        out.add(new Measurement(p + "session", String.valueOf(r.session)));
        out.add(new Measurement(p + "decrypted_messages", String.valueOf(r.validDecrypted)));
        out.add(new Measurement(p + "max_plaintext_bytes_decrypted", String.valueOf(r.maxPlain)));
        out.add(new Measurement(p + "max_raw_bytes_delivered_and_decrypted", String.valueOf(r.maxRaw)));
        out.add(new Measurement(p + "undecryptable_arrivals", r.undecryptable + " raw lengths " + r.garbageLengths));
        out.add(new Measurement(p + "notification_shown_with_decrypted_text", String.valueOf(r.notificationShown)));
        out.add(new Measurement(p + "wake_started_fetch", String.valueOf(r.wakeFetched)));
        out.add(new Measurement(p + "undecryptable_acted_on", String.valueOf(r.actedOnGarbage)
                + " (measured around the connector call: the system's list of this app's notifications and a count of "
                + "requests the harness started)"));
        out.add(new Measurement(p + "wake_fetch_result", r.wakeFetchOk ? "ok" : "failed or no wake"));
        out.add(new Measurement(p + "garbage_matched_by_hash", r.garbageMatched + ", probes matched " + r.probeMatched
                + ", over-limit probes that arrived truncated to " + Rfc8291.RECORD_SIZE + " bytes (accepted, not refused; "
                + "undecryptable, not garbage, not a failure) " + r.probeTruncated
                + ", unexplained undecryptable " + r.unexplained));
        out.add(new Measurement(p + "sender_summary", r.sender == null ? "not recorded" : r.sender.line()));
        if (!r.missing.isEmpty()) {
            out.add(new Measurement(p + "open", r.missing));
        }
        if (r.fail) {
            out.add(new Measurement(p + "problem", r.problem));
        }
    }
}
