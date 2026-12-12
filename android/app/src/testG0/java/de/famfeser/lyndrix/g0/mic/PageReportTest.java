package de.famfeser.lyndrix.g0.mic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PageReportTest {

    @Test
    public void unquotesTheJavascriptResult() {
        assertEquals("a=1;b=2", PageReport.unquote("\"a=1;b=2\""));
        assertEquals("x\"y", PageReport.unquote("\"x\\\"y\""));
        assertEquals("A", PageReport.unquote("\"\\u0041\""));
        assertEquals("", PageReport.unquote("null"));
        assertEquals("", PageReport.unquote(null));
        assertEquals("", PageReport.unquote("\"unterminated"));
        assertEquals("", PageReport.unquote("\"bad \\q escape\""));
        assertEquals("", PageReport.unquote("\"\\u00\""));
    }

    @Test
    public void keepsOnlyKnownKeysWithCleanValues() {
        PageReport r = PageReport.parse("page=g0-mic-1;secure=1;evil=1;cap=err_NotAllowedError;peak_milli=12;"
                + "tone=<script>;samples=1 2;aud=ok");
        assertEquals("g0-mic-1", r.get("page"));
        assertEquals("1", r.get("secure"));
        assertEquals("err_NotAllowedError", r.get("cap"));
        assertEquals("ok", r.get("aud"));
        assertEquals("", r.get("evil"));
        assertEquals("", r.get("tone"));
        assertEquals("", r.get("samples"));
        assertEquals(12, r.getLong("peak_milli", -1));
    }

    @Test
    public void refusesTooLongInput() {
        assertTrue(PageReport.parse("page=" + "a".repeat(PageReport.MAX_RAW)).isEmpty());
        assertTrue(PageReport.parse("cap=" + "a".repeat(700)).isEmpty());
        assertTrue(PageReport.parse(null).isEmpty());
    }

    @Test
    public void countsOnlyBucketsCompletelyInsideThePause() {
        PageReport r = PageReport.parse("b0=100000;buckets=0:375,1:375,2:375,3:375,4:375");
        // pause from 101500 to 104200: buckets 2 (102000..103000) and 3 (103000..104000) lie inside
        assertEquals(750, r.blocksInside(101_500, 104_200));
        assertEquals(0, r.blocksInside(100_500, 100_900)); // pause shorter than a bucket
        assertEquals(1875, r.blocksInside(99_000, 110_000));
        assertEquals(0, r.blocksInside(104_200, 101_500));
    }

    @Test
    public void noBucketsMeansNoEvidenceOfCapture() {
        assertEquals(0, PageReport.parse("page=g0-mic-1").blocksInside(0, 1_000_000));
        assertEquals(0, PageReport.parse("b0=5;buckets=x:y,3:").blocksInside(0, 1_000_000));
    }
}
