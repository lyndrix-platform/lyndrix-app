package de.famfeser.lyndrix.g0.report;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SuggestionsTest {

    @Test
    public void verdictFollowsTheSuggestionWhileNotRun() {
        ItemRecord r = new ItemRecord("x", "x");
        Suggestions.apply(r, Verdict.NOT_RUN, "open", 1);
        assertEquals(Verdict.NOT_RUN, r.verdict());
        Suggestions.apply(r, Verdict.PASS, "ok", 2);
        assertEquals(Verdict.PASS, r.verdict());
        Suggestions.apply(r, Verdict.FAIL, "broke", 3);
        assertEquals(Verdict.FAIL, r.verdict());
    }

    @Test
    public void testersChoiceIsNotOverwritten() {
        ItemRecord r = new ItemRecord("x", "x");
        Suggestions.apply(r, Verdict.PASS, "ok", 1);
        r.setVerdict(Verdict.CHANGED, 2); // the tester decides differently
        Suggestions.apply(r, Verdict.FAIL, "later run", 3);
        assertEquals(Verdict.CHANGED, r.verdict());
        assertEquals("fail", r.measurements().get(0).value);
    }
}
