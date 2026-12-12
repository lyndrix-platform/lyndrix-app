package de.famfeser.lyndrix.g0.backup;

import android.app.backup.BackupAgent;
import android.app.backup.BackupDataInput;
import android.app.backup.BackupDataOutput;
import android.app.backup.FullBackupDataOutput;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import de.famfeser.lyndrix.g0.report.ReportWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Auto Backup only decides what is saved by the XML rules; this agent keeps the default behaviour and only notes,
 * in the no-backup folder (never backed up itself), that the system ran a backup or restored a file, so the test
 * can show that a backup or restore really took place and which file names the system restored. It never
 * logs a path or a content.
 */
public class G0BackupAgent extends BackupAgent {

    public static final String LOG = "backup_agent.log";

    @Override
    public void onBackup(ParcelFileDescriptor oldState, BackupDataOutput data, ParcelFileDescriptor newState) {
        // Key/value backup is not used: this app backs up files only.
    }

    @Override
    public void onRestore(BackupDataInput data, int appVersionCode, ParcelFileDescriptor newState) {
        // Key/value restore is not used.
    }

    @Override
    public void onFullBackup(FullBackupDataOutput data) throws IOException {
        log("full_backup transport_flags=" + (Build.VERSION.SDK_INT >= 28 ? data.getTransportFlags() : -1));
        super.onFullBackup(data);
    }

    @Override
    public void onRestoreFile(ParcelFileDescriptor data, long size, File destination, int type, long mode, long mtime)
            throws IOException {
        log("restore_file " + (destination == null ? "?" : destination.getName()) + " size=" + size);
        super.onRestoreFile(data, size, destination, type, mode, mtime);
    }

    @Override
    public void onRestoreFinished() {
        log("restore_finished");
    }

    private void log(String line) {
        try (FileOutputStream out = new FileOutputStream(new File(getNoBackupFilesDir(), LOG), true)) {
            out.write((ReportWriter.iso(System.currentTimeMillis()) + " " + line + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // the log is a convenience; a backup must not fail because of it
        }
    }
}
