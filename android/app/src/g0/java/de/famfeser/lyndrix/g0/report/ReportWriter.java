package de.famfeser.lyndrix.g0.report;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/** Renders the exported report (one JSON document, one Markdown document) from the recorded items. */
public final class ReportWriter {

    /** Bump when the JSON layout changes, so a reader can tell reports apart. */
    public static final int REPORT_VERSION = 2;

    private ReportWriter() {
    }

    /** Immutable input of a report: who ran it, on what, and the items. */
    public static final class Snapshot {
        final long generatedAtMillis;
        final Map<String, String> device;
        final Map<String, String> app;
        final List<ItemRecord> items;

        public Snapshot(long generatedAtMillis, Map<String, String> device, Map<String, String> app,
                        List<ItemRecord> items) {
            this.generatedAtMillis = generatedAtMillis;
            this.device = device;
            this.app = app;
            this.items = items;
        }
    }

    /** ISO-8601 UTC, second precision; empty for a never-touched item. */
    public static String iso(long millis) {
        if (millis <= 0) {
            return "";
        }
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(millis));
    }

    public static String toJson(Snapshot s) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("report_version", REPORT_VERSION);
        root.put("generated_at", iso(s.generatedAtMillis));
        root.put("device", new LinkedHashMap<>(s.device));
        root.put("app", new LinkedHashMap<>(s.app));
        List<Object> items = new ArrayList<>();
        for (ItemRecord r : s.items) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", r.id());
            item.put("title", r.title());
            item.put("result", r.verdict().jsonName());
            if (r.decisionOnly()) {
                item.put("decision_only", true);
            }
            item.put("result_source", r.resultSource());
            item.put("suggested_result", r.suggested() == null ? "" : r.suggested().jsonName());
            item.put("suggested_because", r.suggestedBecause());
            item.put("tester_overrides_suggestion", Suggestions.overridesSuggestion(r));
            item.put("override_note", r.overrideNote());
            List<Object> ms = new ArrayList<>();
            for (ItemRecord.Measurement m : r.measurements()) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("key", m.key);
                one.put("value", m.value);
                ms.add(one);
            }
            item.put("measurements", ms);
            item.put("notes", r.notes());
            item.put("timestamp", iso(r.timestampMillis()));
            items.add(item);
        }
        root.put("items", items);
        return Json.write(root);
    }

    public static String toMarkdown(Snapshot s) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Lyndrix G0 device test report\n\n");
        sb.append("Generated: ").append(iso(s.generatedAtMillis)).append("\n\n");
        appendTable(sb, "Device", s.device);
        appendTable(sb, "App build", s.app);
        sb.append("## Summary\n\n| Item | Result | Measured suggestion | Last change |\n|---|---|---|---|\n");
        for (ItemRecord r : s.items) {
            sb.append("| ").append(cell(r.id() + " " + r.title())).append(" | ")
                    .append(cell(Suggestions.describe(r))).append(" | ")
                    .append(r.suggested() == null ? "" : r.suggested().label())
                    .append(" | ").append(iso(r.timestampMillis())).append(" |\n");
        }
        sb.append('\n');
        for (ItemRecord r : s.items) {
            sb.append("## ").append(r.id()).append(' ').append(r.title()).append("\n\n");
            sb.append("Result: **").append(r.decisionOnly() ? "decision item, decided by the supervisor (no pass rule)"
                    : r.verdict().label()).append("**");
            if (r.timestampMillis() > 0) {
                sb.append(" (").append(iso(r.timestampMillis())).append(')');
            }
            sb.append("\n\n");
            if (r.suggested() != null) {
                sb.append("Measured suggestion: **").append(r.suggested().label()).append("**, because: ")
                        .append(r.suggestedBecause()).append("\n\n");
            }
            if (Suggestions.overridesSuggestion(r)) {
                sb.append("**Tester override:** the result above was chosen by the tester without a ")
                        .append("matching measured suggestion. Reason given: ").append(r.overrideNote()).append("\n\n");
            }
            appendMeasurements(sb, r);
            if (!r.notes().isEmpty()) {
                sb.append("Tester notes:\n\n");
                for (String line : r.notes().split("\n", -1)) {
                    sb.append("> ").append(line).append('\n');
                }
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private static void appendMeasurements(StringBuilder sb, ItemRecord r) {
        if (r.measurements().isEmpty()) {
            return;
        }
        sb.append("| Measurement | Value |\n|---|---|\n");
        List<ItemRecord.Measurement> long_ = new ArrayList<>();
        for (ItemRecord.Measurement m : r.measurements()) {
            if (m.value.length() > 120 || m.value.indexOf('\n') >= 0) {
                long_.add(m);
            } else {
                sb.append("| ").append(cell(m.key)).append(" | ").append(cell(m.value)).append(" |\n");
            }
        }
        sb.append('\n');
        for (ItemRecord.Measurement m : long_) {
            sb.append(m.key).append(":\n\n```\n").append(m.value.replace("```", "'''")).append("\n```\n\n");
        }
    }

    private static void appendTable(StringBuilder sb, String title, Map<String, String> values) {
        sb.append("## ").append(title).append("\n\n| Field | Value |\n|---|---|\n");
        for (Map.Entry<String, String> e : values.entrySet()) {
            sb.append("| ").append(cell(e.getKey())).append(" | ").append(cell(e.getValue())).append(" |\n");
        }
        sb.append('\n');
    }

    /** Makes a string safe inside a Markdown table cell. */
    static String cell(String s) {
        return s.replace("|", "\\|").replace("\n", " ");
    }
}
