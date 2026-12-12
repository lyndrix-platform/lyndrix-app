# G0 device test checklist (build 1)

Real-device tests for the Lyndrix phone app, run on the reference phone (a current Samsung flagship,
Android 16 / One UI). This build covers three items; the others follow in the next build. The test app
needs no server and sends nothing anywhere: every result stays on the phone until you export the report.

## Install

1. Open the repository's GitHub Actions page, the run `pr-build` of branch `test/g0-device-tests`, and
   download the artifact `lyndrix-g0-debug-apk` (a zip containing `app-g0-debug.apk`).
2. Unzip it on a computer or on the phone, copy the APK to the phone and open it. Allow "install unknown
   apps" for the file manager when Android asks.
3. The app installs next to the normal apps as **Lyndrix G0** (id suffix `.g0`). Debug signed; it does not
   replace the production app.

## Before you start

- The phone has a screen lock (PIN, pattern or password) **and** at least one fingerprint (or face)
  enrolled. G0-13 cannot run without it.
- Charge above 50 percent, Wi-Fi on, notifications allowed for the app.
- Do the items in this order: G0-7, G0-12, G0-13. G0-13 step 6 and 7 change the phone's security
  settings; do them last and restore the settings afterwards.

How the app works: the start screen lists all G0 items. Tap an item to open it. Each item shows what the
design asks, the steps, buttons to run, a result (pass, fail, changed, not run), the measurements and a
notes field. "changed" means: it works, but not the way the design assumed (say how in the notes). The
app proposes a result after a run; you can always overwrite it with the four result buttons.

## G0-7 Crypto with the declared dependencies

**Preparation:** none.

**Steps**
1. Open G0-7, tap "Run crypto checks".
2. Every `check.*` line must read `ok`. The result is set for you; confirm or overwrite.

**Notes:** write down any check that failed and the `provider.*` lines if something looks odd.

**Hand over:** the exported report contains fixed and fresh vectors (`vector.*`): a sealed blob with its
throwaway recipient key, and a signed statement with its public key. Give the report to whoever checks the
server side (pycryptodome). The report states the layout under `vector.format.*`.

## G0-12 On-device speech recognition and synthesis (German)

**Preparation:** Wi-Fi on for the first steps; a quiet room. Reference sentence to read aloud (shown in
the app): *Wie wird das Wetter morgen in Berlin*.

**Steps**
1. "1. Inspect recognizers and voices". Check `stt.on_device_recognizer_created`,
   `stt.german.installed_on_device` and `tts.german_offline_voices`.
2. If German is not installed on the device: "2. Request German model download" on Wi-Fi, wait a few
   minutes, then inspect again.
3. Online: "3. Recognise German (on-device)", allow the microphone, read the sentence. Do it three times.
4. Switch on flight mode (Wi-Fi and mobile data off) and repeat step 3 three times. The report labels each
   run online or offline from what the system reports (`network_at_start`).
5. Still offline: "4. Speak with the best offline German voice" and "5. Speak with the default voice".
   For the audio focus check, start music in another app before tapping and note whether it paused or got
   quieter.
6. Switch flight mode off. Set the result.

**Notes:** how good the recognition and the voice sounded (clear, robotic, wrong words), whether anything
needed a download or a settings change, audio focus behaviour of the other app, anything odd.

## G0-13 Keystore key with per-use user authentication

**Preparation:** screen lock and fingerprint set (see above). Allow notifications when asked.

**Steps**
1. "1a. Inspect" and "1b. Generate key". Read `key.strongbox_requested_and_granted` and
   `keyinfo.security_level`.
2. "2a. Sign with the prompt": authenticate with fingerprint or screen lock. Then "2b. Sign without
   authentication": it must report refused.
3. "3. Record attestation chain".
4. Unlocked phone: "4a. Notification A now", open the notification shade, tap the action
   "Confirm (variant A)", authenticate. Repeat with "4b" (variant B).
5. Locked phone: tap "5a. Notification A in 20 s", lock the phone at once (side key), wait. When the
   notification appears on the lock screen, tap its action. Write into the notes exactly what you saw and
   had to do: was the content visible on the lock screen, did it ask to unlock first, how many prompts,
   which screen showed. Repeat with "5b" (variant B).
6. New fingerprint: open the phone's settings, add one more fingerprint, return to the app and tap
   "6/7. Check the key". Then run "2a" again. If the key was invalidated, run "1b" again.
7. Screen lock removal: run "1b", remove the screen lock in the settings (choose swipe or none), return to
   the app, tap "6/7. Check the key". Set the lock again afterwards.
8. Set the result.

**Notes:** per step what happened (for 5, 6 and 7 the exact behaviour), the settings path you used, and
which fingerprint or lock changes you made. The `key_check.N` lines contain the phone's own answer
(for example `KeyPermanentlyInvalidatedException`).

**Hand over:** `sign.statement_utf8`, `sign.statement_hex`, `sign.signature_der_hex`, `sign.public_point_hex`
and `sign.signed_layout` describe the exact bytes that were signed, so the server side can verify them.

## Export the report

1. On the start screen tap "Export report (JSON + Markdown) and share".
2. In the share sheet choose where to send both files (mail, a messenger, a cloud folder you own). The files
   are also kept in the app's private folder.
3. The report holds the phone model, Android version, app build, and per item the result, the measurements,
   your notes and a timestamp. It also holds your spoken test sentence as recognised text; it contains no
   account names, no server addresses and no phone identifiers.

## All G0 items of the design

| Item | What | This build |
|---|---|---|
| G0-1 | Push wake under Doze (UnifiedPush/ntfy, 30+ minutes screen off) | next build |
| G0-2 | Location foreground service from a push, tap-to-share, background location | next build |
| G0-3 | Encrypted push (RFC 8291) for notifications and wakes | next build |
| G0-4 (a-f) | Assistant role listing with runtime-enabled components, keyguard observation | next build |
| G0-5 | Microphone from the remote-loaded UI (getUserMedia, AudioWorklet, audio focus) | next build |
| G0-6 | Wi-Fi name permissions, activity and step APIs without Play Services | next build |
| G0-7 | Crypto with the declared dependencies, sealed reports, presence signatures | **in this build** |
| G0-8 | Credential backup and restore on a new phone | next build |
| G0-9 | Who can publish to push topics (throwaway test server) | next build |
| G0-10 | App framework line (7.x with risk note or patched release) | next build |
| G0-11 | Background answer and periodic report per capability | next build |
| G0-12 | On-device speech recognition and synthesis | **in this build** |
| G0-13 | Keystore key with per-use authentication, notification prompt, attestation | **in this build** |
| G0-14 | Assist entry over the keyguard, native unlock and locked-voice screens | next build |
