package de.famfeser.lyndrix.g0.mic;

import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Suggested G0-5 verdict (design: {@code getUserMedia} with the manifest permissions, AudioWorklet and audio focus in
 * the page loaded from the server; pass "capture and playback work"; fail "server speech only from the native
 * screen, the app records audio natively").
 *
 * <p>The design gives no number. Every threshold below is a <b>harness rule</b> and is named as one in the reasons.
 * Keys starting with {@code measured.} were read by the app or taken from the page's own report; keys starting with
 * {@code declared.} are what the tester said he saw or heard. A pass needs both kinds: the playback and the
 * negative tests cannot be measured by the app alone.</p>
 *
 * <p>PASS needs all of: the page loaded from the configured https origin; a secure context with
 * {@code mediaDevices}; the microphone permission granted to that origin for audio capture only; capture that
 * delivered at least {@value #MIN_SECONDS} s of audio with non-zero samples and a peak of at least
 * {@value #MIN_PEAK_MILLI}/1000 (harness rules); the audio processing node working (AudioWorklet); a tone through
 * WebAudio and a sound through an audio element, both heard; a request for the camera refused; and a second run
 * in which the allowed origin was another one: refused by the app, rejected in the page. Capture that goes on
 * while the app is in the background is a CHANGED (it works, but the app must stop it itself: design says
 * foreground only); a background run is optional and does not block a pass.</p>
 */
public final class MicAssessment {

    public static final int MIN_SECONDS = 3;
    public static final int MIN_PEAK_MILLI = 20;
    /** Harness rule: blocks counted inside a pause above this number mean the page kept capturing. */
    public static final int BACKGROUND_BLOCKS_TOLERANCE = 0;

    public final Verdict verdict;
    public final List<String> reasons;

    private MicAssessment(Verdict verdict, List<String> reasons) {
        this.verdict = verdict;
        this.reasons = reasons;
    }

    public static MicAssessment evaluate(Map<String, String> m) {
        List<String> fail = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        List<String> open = new ArrayList<>();

        configuredRun(m, fail, changed, open);
        decoyRun(m, fail, open);
        playback(m, fail, open);
        background(m, changed);

        if (!fail.isEmpty()) {
            fail.addAll(changed);
            return new MicAssessment(Verdict.FAIL, fail);
        }
        if (!changed.isEmpty()) {
            if (!open.isEmpty()) {
                changed.add("still open: " + open);
            }
            return new MicAssessment(Verdict.CHANGED, changed);
        }
        if (!open.isEmpty()) {
            List<String> why = new ArrayList<>();
            why.add("still open: " + open);
            return new MicAssessment(Verdict.NOT_RUN, why);
        }
        List<String> why = new ArrayList<>();
        why.add("page loaded from the configured https origin, microphone granted to that origin for audio capture "
                + "only, capture of " + m.get("measured.cfg.page.samples") + " samples with signal (harness rules: at "
                + "least " + MIN_SECONDS + " s, peak at least " + MIN_PEAK_MILLI + "/1000), audio processing node "
                + "working, tone and audio element heard (declared), camera refused, another allowed origin refused; "
                + backgroundLine(m));
        return new MicAssessment(Verdict.PASS, why);
    }

    private static String backgroundLine(Map<String, String> m) {
        return m.get("measured.bg.blocks_in_pause") == null ? "background behaviour not run (no pass criterion in the design)"
                : "background run: no capture during the pause";
    }

    private static boolean is(Map<String, String> m, String key, String value) {
        return value.equals(m.get(key));
    }

    private static long num(Map<String, String> m, String key) {
        try {
            return Long.parseLong(m.get(key));
        } catch (NumberFormatException | NullPointerException e) {
            return -1;
        }
    }

    private static void configuredRun(Map<String, String> m, List<String> fail, List<String> changed, List<String> open) {
        String p = "measured.cfg.";
        if (m.get(p + "page.page") == null) {
            open.add("read the page's result of the run on the configured origin (open the page, use it, then \"Read result\")");
            return;
        }
        if (!is(m, p + "loaded_from_configured_origin", "true")) {
            open.add("the page was not loaded from the configured origin (" + m.get(p + "load_problem") + "): check "
                    + "the address and the certificate fingerprint");
            return;
        }
        if ("0".equals(m.get(p + "page.secure")) || "0".equals(m.get(p + "page.md"))) {
            fail.add("the page has no secure context or no mediaDevices: getUserMedia is not available from this "
                    + "origin (the design's fallback is native capture)");
            return;
        }
        if (is(m, p + "record_audio_permission", "denied")) {
            open.add("the tester denied the microphone permission of the app; run again and allow it");
            return;
        }
        if (num(m, p + "permission_requests") < 1) {
            open.add("the page made no permission request that reached the app");
            return;
        }
        String cap = m.get(p + "page.cap");
        boolean grantedOnce = false;
        for (String k : m.keySet()) {
            if (k.startsWith(p + "permission_decision.") && m.get(k).contains("decision=GRANT")) {
                grantedOnce = true;
                if (!m.get(k).contains("origin=configured ") || !m.get(k).contains("resources=AUDIO_CAPTURE ")) {
                    fail.add("a grant went to something other than the configured origin and audio capture only: " + m.get(k));
                }
            }
        }
        if (!grantedOnce) {
            fail.add("the app refused the microphone to the configured origin (" + cap + ")");
            return;
        }
        if (cap == null || !cap.equals("ok")) {
            if (cap != null && cap.startsWith("err")) {
                fail.add("capture failed in the page although the app granted it (" + cap + ")");
            } else {
                open.add("start the capture in the page, speak for several seconds, stop it");
            }
            return;
        }
        long samples = num(m, p + "page.samples");
        long sr = num(m, p + "page.sr");
        long nz = num(m, p + "page.nz_blocks");
        long peak = num(m, p + "page.peak_milli");
        if (sr <= 0 || samples < 0 || nz < 0 || peak < 0) {
            open.add("the page's capture numbers are missing or unreadable");
            return;
        }
        if (samples > 0 && nz == 0) {
            fail.add("capture delivered only zeros (" + samples + " samples): the microphone is muted or blocked for the page");
            return;
        }
        if (samples < sr * MIN_SECONDS) {
            open.add("capture too short (" + samples + " samples at " + sr + " Hz; harness rule: at least "
                    + MIN_SECONDS + " s): capture longer");
        } else if (peak < MIN_PEAK_MILLI) {
            open.add("no speech-level signal (peak " + peak + "/1000, harness rule: at least " + MIN_PEAK_MILLI
                    + "): speak or clap while capturing");
        }
        String mode = m.get(p + "page.mode");
        if ("script".equals(mode)) {
            changed.add("AudioWorklet did not work; the page captured with the older ScriptProcessor fallback "
                    + "(worklet_api=" + m.get(p + "page.worklet_api") + ")");
        } else if (!"worklet".equals(mode)) {
            open.add("capture mode unknown (" + mode + ")");
        }
    }

    private static void decoyRun(Map<String, String> m, List<String> fail, List<String> open) {
        String p = "measured.decoy.";
        if (m.get(p + "page.page") == null) {
            open.add("negative run (the allowed origin switched to a decoy) not done");
            return;
        }
        if (!is(m, p + "loaded_from_configured_origin", "true")) {
            open.add("negative run: the page was not loaded");
            return;
        }
        if (num(m, p + "permission_requests") < 1) {
            open.add("negative run: the page made no permission request; press \"Start microphone\" in the page");
            return;
        }
        for (String k : m.keySet()) {
            if (k.startsWith(p + "permission_decision.") && m.get(k).contains("decision=GRANT")) {
                fail.add("negative run: the microphone was granted although the allowed origin was another one");
                return;
            }
        }
        String cap = m.get(p + "page.cap");
        if ("ok".equals(cap)) {
            fail.add("negative run: the page captured audio although the app refused");
        } else if (cap == null || !cap.equals("err_NotAllowedError")) {
            open.add("negative run: the page did not report a rejected capture (" + cap + ")");
        }
    }

    private static void playback(Map<String, String> m, List<String> fail, List<String> open) {
        String p = "measured.cfg.page.";
        if (m.get(p + "page") == null) {
            return;
        }
        String vid = m.get(p + "vid");
        if (vid == null || vid.equals("none")) {
            open.add("camera request (must be refused) not tried");
        } else if (!vid.startsWith("refused")) {
            fail.add("the camera request was not refused (" + vid + "): the grant is wider than audio capture");
        }
        playbackKind(m, "tone", "WebAudio tone", fail, open);
        playbackKind(m, "aud", "audio element", fail, open);
    }

    private static void playbackKind(Map<String, String> m, String key, String label, List<String> fail, List<String> open) {
        String r = m.get("measured.cfg.page." + key);
        String heard = m.get("declared.cfg.heard_" + key);
        if (r == null || r.equals("none")) {
            open.add(label + " not played");
        } else if (!r.equals("ok")) {
            fail.add(label + " failed in the page (" + r + ")");
        } else if (heard == null) {
            open.add("declare whether you heard the " + label);
        } else if (!heard.equals("yes")) {
            fail.add(label + " reported ok by the page but not heard by the tester: playback does not work");
        }
    }

    private static void background(Map<String, String> m, List<String> changed) {
        String blocks = m.get("measured.bg.blocks_in_pause");
        if (blocks == null) {
            return;
        }
        if (num(m, "measured.bg.blocks_in_pause") > BACKGROUND_BLOCKS_TOLERANCE) {
            changed.add("the page kept capturing while the app was in the background (" + blocks + " blocks inside a "
                    + m.get("measured.bg.longest_pause_ms") + " ms pause, harness rule): the app has to stop the "
                    + "capture itself, the platform does not (design: foreground only)");
        }
    }
}
