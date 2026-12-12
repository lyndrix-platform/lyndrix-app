package de.famfeser.lyndrix.g0.ui;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import androidx.core.content.FileProvider;
import de.famfeser.lyndrix.g0.G0Store;
import de.famfeser.lyndrix.g0.report.ReportWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Writes the JSON and Markdown report into the app's files folder and opens the share sheet for both. */
final class ReportExporter {

    private ReportExporter() {
    }

    /** @return the two written files (JSON first) */
    static File[] write(Context c) throws IOException {
        long now = System.currentTimeMillis();
        ReportWriter.Snapshot snap = new ReportWriter.Snapshot(now, DeviceInfo.device(c), DeviceInfo.app(c),
                G0Store.get(c).all());
        File dir = new File(c.getFilesDir(), "g0-reports");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("cannot create " + dir);
        }
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        String base = "g0-report-" + sanitize(Build.MODEL) + "-" + f.format(new Date(now));
        File json = new File(dir, base + ".json");
        File md = new File(dir, base + ".md");
        writeUtf8(json, ReportWriter.toJson(snap));
        writeUtf8(md, ReportWriter.toMarkdown(snap));
        return new File[] {json, md};
    }

    private static void writeUtf8(File f, String content) throws IOException {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    static void share(Context c, File[] files) {
        ArrayList<Uri> uris = new ArrayList<>();
        ClipData clip = null;
        for (File f : files) {
            Uri u = FileProvider.getUriForFile(c, c.getPackageName() + ".g0share", f);
            uris.add(u);
            if (clip == null) {
                clip = ClipData.newRawUri("G0 report", u);
            } else {
                clip.addItem(new ClipData.Item(u));
            }
        }
        Intent send = new Intent(Intent.ACTION_SEND_MULTIPLE);
        send.setType("text/*");
        send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        send.putExtra(Intent.EXTRA_SUBJECT, "Lyndrix G0 report");
        send.setClipData(clip);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        c.startActivity(Intent.createChooser(send, "Share G0 report"));
    }

    private static String sanitize(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            b.append(Character.isLetterOrDigit(ch) && ch < 128 ? ch : '_');
        }
        return b.toString();
    }
}
