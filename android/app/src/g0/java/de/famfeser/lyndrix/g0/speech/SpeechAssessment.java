package de.famfeser.lyndrix.g0.speech;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Turns the G0-12 measurements into a <em>suggested</em> verdict per direction. The tester decides;
 * this only keeps the suggestion consistent and explains it. It cannot judge quality by ear, only the
 * word error rate of the sentence that was read out.
 */
public final class SpeechAssessment {

    /** Measurement keys the assessment reads (written by the G0-12 item). */
    public static final String STT_CREATED = "stt.on_device_recognizer_created";
    public static final String STT_GERMAN_INSTALLED = "stt.german.installed_on_device";
    public static final String STT_GERMAN_SUPPORTED = "stt.german.supported_on_device";
    public static final String STT_OFFLINE_BEST_WER = "stt.offline.best_wer";
    public static final String TTS_OFFLINE_VOICES = "tts.german_offline_voices";
    public static final String TTS_OFFLINE_SPOKE = "tts.offline.spoke_ok";

    /** Word error rate up to which on-device recognition counts as usable for a short command. */
    public static final double MAX_USABLE_WER = 0.25;

    public static final class Assessment {
        public final Verdict stt;
        public final Verdict tts;
        public final Verdict overall;
        public final List<String> reasons;

        Assessment(Verdict stt, Verdict tts, List<String> reasons) {
            this.stt = stt;
            this.tts = tts;
            this.reasons = reasons;
            this.overall = combine(stt, tts);
        }
    }

    private SpeechAssessment() {
    }

    public static Assessment evaluate(Map<String, String> m) {
        List<String> why = new ArrayList<>();
        return new Assessment(stt(m, why), tts(m, why), why);
    }

    private static Verdict stt(Map<String, String> m, List<String> why) {
        if ("false".equals(m.get(STT_CREATED))) {
            why.add("STT: no on-device recognizer could be created");
            return Verdict.FAIL;
        }
        if ("false".equals(m.get(STT_GERMAN_INSTALLED))) {
            if ("true".equals(m.get(STT_GERMAN_SUPPORTED))) {
                why.add("STT: German is supported on device but not installed (model download needed)");
                return Verdict.CHANGED;
            }
            why.add("STT: German is not supported by the on-device recognizer");
            return Verdict.FAIL;
        }
        String wer = m.get(STT_OFFLINE_BEST_WER);
        if (wer == null) {
            why.add("STT: no offline recognition run recorded yet");
            return Verdict.NOT_RUN;
        }
        double w;
        try {
            w = Double.parseDouble(wer);
        } catch (NumberFormatException e) {
            why.add("STT: unreadable offline word error rate");
            return Verdict.NOT_RUN;
        }
        if (w <= MAX_USABLE_WER) {
            why.add("STT: offline word error rate " + wer + " is within " + MAX_USABLE_WER);
            return Verdict.PASS;
        }
        why.add("STT: offline word error rate " + wer + " is above " + MAX_USABLE_WER + " (quality)");
        return Verdict.CHANGED;
    }

    private static Verdict tts(Map<String, String> m, List<String> why) {
        String count = m.get(TTS_OFFLINE_VOICES);
        if (count == null) {
            why.add("TTS: voices not inspected yet");
            return Verdict.NOT_RUN;
        }
        if ("0".equals(count)) {
            why.add("TTS: no German voice that works without a connection");
            return Verdict.FAIL;
        }
        if ("true".equals(m.get(TTS_OFFLINE_SPOKE))) {
            why.add("TTS: spoke German with an offline voice while offline");
            return Verdict.PASS;
        }
        why.add("TTS: offline voice exists, but no spoken run while offline recorded yet");
        return Verdict.NOT_RUN;
    }

    static Verdict combine(Verdict a, Verdict b) {
        if (a == Verdict.FAIL || b == Verdict.FAIL) {
            return Verdict.FAIL;
        }
        if (a == Verdict.NOT_RUN || b == Verdict.NOT_RUN) {
            return Verdict.NOT_RUN;
        }
        if (a == Verdict.CHANGED || b == Verdict.CHANGED) {
            return Verdict.CHANGED;
        }
        return Verdict.PASS;
    }
}
