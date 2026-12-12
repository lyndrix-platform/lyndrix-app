package de.famfeser.lyndrix.g0.items;

import android.content.Context;
import android.content.Intent;
import de.famfeser.lyndrix.g0.mic.MicPrefs;
import de.famfeser.lyndrix.g0.mic.MicTestActivity;
import de.famfeser.lyndrix.g0.mic.OriginPolicy;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import java.util.Arrays;
import java.util.List;

/**
 * G0-5: the microphone from the page loaded from a remote origin (design: getUserMedia with the manifest permissions,
 * AudioWorklet and audio focus in the remote-loaded page; capture and playback work). The page is a small static test
 * page served by the supervisor over https; it analyses the audio on the phone and uploads nothing.
 */
final class Mic5Item extends G0Item {

    Mic5Item() {
        super("G0-5", "Microphone from the remote-loaded UI");
    }

    @Override
    public String description() {
        return "Design (device bridge, G0 table): getUserMedia with the manifest permissions (RECORD_AUDIO, "
                + "MODIFY_AUDIO_SETTINGS), and AudioWorklet and audio focus in the page loaded from the server. Pass: capture "
                + "and playback work. Fail: server speech only from the native screen, the app records audio natively. The "
                + "design says audio is captured in the foreground only.\n\n"
                + "The page comes from a real remote origin: a small test page the supervisor serves over https (a secure "
                + "context is needed for getUserMedia). The page analyses the audio on the phone (level meter, sample count) "
                + "and sends nothing anywhere; the app blocks every request that is not to that origin, the page has no "
                + "bridge to the app, and the app never records or stores audio. The app grants the microphone only to the "
                + "configured origin and only for audio capture; a second run with another allowed origin must be refused, "
                + "and a request for the camera must be refused.\n\n"
                + "Harness rules (the design gives no numbers): at least 3 s of captured audio with signal and a peak of at "
                + "least 0.02 (speak or clap); both playback kinds must be heard; the capture must stop or not run while the "
                + "app is in the background if you do the optional background run (capture that continues is reported as "
                + "changed: the product then has to stop it itself). Audio focus is only recorded (no pass rule).";
    }

    @Override
    public String steps() {
        return "Supervisor first: the test page runs (docs/g0/mic-test/README.md) and you have its address and certificate "
                + "fingerprint.\n"
                + "0. \"0. Set the test page\": type the address (https://...) and the fingerprint the supervisor gave you.\n"
                + "1. \"1. Open the page (configured origin)\". In the page: \"Start microphone\" (allow the permission "
                + "when Android asks), speak or clap for at least 5 seconds, \"Stop\". \"Play tone (WebAudio)\" and "
                + "\"Play sound (audio element)\": listen. \"Try camera (must be refused)\". Optional background run: start the "
                + "microphone, press Home or lock the phone, wait 10 to 20 seconds, come back (the app stops any capture "
                + "itself 40 s after it left the screen). Then \"Read result and close\".\n"
                + "2. \"3. Declare what you heard\" (tone and sound).\n"
                + "3. \"2. Open the page with a decoy origin\": the app now allows the microphone for another origin. Press "
                + "\"Start microphone\" in the page: it must say refused. \"Read result and close\".\n"
                + "4. Optional audio focus: start music in another app, repeat step 1 and then \"4. Declare audio focus\".\n"
                + "5. Set the result. If the page does not load, the status line tells why (address, fingerprint, "
                + "network). At the end the app keeps no audio; you can take the microphone permission away in the phone's "
                + "app settings if you want.";
    }

    @Override
    public String limits() {
        return "A pass shows that this WebView (this phone, this Android and WebView version) lets a page from one https "
                + "origin capture the microphone through getUserMedia after the app granted it, with an AudioWorklet, and "
                + "play sound. It does not prove: the same with the production origin and its certificate (the test uses a "
                + "pinned self-signed one), the production page's own audio code or speech quality, capture over long "
                + "sessions, Bluetooth or wired headsets, calls or other apps taking the microphone, behaviour on other "
                + "phones or WebView versions, or the background and screen-off behaviour unless the optional run was done. "
                + "The negative test switches the app's allowed origin to a decoy; it shows the app's origin check and the "
                + "WebView's refusal, not an attack from a second real origin. Playback is heard by the tester; audio focus "
                + "is only what the tester observed.";
    }

    @Override
    public List<TestAction> actions() {
        return Arrays.asList(
                action("0. Set the test page (address and certificate fingerprint)", this::configure),
                action("1. Open the page (allowed origin = configured)", h -> open(h, MicTestActivity.MODE_CONFIGURED)),
                action("2. Open the page with a decoy origin (negative test)", h -> open(h, MicTestActivity.MODE_DECOY)),
                action("3. Declare what you heard (tone and sound)", this::declareHeard),
                action("4. Declare audio focus (other app's music)", this::declareFocus),
                action("5. Re-evaluate", h -> reevaluate(h)));
    }

    private void configure(ItemHost host) {
        MicPrefs p = MicPrefs.get(host.activity());
        host.askText("Test page address", "https://host:port (as the supervisor gave it)", text -> {
            String o = OriginPolicy.normalize(text);
            if (o == null) {
                host.status("not an https origin (https://host[:port], no path): nothing saved");
                return;
            }
            host.askText("Certificate fingerprint", "SHA-256 of the server certificate (64 hex digits)", fp -> {
                String f = OriginPolicy.normalizeFingerprint(fp);
                if (f == null) {
                    host.status("not a SHA-256 fingerprint: nothing saved");
                    return;
                }
                p.setOrigin(o);
                p.setFingerprint(f);
                host.put("setup.origin_scheme", "https");
                // No hash of the address: addresses of a private network are few enough to be found from a hash.
                host.put("setup.fingerprint_sha256_prefix", f.substring(0, 16));
                host.status("saved; the address and fingerprint stay on the phone and are not exported");
            });
        });
    }

    private void open(ItemHost host, String mode) {
        Context c = host.activity();
        if (!MicPrefs.get(c).configured()) {
            host.status("set the test page first (button 0)");
            return;
        }
        host.status("page opened; use it, then \"Read result and close\" at the bottom of that screen");
        c.startActivity(new Intent(c, MicTestActivity.class).putExtra(MicTestActivity.EXTRA_MODE, mode));
    }

    private void declareHeard(ItemHost host) {
        host.askYesNo("WebAudio tone", "Did you hear the tone of \"Play tone (WebAudio)\" from the phone?", tone -> {
            host.put("declared.cfg.heard_tone", tone ? "yes" : "no");
            host.askYesNo("Audio element", "Did you hear the sound of \"Play sound (audio element)\"?", aud -> {
                host.put("declared.cfg.heard_aud", aud ? "yes" : "no");
                reevaluate(host);
            });
        });
    }

    private void declareFocus(ItemHost host) {
        String[] labels = {"Kept playing, same volume", "Got quieter", "Paused", "I did not test it"};
        String[] values = {"unchanged", "quieter", "paused", "not_tested"};
        host.askChoice("Music of another app during the tone", "While the page played the tone or the sound, what did the "
                + "music of another app do?", labels, i -> {
                    host.put("declared.focus.music_during_playback", values[i]);
                    host.askChoice("Music during the capture", "While the page captured the microphone, what did the music of "
                            + "another app do?", labels, j -> {
                                host.put("declared.focus.music_during_capture", values[j]);
                                host.put("declared.focus.note", "recorded only: the design gives no pass rule for audio focus");
                            });
                });
    }

    private void reevaluate(ItemHost host) {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        for (ItemRecord.Measurement x : host.record().measurements()) {
            m.put(x.key, x.value);
        }
        de.famfeser.lyndrix.g0.mic.MicAssessment a = de.famfeser.lyndrix.g0.mic.MicAssessment.evaluate(m);
        host.suggest(a.verdict, a.reasons.toString());
    }
}
