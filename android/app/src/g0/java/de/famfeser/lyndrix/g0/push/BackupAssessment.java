package de.famfeser.lyndrix.g0.push;

import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.List;

/**
 * Suggested verdict of G0-8 (credential backup and restore). Design: the device credential is an Android
 * Keystore AES-GCM key plus an own encrypted file, "excluded from backup (dataExtractionRules/fullBackupContent)";
 * "a failed decryption (restore on another phone) means re-enroll"; pass "decrypt fails, re-enroll works; no
 * presence key survives"; fail consequence "adjust backup rules".
 *
 * <p>The standard run happens on one phone and checks the rules, the file location, the keystore binding and what
 * a lost key does to the file. It cannot show that the operating system really leaves the file out of a backup
 * or that a restore on a new phone really brings nothing of it back: that needs a restore (device transfer, cloud
 * restore, or {@code bmgr} with a computer). Without such an observed restore the verdict is at most "changed"
 * ("partial"). With one, the facts of the restore decide.</p>
 */
public final class BackupAssessment {

    /** Everything the standard run measures; null means "not measured". */
    public static final class Standard {
        public Boolean allowBackup;
        public Boolean cloudCredentialBackedUp;
        public Boolean transferCredentialBackedUp;
        public Boolean legacyCredentialBackedUp;
        /** The push item's own preferences (subscription keys of the harness) are in the backup: they must not be. */
        public Boolean cloudPushPrefsBackedUp;
        public Boolean transferPushPrefsBackedUp;
        public Boolean legacyPushPrefsBackedUp;
        public Boolean cloudCanaryBackedUp;
        public Boolean transferCanaryBackedUp;
        public Boolean keyNonExportable;
        public Boolean decryptWithKeyOk;
        public Boolean decryptWithoutKeyFails;
        public Boolean reenrollOk;
        /** True if a presence key alias exists and is a Keystore entry, false if it is a plain key; null if absent. */
        public Boolean presenceKeyInKeystoreOnly;
    }

    /** What a restore on another phone (or a restore after uninstall) left behind; null = no restore observed. */
    public static final class Restore {
        /** The canary file came from another install: backup and restore really ran. */
        public boolean canaryFromOtherInstall;
        public boolean credentialFilePresent;
        public boolean controlFilePresent;
        public Boolean controlDecryptFails;
        public boolean keystoreKeyPresent;
        public boolean presenceKeyPresent;
        public Boolean reenrollOk;
        public String restoredFiles = "";
    }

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

    private BackupAssessment() {
    }

    public static Result evaluate(Standard s, Restore r) {
        List<Measurement> out = new ArrayList<>();
        out.add(new Measurement("criterion.pass", "decrypt fails, re-enroll works; no presence key survives (design)"));
        out.add(new Measurement("criterion.standard_run_cannot_prove", "that the operating system leaves the "
                + "credential file out of a real backup, and what a restore on another phone brings back"));
        if (s == null && r == null) {
            return new Result(Verdict.NOT_RUN, "the standard checks have not run yet", out);
        }
        if (s == null) {
            // A restored install has no standard-run facts by construction (the results are not in the backup and
            // the checklist forbids the standard run there): the restore evidence alone decides.
            out.add(new Measurement("standard.run", "not run on this install (belongs to the old phone's report)"));
        } else {
            List<String> problems = new ArrayList<>();
            List<String> open = new ArrayList<>();
            check(problems, open, "rules: credential file excluded from cloud backup", s.cloudCredentialBackedUp, false);
            check(problems, open, "rules: credential file excluded from device transfer", s.transferCredentialBackedUp, false);
            check(problems, open, "rules: credential file excluded from legacy full backup (before Android 12)",
                    s.legacyCredentialBackedUp, false);
            check(problems, open, "rules: the push preferences (shared preferences g0_push, with the harness subscription "
                + "keys) kept out of cloud backup", s.cloudPushPrefsBackedUp, false);
            check(problems, open, "rules: the push preferences kept out of device transfer", s.transferPushPrefsBackedUp, false);
            check(problems, open, "rules: the push preferences kept out of legacy full backup", s.legacyPushPrefsBackedUp, false);
            check(problems, open, "rules: canary file kept in cloud backup (proves the rules are not just exclude-all)",
                    s.cloudCanaryBackedUp, true);
            check(problems, open, "rules: canary file kept in device transfer", s.transferCanaryBackedUp, true);
            check(problems, open, "keystore key cannot be exported", s.keyNonExportable, true);
            check(problems, open, "credential decrypts with its keystore key", s.decryptWithKeyOk, true);
            check(problems, open, "credential file does not decrypt without the key", s.decryptWithoutKeyFails, true);
            check(problems, open, "re-enrollment after the key was lost works", s.reenrollOk, true);
            if (s.presenceKeyInKeystoreOnly != null && !s.presenceKeyInKeystoreOnly) {
                problems.add("the presence key exists but is not a keystore entry");
            }
            out.add(new Measurement("standard.allow_backup", String.valueOf(s.allowBackup)));
            out.add(new Measurement("standard.presence_key", s.presenceKeyInKeystoreOnly == null ? "not present on this "
                    + "phone (run G0-13 step 1b to create it)" : s.presenceKeyInKeystoreOnly ? "keystore entry only"
                    : "NOT a keystore entry"));
            if (!problems.isEmpty()) {
                return new Result(Verdict.FAIL, "standard checks: " + join(problems) + "; design fallback: adjust the "
                        + "backup rules", out);
            }
            if (!open.isEmpty()) {
                return new Result(Verdict.NOT_RUN, "standard checks not complete: " + join(open), out);
            }
        }
        if (r == null) {
            return new Result(Verdict.CHANGED, "partial: the standard checks pass (rules, file location, keystore "
                    + "binding, lost-key behaviour on this phone), but no real backup and restore was observed, so "
                    + "\"decrypt fails, re-enroll works, no presence key survives\" after a restore is not measured; "
                    + "run one of the restore variants of the checklist", out);
        }
        out.add(new Measurement("restore.canary_from_other_install", String.valueOf(r.canaryFromOtherInstall)));
        out.add(new Measurement("restore.credential_file_present", String.valueOf(r.credentialFilePresent)));
        out.add(new Measurement("restore.control_file_present", String.valueOf(r.controlFilePresent)));
        out.add(new Measurement("restore.control_decrypt_fails", String.valueOf(r.controlDecryptFails)));
        out.add(new Measurement("restore.keystore_key_present", String.valueOf(r.keystoreKeyPresent)));
        out.add(new Measurement("restore.presence_key_present", String.valueOf(r.presenceKeyPresent)));
        out.add(new Measurement("restore.reenroll_ok", String.valueOf(r.reenrollOk)));
        out.add(new Measurement("restore.files_restored_by_the_system", r.restoredFiles));
        List<String> rp = new ArrayList<>();
        if (!r.canaryFromOtherInstall) {
            return new Result(Verdict.CHANGED, "partial: no restore observed on this install (the canary file of "
                    + "an earlier install did not come back), so an absent credential proves nothing"
                    + (s == null ? "; the standard checks have not run on this install" : "; the standard checks pass"), out);
        }
        if (r.credentialFilePresent) {
            rp.add("the credential file came back with the restore");
        }
        if (r.keystoreKeyPresent) {
            rp.add("the keystore key exists after the restore");
        }
        if (r.presenceKeyPresent) {
            rp.add("the presence key survived the restore");
        }
        if (r.controlFilePresent && !Boolean.TRUE.equals(r.controlDecryptFails)) {
            rp.add("the restored control file still decrypts");
        }
        if (!Boolean.TRUE.equals(r.reenrollOk)) {
            rp.add("re-enrollment after the restore did not work");
        }
        if (!rp.isEmpty()) {
            return new Result(Verdict.FAIL, "after a restore: " + join(rp) + "; design fallback: adjust the backup "
                    + "rules", out);
        }
        if (!r.controlFilePresent) {
            return new Result(Verdict.CHANGED, "partial: the restore brought no control file (an encrypted file that "
                    + "is deliberately not excluded), so \"decrypt fails\" was not shown on a restored file; nothing "
                    + "of the credential came back and re-enrollment works", out);
        }
        return new Result(Verdict.PASS, "after a real restore: the credential file and the keystore key are gone, no "
                + "presence key survived, a restored encrypted control file fails to decrypt, and re-enrollment "
                + "works" + (s == null ? " (the standard checks belong to the old phone's report)" : " (plus the standard checks)"), out);
    }

    private static void check(List<String> problems, List<String> open, String what, Boolean value, boolean wanted) {
        if (value == null) {
            open.add(what + ": not measured");
        } else if (value != wanted) {
            problems.add(what + ": measured " + value);
        }
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(p);
        }
        return sb.toString();
    }
}
