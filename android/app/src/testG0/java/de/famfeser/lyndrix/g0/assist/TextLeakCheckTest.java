package de.famfeser.lyndrix.g0.assist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class TextLeakCheckTest {

    private static final Set<String> LABELS = new HashSet<>(Arrays.asList("Assistant", "Speaking", "Unlock"));

    @Test
    public void labelsOnlyIsClean() {
        TextLeakCheck c = TextLeakCheck.scan(Arrays.asList("Assistant", " Speaking ", "", null), "G0CANARY-1", LABELS);
        assertFalse(c.canaryVisible);
        assertTrue(c.unexpected.isEmpty());
        assertEquals("none", c.unexpectedSummary());
    }

    @Test
    public void theCanaryInsideALongerTextIsFound() {
        TextLeakCheck c = TextLeakCheck.scan(Arrays.asList("Assistant", "You said: G0CANARY-1 please"), "G0CANARY-1", LABELS);
        assertTrue(c.canaryVisible);
        assertTrue(c.unexpected.isEmpty());
    }

    @Test
    public void aTextOutsideTheLabelListIsReportedWithoutItsContent() {
        TextLeakCheck c = TextLeakCheck.scan(Arrays.asList("Assistant", "something else"), "G0CANARY-1", LABELS);
        assertFalse(c.canaryVisible);
        assertEquals(1, c.unexpected.size());
        assertEquals("1 text(s) not on the label list", c.unexpectedSummary());
    }

    @Test
    public void anEmptyCanaryNeverMatches() {
        assertFalse(TextLeakCheck.scan(Arrays.asList("Assistant"), "", LABELS).canaryVisible);
        assertFalse(TextLeakCheck.scan(Arrays.asList("Assistant"), null, LABELS).canaryVisible);
    }
}
