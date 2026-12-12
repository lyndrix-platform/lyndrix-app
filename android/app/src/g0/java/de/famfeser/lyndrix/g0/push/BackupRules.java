package de.famfeser.lyndrix.g0.push;

import java.util.ArrayList;
import java.util.List;

/**
 * The include and exclude lists of one backup rule section (Auto Backup {@code full-backup-content}, or the
 * {@code cloud-backup} and {@code device-transfer} sections of the Android 12 data extraction rules), and the
 * question the checklist needs answered: would a file be part of that backup?
 *
 * <p>Semantics as documented for the rule files: without any include everything of the app is backed up (minus
 * the system's own exclusions); with includes, only those paths; an exclude always wins.</p>
 */
public final class BackupRules {

    public final String name;
    private final List<String[]> includes = new ArrayList<>();
    private final List<String[]> excludes = new ArrayList<>();

    public BackupRules(String name) {
        this.name = name;
    }

    public BackupRules include(String domain, String path) {
        includes.add(new String[] {domain, normalise(path)});
        return this;
    }

    public BackupRules exclude(String domain, String path) {
        excludes.add(new String[] {domain, normalise(path)});
        return this;
    }

    public int includeCount() {
        return includes.size();
    }

    public int excludeCount() {
        return excludes.size();
    }

    private static String normalise(String path) {
        String p = path == null ? "" : path.trim();
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        while (p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }

    private static boolean under(String path, String root) {
        return root.isEmpty() || path.equals(root) || path.startsWith(root + "/");
    }

    /** @return true if the file of that domain and path (relative to the domain's directory) is backed up */
    public boolean backsUp(String domain, String path) {
        String p = normalise(path);
        boolean covered = includes.isEmpty();
        for (String[] inc : includes) {
            if (inc[0].equals(domain) && under(p, inc[1])) {
                covered = true;
            }
        }
        if (!covered) {
            return false;
        }
        for (String[] exc : excludes) {
            if (exc[0].equals(domain) && under(p, exc[1])) {
                return false;
            }
        }
        return true;
    }

    public String describe() {
        StringBuilder sb = new StringBuilder(name).append(": ");
        for (String[] i : includes) {
            sb.append("include ").append(i[0]).append(':').append(i[1]).append("; ");
        }
        for (String[] e : excludes) {
            sb.append("exclude ").append(e[0]).append(':').append(e[1]).append("; ");
        }
        if (includes.isEmpty() && excludes.isEmpty()) {
            sb.append("no entries (everything is backed up)");
        }
        return sb.toString().trim();
    }
}
