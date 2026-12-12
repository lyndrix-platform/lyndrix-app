package de.famfeser.lyndrix.g0.backup;

import android.content.Context;
import de.famfeser.lyndrix.g0.push.BackupRules;
import java.io.IOException;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

/** Reads the app's own backup rule resources into {@link BackupRules} so the rules can be questioned. */
public final class RulesReader {

    public static final String DATA_EXTRACTION = "g0_data_extraction_rules";
    public static final String FULL_BACKUP = "g0_backup_content";

    private RulesReader() {
    }

    /** @return {cloud-backup, device-transfer}, or null if the resource is not in the app */
    public static BackupRules[] dataExtraction(Context c) {
        int id = c.getResources().getIdentifier(DATA_EXTRACTION, "xml", c.getPackageName());
        if (id == 0) {
            return null;
        }
        BackupRules cloud = new BackupRules("cloud-backup (Android 12+)");
        BackupRules transfer = new BackupRules("device-transfer (Android 12+)");
        try (XmlResourceGuard g = new XmlResourceGuard(c.getResources().getXml(id))) {
            BackupRules current = null;
            XmlPullParser p = g.parser;
            for (int e = p.getEventType(); e != XmlPullParser.END_DOCUMENT; e = p.next()) {
                if (e != XmlPullParser.START_TAG) {
                    continue;
                }
                String name = p.getName();
                if ("cloud-backup".equals(name)) {
                    current = cloud;
                } else if ("device-transfer".equals(name)) {
                    current = transfer;
                } else if (current != null) {
                    add(current, p);
                }
            }
        } catch (XmlPullParserException | IOException e) {
            return null;
        }
        return new BackupRules[] {cloud, transfer};
    }

    /** The Auto Backup rules of Android 11 and older ({@code android:fullBackupContent}). */
    public static BackupRules legacy(Context c) {
        int id = c.getResources().getIdentifier(FULL_BACKUP, "xml", c.getPackageName());
        if (id == 0) {
            return null;
        }
        BackupRules rules = new BackupRules("full-backup-content (Android 11 and older)");
        try (XmlResourceGuard g = new XmlResourceGuard(c.getResources().getXml(id))) {
            XmlPullParser p = g.parser;
            for (int e = p.getEventType(); e != XmlPullParser.END_DOCUMENT; e = p.next()) {
                if (e == XmlPullParser.START_TAG) {
                    add(rules, p);
                }
            }
        } catch (XmlPullParserException | IOException e) {
            return null;
        }
        return rules;
    }

    private static void add(BackupRules rules, XmlPullParser p) {
        String domain = p.getAttributeValue(null, "domain");
        String path = p.getAttributeValue(null, "path");
        if (domain == null) {
            return;
        }
        if ("include".equals(p.getName())) {
            rules.include(domain, path);
        } else if ("exclude".equals(p.getName())) {
            rules.exclude(domain, path);
        }
    }

    /** XmlResourceParser is not AutoCloseable on every API level; this makes try-with-resources work. */
    private static final class XmlResourceGuard implements AutoCloseable {
        final android.content.res.XmlResourceParser parser;

        XmlResourceGuard(android.content.res.XmlResourceParser parser) {
            this.parser = parser;
        }

        @Override
        public void close() {
            parser.close();
        }
    }
}
