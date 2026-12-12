package de.famfeser.lyndrix.g0.push;

import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.List;

/**
 * Suggested verdict of G0-9 (who can publish to a push topic). Design: "ntfy publish rights: the core publishes
 * with its own token, anonymous publishing is denied, UnifiedPush delivery still works" on a throwaway server;
 * "pass: delivery works"; "fail: accept anonymous publishing to push topics and state it" (ADR-0003).
 *
 * <p>The phone sees what arrived (messages labelled {@code token}, {@code anon}, {@code wrong}); the sender tool
 * prints the HTTP status of every case in a result line the tester records here. Both together decide, so a
 * status that contradicts the arrival is a failure and a missing arrival is never read as a denial on its own.</p>
 */
public final class PublishAssessment {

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

    private PublishAssessment() {
    }

    static boolean accepted(int status) {
        return status >= 200 && status < 300;
    }

    static boolean denied(int status) {
        return status == 401 || status == 403;
    }

    /**
     * @param events  messages of the current G0-9 session (kind {@code rights} carries the case in its label)
     * @param summary the sender's result line of that session, or null
     */
    public static Result evaluate(List<PushEvent> events, SenderSummary summary) {
        List<Measurement> out = new ArrayList<>();
        out.add(new Measurement("criterion.pass", "publish with the server token is delivered; anonymous and "
                + "wrong-token publishing are denied (design, ADR-0003)"));
        out.add(new Measurement("criterion.anonymous_subscribe", "not in the design's pass text; measured because an "
                + "anonymous reader would see which topic is live and when (messages stay encrypted)"));
        boolean token = false;
        boolean anon = false;
        boolean wrong = false;
        for (PushEvent e : events) {
            if (!"decrypted".equals(e.get("outcome")) || !PushPayload.KIND_RIGHTS.equals(e.get("kind"))) {
                continue;
            }
            if (summary != null && !summary.get("run").isEmpty() && !summary.get("run").equals(e.get("run"))) {
                continue;
            }
            String label = e.get("label");
            token |= "token".equals(label);
            anon |= "anon".equals(label);
            wrong |= "wrong".equals(label);
        }
        out.add(new Measurement("arrived.token", String.valueOf(token)));
        out.add(new Measurement("arrived.anon", String.valueOf(anon)));
        out.add(new Measurement("arrived.wrong_token", String.valueOf(wrong)));
        if (summary == null) {
            return new Result(Verdict.NOT_RUN, "the sender's result line has not been recorded yet (the phone cannot "
                    + "know which cases the sender tried or what the server answered)", out);
        }
        int sToken = summary.getInt("token", 0);
        int sAnon = summary.getInt("anon", 0);
        int sWrong = summary.getInt("wrong", 0);
        int sSub = summary.getInt("anon_subscribe", 0);
        out.add(new Measurement("sender.status.token", String.valueOf(sToken)));
        out.add(new Measurement("sender.status.anon", String.valueOf(sAnon)));
        out.add(new Measurement("sender.status.wrong_token", String.valueOf(sWrong)));
        out.add(new Measurement("sender.status.anon_subscribe", String.valueOf(sSub)));

        if (!accepted(sToken)) {
            return new Result(Verdict.NOT_RUN, "the server answered " + sToken + " to the publish with the token; fix "
                    + "the server side (user, token, write access to the topic) and run the sender again", out);
        }
        boolean openOnPurpose = "anon_open".equals(summary.get("variant"));
        if (!token) {
            if (anon && accepted(sAnon)) {
                // The one case the design's fallback is for: delivery works only without authentication.
                return new Result(Verdict.FAIL, "delivery with the token does not work but anonymous publishing "
                        + "arrived: delivery NEEDS anonymous publishing here (check first that the distributor on the "
                        + "phone has its read-only user); ADR-0003 fallback applies: accept anonymous publishing to "
                        + "push topics and state it (undecryptable messages are dropped and rate-limited)", out);
            }
            return new Result(Verdict.FAIL, "the server accepted the publish with the token but the message did not "
                    + "arrive on the phone: delivery with authenticated publishing does not work here (check first "
                    + "that the distributor on the phone has its read-only user for this server and the address "
                    + "it uses); this alone is not the ADR-0003 fallback, which needs delivery to work without "
                    + "authentication", out);
        }
        if (accepted(sAnon) || anon || accepted(sWrong) || wrong) {
            String what = "anonymous publishing (status " + sAnon + ", arrived: " + anon + ") or publishing with a "
                    + "wrong token (status " + sWrong + ", arrived: " + wrong + ") was accepted";
            if (openOnPurpose) {
                return new Result(Verdict.CHANGED, "the server was opened on purpose (variant anon_open): " + what
                        + ". Delivery works with and without authentication; this is the state ADR-0003 accepts as a "
                        + "fallback, and has to be stated as such if it is chosen", out);
            }
            return new Result(Verdict.FAIL, "the test server's access control is not effective \u2014 fix the server "
                    + "and repeat: " + what + ", on a server that was set up to deny both. This says nothing about "
                    + "ADR-0003 (its fallback needs delivery that works only without authentication)", out);
        }
        if (!denied(sAnon) || !denied(sWrong)) {
            return new Result(Verdict.NOT_RUN, "the denial cases are undecided: anonymous status " + sAnon
                    + ", wrong-token status " + sWrong + " (expected 401 or 403); the server may have been "
                    + "unreachable or rate-limiting", out);
        }
        if (accepted(sSub)) {
            return new Result(Verdict.CHANGED, "delivery with the token works and anonymous or wrong-token "
                    + "publishing is denied, but the topic can be subscribed to anonymously (status " + sSub + "): "
                    + "anyone who knows the topic sees when messages arrive (content stays encrypted)", out);
        }
        if (!denied(sSub)) {
            return new Result(Verdict.NOT_RUN, "the anonymous subscription case is undecided (status " + sSub
                    + ", expected 401 or 403)", out);
        }
        return new Result(Verdict.PASS, "delivery with the token works; anonymous publishing (" + sAnon
                + "), wrong-token publishing (" + sWrong + ") and anonymous subscribing (" + sSub + ") are denied", out);
    }
}
