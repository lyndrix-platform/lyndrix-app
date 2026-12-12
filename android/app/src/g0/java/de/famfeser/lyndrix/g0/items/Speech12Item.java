package de.famfeser.lyndrix.g0.items;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.Verdict;
import de.famfeser.lyndrix.g0.speech.SpeechAssessment;
import de.famfeser.lyndrix.g0.speech.WordErrorRate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * G0-12: on-device speech recognition and synthesis for German. Nothing here uses a server: recognition
 * goes through the platform's on-device recognizer only (never the default recognizer, which may send
 * audio to a service), synthesis is judged by whether the voice needs a connection.
 */
final class Speech12Item extends G0Item {

    /** Sentence the tester reads aloud; the recognised text is compared with it. */
    static final String REFERENCE_SENTENCE = "Wie wird das Wetter morgen in Berlin";
    private static final String SPOKEN_SENTENCE = "Das Licht im Wohnzimmer ist jetzt an.";
    private static final long RECOGNITION_TIMEOUT_MS = 30_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;

    Speech12Item() {
        super("G0-12", "On-device speech recognition and synthesis");
    }

    @Override
    public String description() {
        return "Design: on-device recognition and synthesis in German: availability of an on-device recognizer "
                + "and of offline voices, model download, quality, latency, offline behaviour, audio focus. "
                + "Target: usable quality, latency within the voice budget, works offline.\n\n"
                + "Pass for recognition needs at least " + SpeechAssessment.MIN_OFFLINE_RUNS + " German runs with the "
                + "phone offline (the network state is read at the start and at the end of every run; a run in "
                + "which the connection came back does not count), each with a non-empty final text that you "
                + "confirm after the run (\"Does the text match what you said?\", Yes or No). All offline runs are "
                + "used, not the best one. The report gives the median and the worst time from end of speech to "
                + "final text. The design sets no number for this latency on the phone, so the criterion is "
                + "reported as \"" + SpeechAssessment.LATENCY_CRITERION + "\". The word error rate against \""
                + REFERENCE_SENTENCE + "\" is reported, not a pass criterion.\n\n"
                + "Also measured: whether an on-device recognizer exists and can be created, which languages it "
                + "has installed or could download (German included), partial results, error codes. For "
                + "synthesis: engines, German voices and whether each needs a connection, time to first audio, "
                + "audio focus result.";
    }

    @Override
    public String steps() {
        return "1. Tap button 1 \"Inspect\" (no microphone needed). Read the languages and voices.\n"
                + "2. If German is not installed, tap button 2 \"Request German model download\" on Wi-Fi, wait "
                + "a few minutes, then tap button 1 again.\n"
                + "3. Online (optional comparison): tap button 3 \"Recognise German\", allow the microphone, read "
                + "the reference sentence at normal volume. Do it twice.\n"
                + "4. Switch on flight mode (Wi-Fi and mobile data off) and stay in it. Tap button 3 and read the "
                + "sentence, five times or more. Wait until each run says finished and answer the question "
                + "\"Does the text match what you said?\" (a run counts only with Yes) before the next. Keep the "
                + "phone offline until the last run has finished.\n"
                + "5. Still offline: tap button 4 \"Speak with the best offline German voice\" and button 5 "
                + "\"Speak with the default voice\". For the audio focus check start music in another app first "
                + "and note whether it paused or got quieter.\n"
                + "6. Switch flight mode off. Set the result. In the notes: how good the recognition and the "
                + "voice sounded, anything odd.\n\n"
                + "A run in which you stayed silent or the recognizer failed counts as a failed offline run. To "
                + "start over use \"Clear measurements of this item\".";
    }

    @Override
    public String limits() {
        return "A pass offline shows that recognition and synthesis worked without a connection on this phone; "
                + "it cannot show that audio never left the phone in the online runs. Word error rate of one "
                + "short sentence is a coarse quality number, not a benchmark, and voice quality is judged by "
                + "ear in the notes. One phone, one language pack, one speaker. The design gives no latency "
                + "budget for on-device speech, so latency is reported, not judged. On API 31 and 32 whether "
                + "German is installed cannot be queried; the first offline run shows it. The speak-to-playback "
                + "time uses onStart, which many engines fire at the start of synthesis rather than at the first "
                + "audible sound, and the first audio chunk callback is often not delivered (shown as n/a); the "
                + "synthesis latency numbers are indicative only.";
    }

    @Override
    public List<TestAction> actions() {
        return Arrays.asList(
                action("1. Inspect recognizers and voices", this::inspect),
                action("2. Request German model download", this::requestDownload),
                action("3. Recognise German (on-device)", this::recognise),
                action("4. Speak with the best offline German voice", h -> speak(h, true)),
                action("5. Speak with the default voice", h -> speak(h, false)));
    }

    // ---------------------------------------------------------------------------------------------
    // Inspection
    // ---------------------------------------------------------------------------------------------

    private void inspect(ItemHost host) {
        Context ctx = host.activity();
        host.put("device.api_level", String.valueOf(Build.VERSION.SDK_INT));
        host.put("stt.recognition_available", String.valueOf(SpeechRecognizer.isRecognitionAvailable(ctx)));
        if (Build.VERSION.SDK_INT < 31) {
            host.put("stt.on_device_recognizer_created", "false");
            host.put("stt.note", "createOnDeviceSpeechRecognizer needs API 31");
            host.suggest(Verdict.FAIL, "API below 31");
            inspectSynthesis(host);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            host.put("stt.on_device_available", String.valueOf(SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)));
        } else {
            host.put("stt.on_device_available", "not queryable before API 33");
        }
        destroyRecognizer();
        try {
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx);
            host.put("stt.on_device_recognizer_created", "true");
        } catch (RuntimeException e) {
            host.put("stt.on_device_recognizer_created", "false");
            host.put("stt.create_error", e.getClass().getSimpleName() + ": " + e.getMessage());
            recognizer = null;
        }
        if (recognizer != null && Build.VERSION.SDK_INT >= 33) {
            checkSupport(host, recognizer);
        }
        inspectSynthesis(host);
    }

    @RequiresApi(33)
    private void checkSupport(ItemHost host, SpeechRecognizer rec) {
        Intent intent = baseIntent(host.activity());
        rec.checkRecognitionSupport(intent, ContextCompat.getMainExecutor(host.activity()),
                new RecognitionSupportCallback() {
                    @Override
                    public void onSupportResult(RecognitionSupport s) {
                        List<String> installed = new ArrayList<>(s.getInstalledOnDeviceLanguages());
                        List<String> pending = new ArrayList<>(s.getPendingOnDeviceLanguages());
                        List<String> supported = new ArrayList<>(s.getSupportedOnDeviceLanguages());
                        host.put("stt.languages.installed_on_device", installed.toString());
                        host.put("stt.languages.pending_download", pending.toString());
                        host.put("stt.languages.supported_on_device", supported.toString());
                        host.put("stt.languages.online", String.valueOf(s.getOnlineLanguages()));
                        boolean deInstalled = hasGerman(installed);
                        host.put("stt.german.installed_on_device", String.valueOf(deInstalled));
                        host.put("stt.german.supported_on_device",
                                String.valueOf(deInstalled || hasGerman(pending) || hasGerman(supported)));
                        evaluate(host);
                        destroyRecognizer();
                    }

                    @Override
                    public void onError(int error) {
                        host.put("stt.check_support_error", errorName(error));
                        destroyRecognizer();
                    }
                });
    }

    private static boolean hasGerman(List<String> tags) {
        for (String t : tags) {
            if (t.toLowerCase(Locale.ROOT).startsWith("de")) {
                return true;
            }
        }
        return false;
    }

    private void requestDownload(ItemHost host) {
        if (Build.VERSION.SDK_INT < 33) {
            host.put("stt.model_download", "not available before API 33");
            return;
        }
        SpeechRecognizer rec = null;
        try {
            rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(host.activity());
            rec.triggerModelDownload(baseIntent(host.activity()));
            host.put("stt.model_download", "requested at " + NetworkState.read(host.activity()).description
                    + "; inspect again after it finished");
            host.status("download requested; wait, then inspect again");
        } catch (RuntimeException e) {
            host.put("stt.model_download", "failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            if (rec != null) {
                rec.destroy();
            }
        }
    }

    private void inspectSynthesis(ItemHost host) {
        long t0 = SystemClock.elapsedRealtime();
        shutdownTts();
        tts = new TextToSpeech(host.activity(), status -> {
            long init = SystemClock.elapsedRealtime() - t0;
            if (status != TextToSpeech.SUCCESS || tts == null) {
                host.put("tts.init", "failed (status " + status + ")");
                return;
            }
            host.put("tts.init_ms", String.valueOf(init));
            StringBuilder engines = new StringBuilder();
            for (TextToSpeech.EngineInfo e : tts.getEngines()) {
                engines.append(e.name).append(" (").append(e.label).append(")\n");
            }
            host.put("tts.engines", engines.toString().trim());
            host.put("tts.default_engine", String.valueOf(tts.getDefaultEngine()));
            host.put("tts.language_available_de_DE", languageCode(tts.isLanguageAvailable(Locale.GERMANY)));
            StringBuilder voices = new StringBuilder();
            int offline = 0;
            int total = 0;
            Set<Voice> all = tts.getVoices();
            if (all != null) {
                for (Voice v : all) {
                    if (!"de".equals(v.getLocale().getLanguage())) {
                        continue;
                    }
                    total++;
                    boolean usable = isOfflineUsable(v);
                    offline += usable ? 1 : 0;
                    voices.append(v.getName()).append(" | ").append(v.getLocale().toLanguageTag())
                            .append(" | quality ").append(v.getQuality())
                            .append(" | latency ").append(v.getLatency())
                            .append(" | network_required ").append(v.isNetworkConnectionRequired())
                            .append(" | features ").append(v.getFeatures())
                            .append(usable ? " | OFFLINE-USABLE" : "").append('\n');
                }
            }
            host.put("tts.german_voices_total", String.valueOf(total));
            host.put("tts.german_offline_voices", String.valueOf(offline));
            host.put("tts.german_voices", voices.toString().trim());
            evaluate(host);
            shutdownTts();
        });
    }

    private static boolean isOfflineUsable(Voice v) {
        return !v.isNetworkConnectionRequired() && !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
    }

    private static String languageCode(int code) {
        switch (code) {
            case TextToSpeech.LANG_AVAILABLE:
                return "LANG_AVAILABLE";
            case TextToSpeech.LANG_COUNTRY_AVAILABLE:
                return "LANG_COUNTRY_AVAILABLE";
            case TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE:
                return "LANG_COUNTRY_VAR_AVAILABLE";
            case TextToSpeech.LANG_MISSING_DATA:
                return "LANG_MISSING_DATA";
            case TextToSpeech.LANG_NOT_SUPPORTED:
                return "LANG_NOT_SUPPORTED";
            default:
                return "code " + code;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Recognition
    // ---------------------------------------------------------------------------------------------

    private static Intent baseIntent(Context ctx) {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.getPackageName());
        return i;
    }

    private void recognise(ItemHost host) {
        host.requestPermission(Manifest.permission.RECORD_AUDIO, granted -> {
            if (!granted) {
                host.put("stt.permission", "RECORD_AUDIO denied");
                return;
            }
            startRecognition(host);
        });
    }

    private void startRecognition(ItemHost host) {
        Context ctx = host.activity();
        if (Build.VERSION.SDK_INT < 31) {
            host.put("stt.note", "on-device recognizer needs API 31");
            return;
        }
        int run = nextRunNumber(host.record());
        String p = "stt.run" + run + ".";
        NetworkState net = NetworkState.read(ctx);
        host.put(p + "network_at_start", net.description);
        host.put(p + "offline_at_start", String.valueOf(net.offline));
        destroyRecognizer();
        try {
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx);
        } catch (RuntimeException e) {
            host.put(p + "error", "create failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return;
        }
        host.status("run " + run + ": speak now: \"" + REFERENCE_SENTENCE + "\"");
        RunListener listener = new RunListener(host, p);
        recognizer.setRecognitionListener(listener);
        listener.startedAt = SystemClock.elapsedRealtime();
        recognizer.startListening(baseIntent(ctx));
        main.postDelayed(listener::timeout, RECOGNITION_TIMEOUT_MS);
    }

    private static int nextRunNumber(ItemRecord r) {
        int max = 0;
        for (ItemRecord.Measurement m : r.measurements()) {
            if (m.key.startsWith("stt.run")) {
                int dot = m.key.indexOf('.', 7);
                if (dot > 7) {
                    try {
                        max = Math.max(max, Integer.parseInt(m.key.substring(7, dot)));
                    } catch (NumberFormatException ignored) {
                        // not a run key
                    }
                }
            }
        }
        return max + 1;
    }

    /** Collects the timings of one recognition run and writes them when it ends. */
    private final class RunListener extends SilentListener {
        private final ItemHost host;
        private final String prefix;
        long startedAt;
        private long readyAt = -1;
        private long beginAt = -1;
        private long endAt = -1;
        private long lastPartialAt = -1;
        private long firstPartialAt = -1;
        private int partials;
        private String lastPartial = "";
        private boolean finished;

        RunListener(ItemHost host, String prefix) {
            this.host = host;
            this.prefix = prefix;
        }

        @Override
        public void onReadyForSpeech(Bundle params) {
            readyAt = SystemClock.elapsedRealtime();
        }

        @Override
        public void onBeginningOfSpeech() {
            beginAt = SystemClock.elapsedRealtime();
        }

        @Override
        public void onEndOfSpeech() {
            endAt = SystemClock.elapsedRealtime();
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            long now = SystemClock.elapsedRealtime();
            partials++;
            lastPartialAt = now;
            if (firstPartialAt < 0) {
                firstPartialAt = now;
            }
            ArrayList<String> r = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (r != null && !r.isEmpty()) {
                lastPartial = r.get(0);
            }
        }

        @Override
        public void onResults(Bundle results) {
            long now = SystemClock.elapsedRealtime();
            if (finished) {
                return;
            }
            finished = true;
            ArrayList<String> r = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String text = r == null || r.isEmpty() ? "" : r.get(0);
            host.put(prefix + "final_text", text);
            double wer = WordErrorRate.rate(REFERENCE_SENTENCE, text);
            host.put(prefix + "word_error_rate", String.format(Locale.ROOT, "%.3f", wer));
            float[] conf = results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
            if (conf != null && conf.length > 0) {
                host.put(prefix + "confidence_top", String.format(Locale.ROOT, "%.3f", conf[0]));
            }
            writeTimings(now);
            host.put(prefix + "result", "final text received");
            finish();
            if (!text.trim().isEmpty()) {
                // A run counts only if the tester confirms the recognised text is what was said.
                host.askYesNo("Does the text match what you said?",
                        "Recognised: \"" + text + "\"\nReference: \"" + REFERENCE_SENTENCE + "\"\n\n"
                                + "Answer Yes only if this is what you said.", yes -> {
                            host.put(prefix + SpeechAssessment.TEXT_MATCHES, String.valueOf(yes));
                            evaluate(host);
                        });
            }
        }

        @Override
        public void onError(int error) {
            if (finished) {
                return;
            }
            finished = true;
            host.put(prefix + "error", errorName(error));
            writeTimings(SystemClock.elapsedRealtime());
            finish();
        }

        void timeout() {
            if (finished) {
                return;
            }
            finished = true;
            host.put(prefix + "error", "app timeout after " + RECOGNITION_TIMEOUT_MS + " ms without result");
            finish();
        }

        private void writeTimings(long end) {
            host.put(prefix + "ready_ms", ms(readyAt - startedAt));
            host.put(prefix + "speech_begin_ms", ms(beginAt - startedAt));
            host.put(prefix + "partial_results", String.valueOf(partials));
            host.put(prefix + "first_partial_after_speech_begin_ms",
                    beginAt < 0 || firstPartialAt < 0 ? "n/a" : String.valueOf(firstPartialAt - beginAt));
            host.put(prefix + "last_partial_text", lastPartial);
            host.put(prefix + "end_of_speech_to_final_ms", endAt < 0 ? "n/a (no onEndOfSpeech)" : String.valueOf(end - endAt));
            host.put(prefix + "last_partial_to_final_ms", lastPartialAt < 0 ? "n/a" : String.valueOf(end - lastPartialAt));
        }

        private String ms(long v) {
            return v < 0 || startedAt <= 0 ? "n/a" : String.valueOf(v);
        }

        private void finish() {
            // The network state is read again at the end: a run during which the connection came back is not offline.
            NetworkState end = NetworkState.read(host.activity());
            host.put(prefix + "network_at_end", end.description);
            host.put(prefix + "offline_at_end", String.valueOf(end.offline));
            destroyRecognizer();
            host.status("recognition run finished");
            evaluate(host);
        }
    }

    private static String errorName(int e) {
        switch (e) {
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "ERROR_NETWORK_TIMEOUT (1)";
            case SpeechRecognizer.ERROR_NETWORK:
                return "ERROR_NETWORK (2)";
            case SpeechRecognizer.ERROR_AUDIO:
                return "ERROR_AUDIO (3)";
            case SpeechRecognizer.ERROR_SERVER:
                return "ERROR_SERVER (4)";
            case SpeechRecognizer.ERROR_CLIENT:
                return "ERROR_CLIENT (5)";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "ERROR_SPEECH_TIMEOUT (6)";
            case SpeechRecognizer.ERROR_NO_MATCH:
                return "ERROR_NO_MATCH (7)";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "ERROR_RECOGNIZER_BUSY (8)";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "ERROR_INSUFFICIENT_PERMISSIONS (9)";
            case SpeechRecognizer.ERROR_TOO_MANY_REQUESTS:
                return "ERROR_TOO_MANY_REQUESTS (10)";
            case SpeechRecognizer.ERROR_SERVER_DISCONNECTED:
                return "ERROR_SERVER_DISCONNECTED (11)";
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
                return "ERROR_LANGUAGE_NOT_SUPPORTED (12)";
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                return "ERROR_LANGUAGE_UNAVAILABLE (13)";
            case SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT:
                return "ERROR_CANNOT_CHECK_SUPPORT (14)";
            default:
                return "error code " + e;
        }
    }

    /** Base class for the listener callbacks that carry nothing G0-12 measures. */
    private abstract static class SilentListener implements RecognitionListener {
        @Override
        public void onRmsChanged(float rmsdB) {
        }

        @Override
        public void onBufferReceived(byte[] buffer) {
        }

        @Override
        public void onEvent(int eventType, Bundle params) {
        }
    }

    private void destroyRecognizer() {
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Synthesis
    // ---------------------------------------------------------------------------------------------

    private void speak(ItemHost host, boolean offlineVoice) {
        Context ctx = host.activity();
        String p = (offlineVoice ? "tts.offline_voice." : "tts.default_voice.");
        NetworkState net = NetworkState.read(ctx);
        host.put(p + "network_at_start", net.description);
        long initStart = SystemClock.elapsedRealtime();
        shutdownTts();
        tts = new TextToSpeech(ctx, status -> {
            if (status != TextToSpeech.SUCCESS || tts == null) {
                host.put(p + "error", "TextToSpeech init failed (status " + status + ")");
                return;
            }
            host.put(p + "init_ms", String.valueOf(SystemClock.elapsedRealtime() - initStart));
            if (!selectVoice(host, p, offlineVoice)) {
                shutdownTts();
                return;
            }
            runUtterance(host, p, offlineVoice && net.offline);
        });
    }

    private boolean selectVoice(ItemHost host, String p, boolean offlineVoice) {
        int lang = tts.setLanguage(Locale.GERMANY);
        host.put(p + "set_language_de_DE", languageCode(lang));
        if (!offlineVoice) {
            Voice v = tts.getVoice();
            host.put(p + "voice", v == null ? "engine default" : v.getName() + " (network_required "
                    + v.isNetworkConnectionRequired() + ")");
            return lang != TextToSpeech.LANG_NOT_SUPPORTED;
        }
        Voice best = null;
        Set<Voice> voices = tts.getVoices();
        if (voices != null) {
            for (Voice v : voices) {
                if (!"de".equals(v.getLocale().getLanguage()) || !isOfflineUsable(v)) {
                    continue;
                }
                if (best == null || v.getQuality() > best.getQuality()
                        || (v.getQuality() == best.getQuality() && v.getLatency() < best.getLatency())) {
                    best = v;
                }
            }
        }
        if (best == null) {
            host.put(p + "error", "no German voice that works without a connection");
            return false;
        }
        int r = tts.setVoice(best);
        host.put(p + "voice", best.getName() + " (quality " + best.getQuality() + ", latency " + best.getLatency()
                + "); setVoice " + (r == TextToSpeech.SUCCESS ? "ok" : "failed"));
        return r == TextToSpeech.SUCCESS;
    }

    private void runUtterance(ItemHost host, String p, boolean offlineProof) {
        Context ctx = host.activity();
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        tts.setAudioAttributes(attrs);
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        StringBuilder focusEvents = new StringBuilder();
        AudioFocusRequest focus = null;
        if (Build.VERSION.SDK_INT >= 26) {
            focus = requestFocus(host, p, am, attrs, focusEvents);
        } else {
            host.put(p + "audio_focus_request", "not measured before API 26");
        }
        final AudioFocusRequest focusRequest = focus;

        final long[] t = new long[5]; // 0 speak call, 1 onBeginSynthesis, 2 first audio chunk, 3 onStart, 4 done
        final boolean[] failed = {false};
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onBeginSynthesis(String id, int sampleRate, int format, int channels) {
                if (t[1] == 0) {
                    t[1] = SystemClock.elapsedRealtime();
                }
            }

            @Override
            public void onAudioAvailable(String id, byte[] audio) {
                if (t[2] == 0) {
                    t[2] = SystemClock.elapsedRealtime();
                }
            }

            @Override
            public void onStart(String id) {
                t[3] = SystemClock.elapsedRealtime();
            }

            @Override
            public void onDone(String id) {
                t[4] = SystemClock.elapsedRealtime();
                host.put(p + "speak_to_begin_synthesis_ms", delta(t[1], t[0]));
                host.put(p + "speak_to_first_audio_chunk_ms", delta(t[2], t[0]));
                host.put(p + "speak_to_playback_start_ms", delta(t[3], t[0]));
                host.put(p + "speak_to_done_ms", delta(t[4], t[0]));
                host.put(p + "focus_events_during_speech", focusEvents.length() == 0 ? "none" : focusEvents.toString().trim());
                NetworkState end = NetworkState.read(ctx);
                host.put(p + "network_at_end", end.description);
                if (offlineProof && end.offline && !failed[0]) {
                    host.put(SpeechAssessment.TTS_OFFLINE_SPOKE, "true");
                }
                finishSpeech(host, am, focusRequest);
            }

            @Override
            @SuppressWarnings("deprecation")
            public void onError(String id) {
                onError(id, TextToSpeech.ERROR);
            }

            @Override
            public void onError(String id, int errorCode) {
                failed[0] = true;
                host.put(p + "error", "TTS error code " + errorCode);
                finishSpeech(host, am, focusRequest);
            }
        });
        t[0] = SystemClock.elapsedRealtime();
        int r = tts.speak(SPOKEN_SENTENCE, TextToSpeech.QUEUE_FLUSH, null, "g0-utt");
        if (r != TextToSpeech.SUCCESS) {
            failed[0] = true;
            host.put(p + "error", "speak() returned " + r);
            finishSpeech(host, am, focusRequest);
        } else {
            host.status("speaking ...");
        }
    }

    private static String delta(long later, long earlier) {
        return later == 0 ? "n/a (callback not delivered)" : String.valueOf(later - earlier);
    }

    @RequiresApi(26)
    private AudioFocusRequest requestFocus(ItemHost host, String p, AudioManager am, AudioAttributes attrs,
                                           StringBuilder events) {
        AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(change -> events.append("focus change ").append(change).append('\n'))
                .build();
        int result = am.requestAudioFocus(req);
        host.put(p + "audio_focus_request", result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED ? "granted"
                : result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED ? "delayed" : "failed");
        return req;
    }

    private void finishSpeech(ItemHost host, AudioManager am, AudioFocusRequest focus) {
        main.post(() -> {
            if (focus != null && Build.VERSION.SDK_INT >= 26) {
                am.abandonAudioFocusRequest(focus);
            }
            shutdownTts();
            host.status("speech run finished");
            evaluate(host);
        });
    }

    private void shutdownTts() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
    }

    // ---------------------------------------------------------------------------------------------

    private static void evaluate(ItemHost host) {
        Map<String, String> m = new HashMap<>();
        for (ItemRecord.Measurement x : host.record().measurements()) {
            m.put(x.key, x.value);
        }
        for (Map.Entry<String, String> e : SpeechAssessment.stats(m).toMeasurements().entrySet()) {
            host.put(e.getKey(), e.getValue());
        }
        SpeechAssessment.Assessment a = SpeechAssessment.evaluate(m);
        host.suggest(a.overall, "STT " + a.stt.label() + ", TTS " + a.tts.label() + ": " + a.reasons);
    }
}
