package de.famfeser.lyndrix.g0.push;

import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * Plaintext of a G0 test message, the same on the sender (Python) and on the phone:
 * {@code G0|1|kind|run|seq|total|sent_at_ms|priority|label|text}. The text is last and may contain "|".
 * {@code sent_at_ms} is the sender's wall clock, so a delay is only as good as the two clocks.
 */
public final class PushPayload {

    public static final String KIND_TIMING = "timing";
    public static final String KIND_NOTIFICATION = "notification";
    public static final String KIND_WAKE = "wake";
    public static final String KIND_SIZE = "size";
    public static final String KIND_RIGHTS = "rights";

    public final String kind;
    public final String run;
    public final int seq;
    public final int total;
    public final long sentAtMs;
    public final String priority;
    public final String label;
    public final String text;

    private PushPayload(String kind, String run, int seq, int total, long sentAtMs, String priority, String label,
                        String text) {
        this.kind = kind;
        this.run = run;
        this.seq = seq;
        this.total = total;
        this.sentAtMs = sentAtMs;
        this.priority = priority;
        this.label = label;
        this.text = text;
    }

    public static PushPayload of(String kind, String run, int seq, int total, long sentAtMs, String priority,
                                 String label, String text) {
        return new PushPayload(kind, run, seq, total, sentAtMs, priority, label, text);
    }

    /** @return the payload, or null when the bytes are not a G0 test message (the caller records "unparsed") */
    public static PushPayload parse(byte[] plaintext) {
        String s;
        try {
            s = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(plaintext)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
        String[] f = s.split("\\|", 10);
        if (f.length != 10 || !"G0".equals(f[0]) || !"1".equals(f[1])) {
            return null;
        }
        try {
            return new PushPayload(f[2], f[3], Integer.parseInt(f[4]), Integer.parseInt(f[5]),
                    Long.parseLong(f[6]), f[7], f[8], f[9]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public byte[] toBytes() {
        return ("G0|1|" + kind + "|" + run + "|" + seq + "|" + total + "|" + sentAtMs + "|" + priority + "|" + label
                + "|" + text).getBytes(StandardCharsets.UTF_8);
    }
}
