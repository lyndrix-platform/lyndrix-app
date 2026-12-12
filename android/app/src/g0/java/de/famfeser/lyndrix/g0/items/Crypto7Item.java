package de.famfeser.lyndrix.g0.items;

import de.famfeser.lyndrix.g0.crypto.CryptoHarness;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.security.SecureRandom;
import java.util.Collections;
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
                + "implementation (pycryptodome, the core's declared dependency). It uses platform APIs only (no "
                + "library): the design fixes the primitives but leaves the phone side open. It then exports "
                + "fixed and fresh vectors (sealed blob, statement, signature) so the server side can be checked "
                + "in the other direction. RFC 8291 is not part of this build (G0-3).";
    }

    @Override
    public String steps() {
        return "1. Tap \"Run crypto checks\".\n"
                + "2. Every check must read ok. Set the result to pass or fail.\n"
                + "3. Export the report and give the vectors to whoever checks the server side.";
    }

    @Override
    public String limits() {
        return "Does not run the server implementation: the other direction (server seals, phone opens; phone "
                + "signs, server verifies) is done by feeding the exported vectors to it. The info string, "
                + "salt and key size of the sealed box are this harness's concrete choice where the design is "
                + "silent.";
    }

    @Override
    public List<TestAction> actions() {
        return Collections.singletonList(new TestAction() {
            @Override
            public String label() {
                return "Run crypto checks";
            }

            @Override
            public void run(ItemHost host) {
                host.status("running ...");
                new Thread(() -> {
                    CryptoHarness.Result r = CryptoHarness.run(new SecureRandom());
                    host.putAll(r.measurements);
                    host.suggest(r.passed() ? Verdict.PASS : Verdict.FAIL,
                            r.passed() ? "all checks ok" : r.failures + " check(s) failed");
                    host.status(r.passed() ? "done: all checks ok" : "done: " + r.failures + " failed");
                }, "g0-crypto").start();
            }
        });
    }
}
