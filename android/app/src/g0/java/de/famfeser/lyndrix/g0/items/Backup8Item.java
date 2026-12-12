package de.famfeser.lyndrix.g0.items;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import de.famfeser.lyndrix.g0.backup.CredentialFiles;
import de.famfeser.lyndrix.g0.backup.G0BackupAgent;
import de.famfeser.lyndrix.g0.backup.RulesReader;
import de.famfeser.lyndrix.g0.push.BackupAssessment;
import de.famfeser.lyndrix.g0.push.BackupRules;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.ItemRecord.Measurement;
import de.famfeser.lyndrix.g0.report.Suggestions;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.SecretKey;

/**
 * G0-8: credential backup and restore. The standard run checks, on one phone, the backup rules, where the
 * credential file lives, the keystore binding and what a lost key does; the restore run (after a real restore
 * on another phone or after uninstalling and restoring) reads what came back. The verdict rule is
 * {@link BackupAssessment}.
 */
final class Backup8Item extends G0Item {

    private static final String FACT = "fact.";

    Backup8Item() {
        super("G0-8", "Credential backup and restore");
    }

    @Override
    public String description() {
        return "Design: the device credential is an Android Keystore AES-GCM key plus an own encrypted file, excluded "
                + "from backup (dataExtractionRules and fullBackupContent). After a restore on another phone the "
                + "decryption fails and a new enrollment works, and no presence key survives. Pass: decrypt fails, "
                + "re-enroll works, no presence key survives. Fail consequence: adjust the backup rules.\n\n"
                + "This item writes test credentials the way that storage is described: a keystore key "
                + "(" + CredentialFiles.KEY_ALIAS + ") and an encrypted credential file in "
                + CredentialFiles.CREDENTIAL + ", which this build's backup rules exclude. Two more files make a "
                + "restore test meaningful: a canary the rules keep in the backup (if it comes back on another "
                + "install, a restore really happened) and a control file, encrypted with the same key but not "
                + "excluded (it must be useless after a restore).\n\n"
                + "The standard run (button 2) checks on this phone: the backup flag, the rules for cloud backup, "
                + "device transfer and the older Auto Backup format as the phone parses them, that the key cannot be "
                + "exported, that the file decrypts with the key and not without it (the key is deleted and replaced "
                + "to simulate a restore), that a new enrollment works, and that the G0-13 presence key, if it exists, "
                + "is a keystore entry. The restore run (button 3) reads what came back after a real restore.";
    }

    @Override
    public String steps() {
        return "Standard run (about two minutes, changes no phone setting):\n"
                + "1. Button 1 \"Write the test credentials\".\n"
                + "2. Button 2 \"Run the standard checks\". Every fact must read as expected; the verdict stays "
                + "\"changed (partial)\" until a restore was observed.\n"
                + "Restore run (optional, marked with its effort in the checklist: device transfer to another phone, "
                + "or cloud backup and restore):\n"
                + "3. Do steps 1 and 2 first on the old phone, then back up and restore (see the checklist), install "
                + "this app on the new phone from the restore and do NOT run buttons 1 or 2 there. Before anything "
                + "else tap button 3 \"After a restore: check what came back\" and then button 4 \"Show the backup "
                + "agent's log\".\n"
                + "4. Set the result.";
    }

    @Override
    public String limits() {
        return "The standard run cannot show that the operating system really leaves the credential file out of a "
                + "backup, or what a restore on another phone brings back: it checks the rules as written and "
                + "parsed, the file location, the keystore binding and the effect of a lost key. Only an observed "
                + "restore (canary file back, credential file and key gone) measures the design's pass text. "
                + "Cloud backup of a sideloaded test app depends on the phone's backup settings and may not run at "
                + "all; device-to-device transfer needs a second phone. The \"decrypt fails\" check on a restore "
                + "uses the control file, because the credential file itself is excluded and absent. This build "
                + "turns Auto Backup on (the other test builds switch it off) so that the rules can be tested.";
    }

    @Override
    public List<TestAction> actions() {
        return Arrays.asList(
                PushActions.of("1. Write the test credentials (key, credential, control file, canary)", this::write),
                PushActions.of("2. Run the standard checks", this::standard),
                PushActions.of("3. After a restore: check what came back (first thing on the new phone)", this::restore),
                PushActions.of("4. Show the system backup agent's log", this::agentLog));
    }

    // --- 1. write ----------------------------------------------------------------------------------------------------

    private void write(ItemHost host) {
        Context c = host.activity();
        CredentialFiles f = new CredentialFiles(c);
        if (f.canaryFromOtherInstall()) {
            host.status("the canary file of another install is here: this looks like a restored install. Do not write "
                    + "anything; tap 3 to read what came back");
            return;
        }
        new Thread(() -> {
            try {
                f.writeAll();
                SecretKey k = f.key();
                host.put("write.done", "key " + CredentialFiles.KEY_ALIAS + " (" + f.keyInfo(k) + "), credential, control "
                        + "and canary written");
                host.status("test credentials written");
            } catch (GeneralSecurityException | IOException | RuntimeException e) {
                host.status("could not write: " + e);
            }
        }, "g0-backup-write").start();
    }

    // --- 2. standard run ------------------------------------------------------------------------------------------

    private void standard(ItemHost host) {
        Context c = host.activity();
        host.status("running the standard checks ...");
        new Thread(() -> {
            try {
                CredentialFiles f = new CredentialFiles(c);
                if (f.canaryFromOtherInstall()) {
                    host.status("this install holds the canary of another install (a restore): run button 3 first, "
                            + "the standard run would overwrite the evidence");
                    return;
                }
                List<Measurement> ms = new ArrayList<>();
                Map<String, String> facts = new HashMap<>();
                standardChecks(c, f, ms, facts);
                for (Map.Entry<String, String> e : facts.entrySet()) {
                    ms.add(new Measurement(FACT + "standard." + e.getKey(), e.getValue()));
                }
                host.putAll(ms);
                evaluate(host);
                host.status("standard checks done");
            } catch (GeneralSecurityException | IOException | RuntimeException e) {
                host.status("standard checks failed to run: " + e);
            }
        }, "g0-backup-standard").start();
    }

    private static void standardChecks(Context c, CredentialFiles f, List<Measurement> ms, Map<String, String> facts)
            throws GeneralSecurityException, IOException {
        ApplicationInfo ai = c.getApplicationInfo();
        boolean allow = (ai.flags & ApplicationInfo.FLAG_ALLOW_BACKUP) != 0;
        facts.put("allow_backup", String.valueOf(allow));
        ms.add(new Measurement("manifest.allow_backup_flag", String.valueOf(allow)));
        ms.add(new Measurement("manifest.backup_agent", ai.backupAgentName == null ? "none" : ai.backupAgentName));
        ms.add(new Measurement("manifest.note", "the attributes dataExtractionRules, fullBackupContent and fullBackupOnly "
                + "are checked on the APK by the CI job (pr-build); the phone reports the flag and the agent only"));

        BackupRules[] ext = RulesReader.dataExtraction(c);
        BackupRules legacy = RulesReader.legacy(c);
        ms.add(new Measurement("rules.cloud_backup", ext == null ? "resource not found" : ext[0].describe()));
        ms.add(new Measurement("rules.device_transfer", ext == null ? "resource not found" : ext[1].describe()));
        ms.add(new Measurement("rules.legacy_full_backup_content", legacy == null ? "resource not found" : legacy.describe()));
        if (ext != null) {
            facts.put("cloud_credential_backed_up", String.valueOf(ext[0].backsUp("file", CredentialFiles.CREDENTIAL)));
            facts.put("transfer_credential_backed_up", String.valueOf(ext[1].backsUp("file", CredentialFiles.CREDENTIAL)));
            facts.put("cloud_push_prefs_backed_up", String.valueOf(ext[0].backsUp("sharedpref", "g0_push.xml")));
            facts.put("transfer_push_prefs_backed_up", String.valueOf(ext[1].backsUp("sharedpref", "g0_push.xml")));
            facts.put("cloud_canary_backed_up", String.valueOf(ext[0].backsUp("file", CredentialFiles.CANARY)));
            facts.put("transfer_canary_backed_up", String.valueOf(ext[1].backsUp("file", CredentialFiles.CANARY)));
            ms.add(new Measurement("rules.control_file_in_cloud_backup",
                    String.valueOf(ext[0].backsUp("file", CredentialFiles.CONTROL))));
        }
        if (legacy != null) {
            facts.put("legacy_credential_backed_up", String.valueOf(legacy.backsUp("file", CredentialFiles.CREDENTIAL)));
            facts.put("legacy_push_prefs_backed_up", String.valueOf(legacy.backsUp("sharedpref", "g0_push.xml")));
        }
        ms.add(new Measurement("location.credential_file", "files/" + CredentialFiles.CREDENTIAL + " (domain file)"));

        // Keystore binding. Start from a clean state: key, credential, control, canary of this install.
        f.createKey();
        f.writeAll();
        SecretKey key = f.key();
        facts.put("key_non_exportable", String.valueOf(key != null && key.getEncoded() == null));
        ms.add(new Measurement("keystore.key", key == null ? "missing" : f.keyInfo(key) + ", getEncoded() is "
                + (key.getEncoded() == null ? "null (not exportable)" : "available (EXPORTABLE)")));
        facts.put("decrypt_with_key_ok", String.valueOf(f.credentialReadable()));

        // Lost key: the same file on a phone without the key (alias absent), then on a phone whose new key
        // was created under the same alias.
        byte[] saved = CredentialFiles.readAll(f.file(CredentialFiles.CREDENTIAL));
        f.deleteKey();
        String absent = describeFailure(null, saved);
        f.createKey();
        String otherKey = describeFailure(f.key(), saved);
        facts.put("decrypt_without_key_fails", String.valueOf(absent != null && otherKey != null));
        ms.add(new Measurement("lost_key.file_without_key", absent == null ? "DECRYPTS (unexpected)" : "fails: " + absent));
        ms.add(new Measurement("lost_key.file_with_a_new_key", otherKey == null ? "DECRYPTS (unexpected)" : "fails: " + otherKey));

        // Re-enrollment: write everything anew with the new key.
        CredentialFiles.write(f.file(CredentialFiles.CREDENTIAL), new byte[0]);
        f.writeAll();
        boolean reenroll = f.credentialReadable() && f.whyUnreadable(CredentialFiles.CONTROL) == null;
        facts.put("reenroll_ok", String.valueOf(reenroll));
        ms.add(new Measurement("reenroll.result", reenroll ? "new key, new credential and control file decrypt"
                : "re-enrollment did not produce a readable credential"));

        if (f.presenceKeyExists()) {
            java.security.Key pk = CredentialFiles.keyStoreFor().getKey(CredentialFiles.PRESENCE_ALIAS, null);
            facts.put("presence_key_keystore_only", String.valueOf(pk != null && pk.getEncoded() == null));
        } else {
            facts.put("presence_key_keystore_only", "absent");
        }
    }

    /** @return null if the data decrypts, else the reason it does not */
    private static String describeFailure(SecretKey key, byte[] file) {
        try {
            CredentialFiles.open(key, file);
            return null;
        } catch (GeneralSecurityException | RuntimeException e) {
            return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        }
    }

    // --- 3. restore run ---------------------------------------------------------------------------------------------

    private void restore(ItemHost host) {
        for (Measurement m : host.record().measurements()) {
            if (m.key.equals(FACT + "restore.canary_from_other_install") && "true".equals(m.value)) {
                host.status("a restore result is already recorded; clear the measurements of this item to repeat "
                        + "(the first check re-enrolled the credential, so a second one would not be a restore any more)");
                return;
            }
        }
        Context c = host.activity();
        host.status("reading what came back ...");
        new Thread(() -> {
            try {
                CredentialFiles f = new CredentialFiles(c);
                List<Measurement> ms = new ArrayList<>();
                boolean canaryOther = f.canaryFromOtherInstall();
                ms.add(new Measurement(FACT + "restore.canary_from_other_install", String.valueOf(canaryOther)));
                boolean cred = f.file(CredentialFiles.CREDENTIAL).isFile();
                boolean control = f.file(CredentialFiles.CONTROL).isFile();
                ms.add(new Measurement(FACT + "restore.credential_file_present", String.valueOf(cred)));
                ms.add(new Measurement(FACT + "restore.control_file_present", String.valueOf(control)));
                String why = control ? f.whyUnreadable(CredentialFiles.CONTROL) : null;
                ms.add(new Measurement(FACT + "restore.control_decrypt_fails",
                        control ? String.valueOf(why != null) : "n/a"));
                ms.add(new Measurement("restore.control_decrypt_result", control ? (why == null ? "DECRYPTS" : "fails: " + why)
                        : "file absent"));
                ms.add(new Measurement(FACT + "restore.keystore_key_present", String.valueOf(f.keyExists())));
                ms.add(new Measurement(FACT + "restore.presence_key_present", String.valueOf(f.presenceKeyExists())));
                ms.add(new Measurement("restore.canary_install_id_differs", canaryOther
                        ? "yes: the canary was written by another install" : "no (same install, or no canary)"));
                ms.add(new Measurement(FACT + "restore.restored_files", restoredFiles(c)));
                // Re-enroll from the restored state, after the evidence above is read.
                boolean reenroll;
                try {
                    f.createKey();
                    CredentialFiles.write(f.file(CredentialFiles.CREDENTIAL), new byte[0]);
                    SecretKey k = f.key();
                    CredentialFiles.write(f.file(CredentialFiles.CREDENTIAL),
                            CredentialFiles.seal(k, "g0-test-credential:reenrolled".getBytes(StandardCharsets.UTF_8)));
                    reenroll = f.whyUnreadable(CredentialFiles.CREDENTIAL) == null;
                } catch (GeneralSecurityException | IOException | RuntimeException e) {
                    reenroll = false;
                }
                ms.add(new Measurement(FACT + "restore.reenroll_ok", String.valueOf(reenroll)));
                host.putAll(ms);
                evaluate(host);
                host.status("restore state read; the credential was re-enrolled afterwards");
            } catch (GeneralSecurityException | IOException | RuntimeException e) {
                host.status("could not read the restored state: " + e);
            }
        }, "g0-backup-restore").start();
    }

    private static String restoredFiles(Context c) {
        File log = new File(c.getNoBackupFilesDir(), G0BackupAgent.LOG);
        if (!log.isFile()) {
            return "none logged";
        }
        try {
            StringBuilder sb = new StringBuilder();
            for (String line : new String(CredentialFiles.readAll(log), StandardCharsets.UTF_8).split("\n")) {
                int at = line.indexOf(" restore_file ");
                if (at > 0) {
                    String rest = line.substring(at + " restore_file ".length());
                    sb.append(rest.split(" ")[0]).append(' ');
                }
            }
            return sb.length() == 0 ? "none logged" : sb.toString().trim();
        } catch (IOException e) {
            return "log unreadable";
        }
    }

    private void agentLog(ItemHost host) {
        File log = new File(host.activity().getNoBackupFilesDir(), G0BackupAgent.LOG);
        try {
            String text = log.isFile() ? new String(CredentialFiles.readAll(log), StandardCharsets.UTF_8) : "(empty: the "
                    + "system has not run a backup or restore of this app on this install)";
            String[] lines = text.trim().split("\n");
            StringBuilder last = new StringBuilder();
            for (int i = Math.max(0, lines.length - 20); i < lines.length; i++) {
                last.append(lines[i]).append('\n');
            }
            host.put("backup_agent.log", last.toString().trim());
        } catch (IOException e) {
            host.status("log unreadable: " + e.getMessage());
        }
    }

    // --- evaluation ----------------------------------------------------------------------------------------------------

    private void evaluate(ItemHost host) {
        Map<String, String> facts = new HashMap<>();
        for (Measurement m : host.record().measurements()) {
            if (m.key.startsWith(FACT)) {
                facts.put(m.key.substring(FACT.length()), m.value);
            }
        }
        BackupAssessment.Result r = evaluate(facts);
        host.removePrefixes("criterion.", "summary.", "restore.assessment.");
        host.putAll(r.summary);
        host.suggest(r.verdict, r.reason);
    }

    static BackupAssessment.Result evaluate(Map<String, String> facts) {
        BackupAssessment.Standard s = null;
        if (facts.containsKey("standard.allow_backup")) {
            s = new BackupAssessment.Standard();
            s.allowBackup = bool(facts.get("standard.allow_backup"));
            s.cloudCredentialBackedUp = bool(facts.get("standard.cloud_credential_backed_up"));
            s.transferCredentialBackedUp = bool(facts.get("standard.transfer_credential_backed_up"));
            s.legacyCredentialBackedUp = bool(facts.get("standard.legacy_credential_backed_up"));
            s.cloudPushPrefsBackedUp = bool(facts.get("standard.cloud_push_prefs_backed_up"));
            s.transferPushPrefsBackedUp = bool(facts.get("standard.transfer_push_prefs_backed_up"));
            s.legacyPushPrefsBackedUp = bool(facts.get("standard.legacy_push_prefs_backed_up"));
            s.cloudCanaryBackedUp = bool(facts.get("standard.cloud_canary_backed_up"));
            s.transferCanaryBackedUp = bool(facts.get("standard.transfer_canary_backed_up"));
            s.keyNonExportable = bool(facts.get("standard.key_non_exportable"));
            s.decryptWithKeyOk = bool(facts.get("standard.decrypt_with_key_ok"));
            s.decryptWithoutKeyFails = bool(facts.get("standard.decrypt_without_key_fails"));
            s.reenrollOk = bool(facts.get("standard.reenroll_ok"));
            s.presenceKeyInKeystoreOnly = bool(facts.get("standard.presence_key_keystore_only"));
        }
        BackupAssessment.Restore r = null;
        if (facts.containsKey("restore.canary_from_other_install")) {
            r = new BackupAssessment.Restore();
            r.canaryFromOtherInstall = Boolean.TRUE.equals(bool(facts.get("restore.canary_from_other_install")));
            r.credentialFilePresent = Boolean.TRUE.equals(bool(facts.get("restore.credential_file_present")));
            r.controlFilePresent = Boolean.TRUE.equals(bool(facts.get("restore.control_file_present")));
            r.controlDecryptFails = bool(facts.get("restore.control_decrypt_fails"));
            r.keystoreKeyPresent = Boolean.TRUE.equals(bool(facts.get("restore.keystore_key_present")));
            r.presenceKeyPresent = Boolean.TRUE.equals(bool(facts.get("restore.presence_key_present")));
            r.reenrollOk = bool(facts.get("restore.reenroll_ok"));
            r.restoredFiles = facts.containsKey("restore.restored_files") ? facts.get("restore.restored_files") : "";
        }
        return BackupAssessment.evaluate(s, r);
    }

    private static Boolean bool(String v) {
        return "true".equals(v) ? Boolean.TRUE : "false".equals(v) ? Boolean.FALSE : null;
    }

    /** For the G0-13 item or others that want to know what the item would suggest from a record. */
    static void reevaluate(ItemRecord r, long now) {
        Map<String, String> facts = new HashMap<>();
        for (Measurement m : r.measurements()) {
            if (m.key.startsWith(FACT)) {
                facts.put(m.key.substring(FACT.length()), m.value);
            }
        }
        BackupAssessment.Result a = evaluate(facts);
        Suggestions.apply(r, a.verdict, a.reason, now);
    }
}
