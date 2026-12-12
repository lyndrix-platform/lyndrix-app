package de.famfeser.lyndrix.g0.mic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class MicAssessmentTest {

    /** A complete, good run: everything the pass rule asks for. */
    private static Map<String, String> good() {
        Map<String, String> m = new HashMap<>();
        m.put("measured.cfg.loaded_from_configured_origin", "true");
        m.put("measured.cfg.record_audio_permission", "granted");
        m.put("measured.cfg.permission_requests", "2");
        m.put("measured.cfg.permission_decision.1", "origin=configured resources=AUDIO_CAPTURE decision=GRANT");
        m.put("measured.cfg.permission_decision.2", "origin=configured resources=VIDEO_CAPTURE decision=DENY_RESOURCE");
        String p = "measured.cfg.page.";
        m.put(p + "page", "g0-mic-1");
        m.put(p + "secure", "1");
        m.put(p + "md", "1");
        m.put(p + "cap", "ok");
        m.put(p + "sr", "48000");
        m.put(p + "samples", "480000");
        m.put(p + "nz_blocks", "3000");
        m.put(p + "peak_milli", "300");
        m.put(p + "mode", "worklet");
        m.put(p + "tone", "ok");
        m.put(p + "aud", "ok");
        m.put(p + "vid", "refused_NotAllowedError");
        m.put("declared.cfg.heard_tone", "yes");
        m.put("declared.cfg.heard_aud", "yes");
        m.put("measured.decoy.loaded_from_configured_origin", "true");
        m.put("measured.decoy.permission_requests", "1");
        m.put("measured.decoy.permission_decision.1", "origin=other resources=AUDIO_CAPTURE decision=DENY_ORIGIN");
        m.put("measured.decoy.page.page", "g0-mic-1");
        m.put("measured.decoy.page.cap", "err_NotAllowedError");
        return m;
    }

    private static MicAssessment eval(Map<String, String> m) {
        return MicAssessment.evaluate(m);
    }

    private static void assertVerdict(Verdict v, Map<String, String> m, String reasonPart) {
        MicAssessment a = eval(m);
        assertEquals(a.reasons.toString(), v, a.verdict);
        assertTrue(a.reasons.toString(), a.reasons.toString().contains(reasonPart));
    }

    @Test
    public void aCompleteGoodRunPasses() {
        MicAssessment a = eval(good());
        assertEquals(a.reasons.toString(), Verdict.PASS, a.verdict);
        assertTrue(a.reasons.toString(), a.reasons.toString().contains("background behaviour not run"));
    }

    @Test
    public void nothingRecordedIsNotRun() {
        assertEquals(Verdict.NOT_RUN, eval(new HashMap<>()).verdict);
    }

    @Test
    public void withoutTheNegativeRunItIsNotAPass() {
        Map<String, String> m = good();
        m.keySet().removeIf(k -> k.startsWith("measured.decoy."));
        assertVerdict(Verdict.NOT_RUN, m, "negative run");
    }

    @Test
    public void aGrantInTheNegativeRunFails() {
        Map<String, String> m = good();
        m.put("measured.decoy.permission_decision.1", "origin=configured resources=AUDIO_CAPTURE decision=GRANT");
        assertVerdict(Verdict.FAIL, m, "granted although the allowed origin was another one");
    }

    @Test
    public void aPageThatCapturedInTheNegativeRunFails() {
        Map<String, String> m = good();
        m.put("measured.decoy.page.cap", "ok");
        assertVerdict(Verdict.FAIL, m, "captured audio although the app refused");
    }

    @Test
    public void aNegativeRunWithoutARejectionInThePageIsOpen() {
        Map<String, String> m = good();
        m.put("measured.decoy.page.cap", "none");
        assertVerdict(Verdict.NOT_RUN, m, "did not report a rejected capture");
    }

    @Test
    public void noSecureContextFails() {
        Map<String, String> m = good();
        m.put("measured.cfg.page.secure", "0");
        assertVerdict(Verdict.FAIL, m, "no secure context");
        m = good();
        m.put("measured.cfg.page.md", "0");
        assertVerdict(Verdict.FAIL, m, "no mediaDevices");
    }

    @Test
    public void aPageNotLoadedFromTheConfiguredOriginIsOpen() {
        Map<String, String> m = good();
        m.put("measured.cfg.loaded_from_configured_origin", "false");
        m.put("measured.cfg.load_problem", "tls_pin_mismatch");
        assertVerdict(Verdict.NOT_RUN, m, "tls_pin_mismatch");
    }

    @Test
    public void aDeniedAppPermissionIsOpenNotAFail() {
        Map<String, String> m = good();
        m.put("measured.cfg.record_audio_permission", "denied");
        assertVerdict(Verdict.NOT_RUN, m, "denied the microphone permission");
    }

    @Test
    public void aRefusalOfTheConfiguredOriginFails() {
        Map<String, String> m = good();
        m.put("measured.cfg.permission_decision.1", "origin=configured resources=AUDIO_CAPTURE decision=DENY_NO_CONFIG");
        m.put("measured.cfg.page.cap", "err_NotAllowedError");
        assertVerdict(Verdict.FAIL, m, "refused the microphone to the configured origin");
    }

    @Test
    public void aGrantWiderThanAudioCaptureFails() {
        Map<String, String> m = good();
        m.put("measured.cfg.permission_decision.2", "origin=configured resources=AUDIO_CAPTURE,VIDEO_CAPTURE decision=GRANT");
        assertVerdict(Verdict.FAIL, m, "other than the configured origin and audio capture only");
    }

    @Test
    public void captureThatFailsAfterAGrantFails() {
        Map<String, String> m = good();
        m.put("measured.cfg.page.cap", "err_NotReadableError");
        assertVerdict(Verdict.FAIL, m, "capture failed in the page although the app granted it");
    }

    @Test
    public void captureOfOnlyZerosFails() {
        Map<String, String> m = good();
        m.put("measured.cfg.page.nz_blocks", "0");
        m.put("measured.cfg.page.peak_milli", "0");
        assertVerdict(Verdict.FAIL, m, "only zeros");
    }

    @Test
    public void shortCaptureAndQuietCaptureAreOpen() {
        Map<String, String> m = good();
        m.put("measured.cfg.page.samples", String.valueOf(48000 * 3 - 1));
        assertVerdict(Verdict.NOT_RUN, m, "capture too short");
        m = good();
        m.put("measured.cfg.page.samples", String.valueOf(48000 * 3));
        assertEquals(Verdict.PASS, eval(m).verdict); // exactly the harness minimum counts
        m.put("measured.cfg.page.peak_milli", "19");
        assertVerdict(Verdict.NOT_RUN, m, "no speech-level signal");
        m.put("measured.cfg.page.peak_milli", "20");
        assertEquals(Verdict.PASS, eval(m).verdict);
    }

    @Test
    public void theScriptProcessorFallbackIsChangedNotPass() {
        Map<String, String> m = good();
        m.put("measured.cfg.page.mode", "script");
        m.put("measured.cfg.page.worklet_api", "0");
        assertVerdict(Verdict.CHANGED, m, "AudioWorklet did not work");
    }

    @Test
    public void theCameraMustBeRefused() {
        Map<String, String> m = good();
        m.put("measured.cfg.page.vid", "granted");
        assertVerdict(Verdict.FAIL, m, "camera request was not refused");
        m.put("measured.cfg.page.vid", "none");
        assertVerdict(Verdict.NOT_RUN, m, "camera request (must be refused) not tried");
    }

    @Test
    public void playbackNeedsThePageAndTheTester() {
        Map<String, String> m = good();
        m.put("declared.cfg.heard_tone", "no");
        assertVerdict(Verdict.FAIL, m, "not heard by the tester");
        m = good();
        m.remove("declared.cfg.heard_aud");
        assertVerdict(Verdict.NOT_RUN, m, "declare whether you heard the audio element");
        m = good();
        m.put("measured.cfg.page.tone", "err_NotAllowedError");
        assertVerdict(Verdict.FAIL, m, "WebAudio tone failed in the page");
        m = good();
        m.put("measured.cfg.page.aud", "none");
        assertVerdict(Verdict.NOT_RUN, m, "audio element not played");
    }

    @Test
    public void captureInTheBackgroundIsChanged() {
        Map<String, String> m = good();
        m.put("measured.bg.blocks_in_pause", "750");
        m.put("measured.bg.longest_pause_ms", "12000");
        assertVerdict(Verdict.CHANGED, m, "kept capturing while the app was in the background");
    }

    @Test
    public void noCaptureInTheBackgroundStillPassesAndSaysSo() {
        Map<String, String> m = good();
        m.put("measured.bg.blocks_in_pause", "0");
        m.put("measured.bg.longest_pause_ms", "12000");
        MicAssessment a = eval(m);
        assertEquals(Verdict.PASS, a.verdict);
        assertTrue(a.reasons.toString(), a.reasons.toString().contains("no capture during the pause"));
    }

    @Test
    public void aFailBeatsAChange() {
        Map<String, String> m = good();
        m.put("measured.cfg.page.mode", "script");
        m.put("measured.cfg.page.vid", "granted");
        assertEquals(Verdict.FAIL, eval(m).verdict);
    }
}
