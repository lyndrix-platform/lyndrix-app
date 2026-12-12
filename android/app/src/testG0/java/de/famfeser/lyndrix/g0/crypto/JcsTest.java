package de.famfeser.lyndrix.g0.crypto;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;

public class JcsTest {

    @Test
    public void sortsKeysAndDropsWhiteSpace() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("b", "2");
        m.put("a", "1");
        assertEquals("{\"a\":\"1\",\"b\":\"2\"}", Jcs.canonicalize(m));
    }

    @Test
    public void sortsByUtf16CodeUnitNotByCodePoint() {
        // U+FF5E (BMP, one unit 0xFF5E) sorts after U+1F600 (surrogate pair, first unit 0xD83D).
        Map<String, String> m = new LinkedHashMap<>();
        m.put("～", "x");
        m.put("😀", "y");
        assertEquals("{\"😀\":\"y\",\"～\":\"x\"}", Jcs.canonicalize(m));
    }

    @Test
    public void escapesOnlyWhatRfc8785Prescribes() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("k", "q\"b\\s/\b\f\n\r\t\u0001\u007fä");
        assertEquals("{\"k\":\"q\\\"b\\\\s/\\b\\f\\n\\r\\t\\u0001\u007fä\"}", Jcs.canonicalize(m));
    }

    @Test
    public void encodesAsUtf8() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("k", "ä");
        byte[] b = Jcs.canonicalBytes(m);
        assertEquals(10, b.length); // nine characters, one of them two bytes in UTF-8
        assertEquals("{\"k\":\"ä\"}", new String(b, StandardCharsets.UTF_8));
    }

    @Test
    public void rejectsNullValue() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("k", null);
        assertThrows(IllegalArgumentException.class, () -> Jcs.canonicalize(m));
    }
}
