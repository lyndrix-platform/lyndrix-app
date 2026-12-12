package de.famfeser.lyndrix.g0.push;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.report.Verdict;
import org.junit.Test;

public class BackupTest {

    private static final String CRED = "g0_backup_test/credentials/credential.enc";
    private static final String CANARY = "g0_backup_test/canary.txt";

    @Test
    public void includeListLimitsTheBackupAndExcludeWins() {
        BackupRules r = new BackupRules("t").include("file", "g0_backup_test").exclude("file", "g0_backup_test/credentials");
        assertTrue(r.backsUp("file", CANARY));
        assertFalse(r.backsUp("file", CRED));
        assertFalse(r.backsUp("file", "other/file.txt"));
        assertFalse(r.backsUp("sharedpref", "g0_backup_test"));
        assertFalse(r.backsUp("file", "g0_backup_testing/x"));
    }

    @Test
    public void withoutIncludesEverythingIsBackedUp() {
        BackupRules r = new BackupRules("t");
        assertTrue(r.backsUp("file", CRED));
        assertTrue(r.exclude("file", "g0_backup_test/credentials/").backsUp("file", CANARY));
        assertFalse(r.backsUp("file", CRED));
        assertTrue(r.describe().contains("exclude file:g0_backup_test/credentials"));
    }

    private static BackupAssessment.Standard goodStandard() {
        BackupAssessment.Standard s = new BackupAssessment.Standard();
        s.allowBackup = true;
        s.cloudCredentialBackedUp = false;
        s.transferCredentialBackedUp = false;
        s.legacyCredentialBackedUp = false;
        s.cloudPushPrefsBackedUp = false;
        s.transferPushPrefsBackedUp = false;
        s.legacyPushPrefsBackedUp = false;
        s.cloudCanaryBackedUp = true;
        s.transferCanaryBackedUp = true;
        s.keyNonExportable = true;
        s.decryptWithKeyOk = true;
        s.decryptWithoutKeyFails = true;
        s.reenrollOk = true;
        return s;
    }

    private static BackupAssessment.Restore goodRestore() {
        BackupAssessment.Restore r = new BackupAssessment.Restore();
        r.canaryFromOtherInstall = true;
        r.controlFilePresent = true;
        r.controlDecryptFails = true;
        r.reenrollOk = true;
        return r;
    }

    @Test
    public void standardRunAloneIsAtMostPartial() {
        BackupAssessment.Result r = BackupAssessment.evaluate(goodStandard(), null);
        assertEquals(r.reason, Verdict.CHANGED, r.verdict);
        assertTrue(r.reason, r.reason.contains("no real backup and restore was observed"));
    }

    @Test
    public void notMeasuredIsNotRun() {
        assertEquals(Verdict.NOT_RUN, BackupAssessment.evaluate(null, null).verdict);
        BackupAssessment.Standard s = goodStandard();
        s.keyNonExportable = null;
        assertEquals(Verdict.NOT_RUN, BackupAssessment.evaluate(s, null).verdict);
    }

    @Test
    public void aCredentialInTheBackupRulesFails() {
        BackupAssessment.Standard s = goodStandard();
        s.cloudCredentialBackedUp = true;
        BackupAssessment.Result r = BackupAssessment.evaluate(s, null);
        assertEquals(Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("adjust the backup rules"));
        s = goodStandard();
        s.cloudCanaryBackedUp = false; // exclude-all rules would hide a broken restore test
        assertEquals(Verdict.FAIL, BackupAssessment.evaluate(s, null).verdict);
    }

    @Test
    public void aKeyThatCanBeReadOrAFileThatDecryptsWithoutItFails() {
        BackupAssessment.Standard s = goodStandard();
        s.keyNonExportable = false;
        assertEquals(Verdict.FAIL, BackupAssessment.evaluate(s, null).verdict);
        s = goodStandard();
        s.decryptWithoutKeyFails = false;
        assertEquals(Verdict.FAIL, BackupAssessment.evaluate(s, null).verdict);
        s = goodStandard();
        s.presenceKeyInKeystoreOnly = false;
        assertEquals(Verdict.FAIL, BackupAssessment.evaluate(s, null).verdict);
    }

    @Test
    public void aRealRestoreWithNothingLeftPasses() {
        assertEquals(Verdict.PASS, BackupAssessment.evaluate(goodStandard(), goodRestore()).verdict);
    }

    @Test
    public void aRestoredInstallReachesPassFromTheRestoreEvidenceAlone() {
        // The app cannot produce standard facts on a restored install: the restore result must decide alone.
        BackupAssessment.Result r = BackupAssessment.evaluate(null, goodRestore());
        assertEquals(r.reason, Verdict.PASS, r.verdict);
        assertTrue(r.reason, r.reason.contains("old phone's report"));
    }

    @Test
    public void aRestoredInstallStillFailsOnSurvivingCredentials() {
        BackupAssessment.Restore x = goodRestore();
        x.keystoreKeyPresent = true;
        assertEquals(Verdict.FAIL, BackupAssessment.evaluate(null, x).verdict);
    }

    @Test
    public void pushPreferencesInTheBackupFailTheStandardRun() {
        BackupAssessment.Standard s = goodStandard();
        s.cloudPushPrefsBackedUp = true;
        BackupAssessment.Result r = BackupAssessment.evaluate(s, null);
        assertEquals(r.reason, Verdict.FAIL, r.verdict);
        assertTrue(r.reason, r.reason.contains("push preferences"));
        s = goodStandard();
        s.legacyPushPrefsBackedUp = null;
        assertEquals(Verdict.NOT_RUN, BackupAssessment.evaluate(s, null).verdict);
    }

    @Test
    public void noRestoreEvidenceAndNoStandardRunIsNotRun() {
        assertEquals(Verdict.NOT_RUN, BackupAssessment.evaluate(null, null).verdict);
    }

    @Test
    public void whatSurvivesARestoreFails() {
        BackupAssessment.Restore r = goodRestore();
        r.credentialFilePresent = true;
        assertEquals(Verdict.FAIL, BackupAssessment.evaluate(goodStandard(), r).verdict);
        r = goodRestore();
        r.presenceKeyPresent = true;
        assertEquals(Verdict.FAIL, BackupAssessment.evaluate(goodStandard(), r).verdict);
        r = goodRestore();
        r.keystoreKeyPresent = true;
        assertEquals(Verdict.FAIL, BackupAssessment.evaluate(goodStandard(), r).verdict);
        r = goodRestore();
        r.controlDecryptFails = false;
        assertEquals(Verdict.FAIL, BackupAssessment.evaluate(goodStandard(), r).verdict);
        r = goodRestore();
        r.reenrollOk = false;
        assertEquals(Verdict.FAIL, BackupAssessment.evaluate(goodStandard(), r).verdict);
    }

    @Test
    public void anAbsentCredentialProvesNothingWithoutAnObservedRestore() {
        BackupAssessment.Restore r = goodRestore();
        r.canaryFromOtherInstall = false;
        BackupAssessment.Result res = BackupAssessment.evaluate(goodStandard(), r);
        assertEquals(res.reason, Verdict.CHANGED, res.verdict);
        r = goodRestore();
        r.controlFilePresent = false;
        assertEquals(Verdict.CHANGED, BackupAssessment.evaluate(goodStandard(), r).verdict);
    }
}
