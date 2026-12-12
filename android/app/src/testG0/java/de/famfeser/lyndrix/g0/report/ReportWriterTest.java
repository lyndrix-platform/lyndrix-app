package de.famfeser.lyndrix.g0.report;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class ReportWriterTest {

    private static ReportWriter.Snapshot sample() {
        Map<String, String> device = new LinkedHashMap<>();
        device.put("model", "Test \"Phone\"");
        Map<String, String> app = new LinkedHashMap<>();
        app.put("version_name", "0.3.0-g0");
        ItemRecord a = new ItemRecord("G0-7", "Crypto");
        a.setVerdict(Verdict.PASS, 1_700_000_000_000L);
        a.put("check.one", "ok", 1_700_000_000_000L);
        a.put("vector", "line1\nline2", 1_700_000_000_000L);
        a.setNotes("first\nsecond | pipe", 1_700_000_000_000L);
        ItemRecord b = new ItemRecord("G0-1", "Push");
        b.setVerdict(Verdict.NOT_IN_BUILD, 0);
        List<ItemRecord> items = new ArrayList<>();
        items.add(a);
        items.add(b);
        return new ReportWriter.Snapshot(1_700_000_000_000L, device, app, items);
    }

    @Test
    public void isoIsUtcSecondPrecision() {
        assertEquals("2023-11-14T22:13:20Z", ReportWriter.iso(1_700_000_000_000L));
        assertEquals("", ReportWriter.iso(0));
    }

    @Test
    public void jsonCarriesEveryRequiredField() {
        String json = ReportWriter.toJson(sample());
        assertTrue(json, json.contains("\"report_version\": 2"));
        assertTrue(json.contains("\"model\": \"Test \\\"Phone\\\"\""));
        assertTrue(json.contains("\"id\": \"G0-7\""));
        assertTrue(json.contains("\"result\": \"pass\""));
        assertTrue(json.contains("\"result\": \"not_in_this_build\""));
        assertTrue(json.contains("\"value\": \"line1\\nline2\""));
        assertTrue(json.contains("\"notes\": \"first\\nsecond | pipe\""));
        assertTrue(json.contains("\"timestamp\": \"2023-11-14T22:13:20Z\""));
    }

    @Test
    public void markdownHasSummaryTableNotesAndFencedLongValues() {
        String md = ReportWriter.toMarkdown(sample());
        assertTrue(md, md.contains("| G0-7 Crypto | pass |  | 2023-11-14T22:13:20Z |"));
        assertTrue(md.contains("| G0-1 Push | not in this build |  |  |"));
        assertTrue(md.contains("| check.one | ok |"));
        assertTrue(md.contains("vector:\n\n```\nline1\nline2\n```"));
        assertTrue(md.contains("> first\n> second | pipe"));
        assertTrue(md.contains("| model | Test \"Phone\" |"));
    }

    @Test
    public void anOverrideIsVisibleInJsonAndMarkdown() {
        ItemRecord r = new ItemRecord("G0-13", "Keystore");
        Suggestions.apply(r, Verdict.FAIL, "key signed without authentication", 1_700_000_000_000L);
        Suggestions.choose(r, Verdict.PASS, "retest on the second phone showed it refused", 1_700_000_000_000L);
        List<ItemRecord> items = new ArrayList<>();
        items.add(r);
        ReportWriter.Snapshot s = new ReportWriter.Snapshot(1_700_000_000_000L, new LinkedHashMap<String, String>(),
                new LinkedHashMap<String, String>(), items);
        String json = ReportWriter.toJson(s);
        assertTrue(json, json.contains("\"result\": \"pass\""));
        assertTrue(json.contains("\"result_source\": \"tester\""));
        assertTrue(json.contains("\"suggested_result\": \"fail\""));
        assertTrue(json.contains("\"tester_overrides_suggestion\": true"));
        assertTrue(json.contains("\"override_note\": \"retest on the second phone showed it refused\""));
        String md = ReportWriter.toMarkdown(s);
        assertTrue(md, md.contains("pass (tester overrides fail)"));
        assertTrue(md.contains("**Tester override:**"));
        assertTrue(md.contains("retest on the second phone showed it refused"));
        assertTrue(md.contains("Measured suggestion: **fail**"));
    }

    @Test
    public void putReplacesAnExistingKeyInPlace() {
        ItemRecord r = new ItemRecord("x", "x");
        r.put("a", "1", 1);
        r.put("b", "2", 2);
        r.put("a", "3", 3);
        assertEquals(2, r.measurements().size());
        assertEquals("3", r.measurements().get(0).value);
        assertEquals(3, r.timestampMillis());
    }

    @Test
    public void verdictParsingFallsBackToNotRun() {
        assertEquals(Verdict.CHANGED, Verdict.fromJsonName("changed"));
        assertEquals(Verdict.NOT_RUN, Verdict.fromJsonName("nonsense"));
        assertEquals(Verdict.NOT_RUN, Verdict.fromJsonName(null));
    }

    @Test
    public void jsonEscapesControlCharacters() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("k", "a\u0001b\tc");
        assertEquals("{\n  \"k\": \"a\\u0001b\\tc\"\n}\n", Json.write(m));
    }
}
