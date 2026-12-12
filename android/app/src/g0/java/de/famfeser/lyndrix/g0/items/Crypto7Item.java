package de.famfeser.lyndrix.g0.items;

import de.famfeser.lyndrix.g0.crypto.CryptoAssessment;
import de.famfeser.lyndrix.g0.crypto.CryptoHarness;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;

/** G0-7: the crypto primitives the design names, run with the phone's own providers. */
final class Crypto7Item extends G0Item {

    Crypto7Item() {
        super("G0-7", "Crypto with the declared dependencies");
    }

    @Override
    public String description() {
        return "Design: P-256 ECDH, HKDF, AES-GCM and ECDSA P-256 verification must round-trip with a reference "
                + "implementation, also for sealed reports and presence signatures.\n\n"
                + "This item runs the same plain-Java code the JVM unit tests run, with the phone's providers, so "
                + "the phone's platform crypto is checked against known-answer vectors made by a reference "
                + "implementation. It uses platform APIs only (no library): the design fixes the primitives but "
                + "leaves the phone side open. It then exports fixed and fresh vectors (sealed blob, statement, "
                + "signature) so the server side can be checked in the other direction.\n\n"
                + "Covered by this build: " + CryptoAssessment.COVERED_TEXT + ".\n"
                + "Not covered: " + CryptoAssessment.NOT_COVERED_TEXT + "; " + CryptoAssessment.RFC8291_TEXT + ".\n"
                + "Until the server direction is recorded, the suggested result is \"changed\" (partial), not pass.";
    }

    @Override
    public String steps() {
        return "1. Tap \"1. Run crypto checks\". Every check line must read ok.\n"
                + "2. Export the report and give the vectors (vector.*) to whoever checks the server side.\n"
                + "3. When the server side has opened the phone's blob and verified the phone's signature, tap "
                + "\"2. Record server check: passed\" (or \"failed\") and write down who checked what. Running the "
                + "checks again makes new vectors and clears that record.\n"
                + "4. Set the result.";
    }

    @Override
    public String limits() {
        return "A pass needs the server direction, which this screen cannot run: it is recorded by you after the "
                + "exported vectors were fed to the server implementation. The info string, salt, key size, nonce, "
                + "tag, AAD and context prefixes of the sealed box are this harness's concrete choice where the "
                + "design is silent (listed under vector.format.*). RFC 8291 is not part of this build.";
    }

    @Override
    public List<TestAction> actions() {
        return Arrays.asList(
                action("1. Run crypto checks", this::runChecks),
                action("2. Record server check: passed", h -> recordServer(h, "passed")),
                action("2. Record server check: failed", h -> recordServer(h, "failed")));
    }

    private void runChecks(ItemHost host) {
        host.status("running ...");
        new Thread(() -> {
            CryptoHarness.Result r = CryptoHarness.run(new SecureRandom());
            host.remove(CryptoAssessment.SERVER_ROUND_TRIP); // new vectors: an earlier server check no longer applies
            host.putAll(r.measurements);
            host.put(CryptoAssessment.COVERED, CryptoAssessment.COVERED_TEXT);
            host.put(CryptoAssessment.NOT_COVERED, CryptoAssessment.NOT_COVERED_TEXT);
            host.put(CryptoAssessment.RFC8291, CryptoAssessment.RFC8291_TEXT);
            CryptoAssessment a = CryptoAssessment.evaluate(r.failures, null);
            host.suggest(a.verdict, a.reason);
            host.status(r.passed() ? "done: all phone-side checks ok, server direction still open"
                    : "done: " + r.failures + " failed");
        }, "g0-crypto").start();
    }

    private void recordServer(ItemHost host, String outcome) {
        int checks = 0;
        int failed = 0;
        for (ItemRecord.Measurement m : host.record().measurements()) {
            if (m.key.startsWith("check.")) {
                checks++;
                failed += m.value.equals("ok") ? 0 : 1;
            }
        }
        if (checks == 0) {
            host.status("run the crypto checks first (button 1)");
            return;
        }
        final int failures = failed;
        host.askText("Server direction: " + outcome,
                "Who checked what, with which implementation and which vectors? (required)", text -> {
                    host.put(CryptoAssessment.SERVER_ROUND_TRIP, outcome + ": " + text);
                    CryptoAssessment a = CryptoAssessment.evaluate(failures, outcome + ": " + text);
                    host.suggest(a.verdict, a.reason);
                });
    }
}
