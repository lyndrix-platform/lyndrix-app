package de.famfeser.lyndrix.g0.report;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SuggestionsTest {

    @Test
    public void verdictFollowsTheSuggestionWhileNotRunOrSuggested() {
        ItemRecord r = new ItemRecord("x", "x");
        Suggestions.apply(r, Verdict.NOT_RUN, "open", 1);
        assertEquals(Verdict.NOT_RUN, r.verdict());
        Suggestions.apply(r, Verdict.PASS, "ok", 2);
        assertEquals(Verdict.PASS, r.verdict());
        Suggestions.apply(r, Verdict.FAIL, "broke", 3);
        assertEquals(Verdict.FAIL, r.verdict());
        assertEquals(Suggestions.SOURCE_SUGGESTED, r.resultSource());
        assertFalse(Suggestions.overridesSuggestion(r));
    }

    @Test
    public void testerOverrideNeedsAReasonAndIsRecorded() {
        ItemRecord r = new ItemRecord("x", "x");
        Suggestions.apply(r, Verdict.FAIL, "measured fail", 1);
        assertTrue(Suggestions.needsOverrideNote(r, Verdict.PASS));
        assertFalse(Suggestions.choose(r, Verdict.PASS, "  ", 2));
        assertEquals(Verdict.FAIL, r.verdict());
        assertFalse(Suggestions.choose(r, Verdict.PASS, null, 2));
        assertTrue(Suggestions.choose(r, Verdict.PASS, "device quirk, see notes", 3));
        assertEquals(Verdict.PASS, r.verdict());
        assertTrue(Suggestions.overridesSuggestion(r));
        assertEquals("device quirk, see notes", r.overrideNote());
        assertEquals(Verdict.FAIL, r.suggested());
        assertEquals("pass (tester overrides fail)", Suggestions.describe(r));
    }

    @Test
    public void testersChoiceIsNotOverwrittenByALaterSuggestion() {
        ItemRecord r = new ItemRecord("x", "x");
        Suggestions.apply(r, Verdict.PASS, "ok", 1);
        assertTrue(Suggestions.choose(r, Verdict.CHANGED, "works differently", 2));
        Suggestions.apply(r, Verdict.FAIL, "later run", 3);
        assertEquals(Verdict.CHANGED, r.verdict());
        assertEquals(Verdict.FAIL, r.suggested());
        assertTrue(Suggestions.overridesSuggestion(r));
    }

    @Test
    public void confirmingTheSuggestionIsNotAnOverrideAndKeepsFollowing() {
        ItemRecord r = new ItemRecord("x", "x");
        Suggestions.apply(r, Verdict.PASS, "ok", 1);
        assertTrue(Suggestions.choose(r, Verdict.PASS, "", 2));
        assertFalse(Suggestions.overridesSuggestion(r));
        Suggestions.apply(r, Verdict.FAIL, "later", 3);
        assertEquals(Verdict.FAIL, r.verdict());
    }

    @Test
    public void choosingWithoutAnySuggestionIsAnOverrideWithAMandatoryNote() {
        ItemRecord r = new ItemRecord("x", "x");
        assertTrue(Suggestions.needsOverrideNote(r, Verdict.PASS));
        assertFalse(Suggestions.choose(r, Verdict.PASS, " ", 1));
        assertEquals(Verdict.NOT_RUN, r.verdict());
        assertTrue(Suggestions.choose(r, Verdict.PASS, "checked by hand", 2));
        assertEquals(Suggestions.SOURCE_TESTER, r.resultSource());
        assertTrue(Suggestions.overridesSuggestion(r));
        assertEquals("checked by hand", r.overrideNote());
        assertEquals("pass (tester override, no measured suggestion)", Suggestions.describe(r));
    }

    @Test
    public void notRunNeedsNoReasonEvenWithoutSuggestion() {
        ItemRecord r = new ItemRecord("x", "x");
        assertFalse(Suggestions.needsOverrideNote(r, Verdict.NOT_RUN));
        assertTrue(Suggestions.choose(r, Verdict.NOT_RUN, "", 1));
        assertFalse(Suggestions.overridesSuggestion(r));
    }

    @Test
    public void clearingMeasurementsAlsoClearsTheVerdictAndTheOverride() {
        ItemRecord r = new ItemRecord("x", "x");
        r.put("a", "1", 1);
        Suggestions.apply(r, Verdict.FAIL, "fail", 2);
        Suggestions.choose(r, Verdict.PASS, "because", 3);
        r.setNotes("keep me", 4);
        r.clearMeasurements(5);
        assertEquals(Verdict.NOT_RUN, r.verdict());
        assertNull(r.suggested());
        assertEquals("", r.overrideNote());
        assertEquals("", r.resultSource());
        assertTrue(r.measurements().isEmpty());
        assertEquals("keep me", r.notes());
    }

    @Test
    public void notInBuildSurvivesClearing() {
        ItemRecord r = new ItemRecord("x", "x");
        r.setVerdict(Verdict.NOT_IN_BUILD, 0);
        r.clearMeasurements(5);
        assertEquals(Verdict.NOT_IN_BUILD, r.verdict());
    }

    @Test
    public void resettingTheSuggestionReleasesAFollowingVerdictButNotTheTesters() {
        ItemRecord r = new ItemRecord("x", "x");
        Suggestions.apply(r, Verdict.PASS, "ok", 1);
        Suggestions.resetSuggestion(r, 2);
        assertEquals(Verdict.NOT_RUN, r.verdict());
        assertNull(r.suggested());
        Suggestions.apply(r, Verdict.FAIL, "fail", 3);
        Suggestions.choose(r, Verdict.PASS, "why", 4);
        Suggestions.resetSuggestion(r, 5);
        assertEquals(Verdict.PASS, r.verdict());
        assertNull(r.suggested());
        // the tester's verdict now stands without any measured suggestion: still flagged, note kept
        assertTrue(Suggestions.overridesSuggestion(r));
        assertEquals("why", r.overrideNote());
    }

    @Test
    public void removePrefixDropsOnlyMatchingKeys() {
        ItemRecord r = new ItemRecord("x", "x");
        r.put("sign.a", "1", 1);
        r.put("sign.b", "2", 1);
        r.put("key_check.1", "x", 1);
        assertEquals(2, r.removePrefix("sign.", 2).size());
        assertEquals(1, r.measurements().size());
        assertTrue(r.remove("key_check.1"));
        assertFalse(r.remove("key_check.1"));
    }
}
