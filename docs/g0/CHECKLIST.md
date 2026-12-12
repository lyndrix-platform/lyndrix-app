# G0 device test checklist (build 2)

Real-device tests for the Lyndrix phone app, run on the reference phone (a current Samsung flagship,
Android 16 / One UI). This build covers three items; the others follow in the next build. The test app
needs no server and has no network permission at all: every result stays on the phone until you export the
report.

> **Before you start**
> - Install **only the APK the supervisor hands over** (or the artifact of the run you were told to use).
> - **Export the report before every update** of the app.
> - **A PASS never needs a change to a phone setting.** The standard run changes none; the optional
>   security steps at the end of G0-13 are not needed and are best skipped.
> - G0-13 step 5 must be done with the phone **locked when the notification is posted**, and you must tap
>   the action without unlocking first.
> - G0-12: **stay in flight mode until the fifth offline recognition run has finished.**

## Install and update

1. Open the repository's GitHub Actions page, the run `pr-build` of branch `test/g0-device-tests`, and
   download the artifact `lyndrix-g0-debug-apk` (a zip containing `app-g0-debug.apk`).
2. Unzip it on a computer or on the phone, copy the APK to the phone and open it. Allow "install unknown
   apps" for the file manager when Android asks.
3. The app installs next to the normal apps as **Lyndrix G0** (id suffix `.g0`). It does not replace the
   production app.

**Updating to a newer build:** every g0 build is signed with the same fixed, public test key, so a newer
build installs over the older one and keeps your results and the test key. You do not need to uninstall.
Still, export the report before you install a newer build (see "Export the report"). If Android ever says
the app cannot be updated, the older build came from somewhere else: export the report first, then uninstall
and install again (this deletes the stored results).

## Preparation

- The phone has a screen lock (PIN, pattern or password) **and** at least one fingerprint (or face)
  enrolled. G0-13 cannot run without it.
- Charge above 50 percent, Wi-Fi on, notifications allowed for the app.
- Do the items in this order: G0-7, G0-12, G0-13.
- The optional security steps at the end of G0-13 change phone settings. Only the owner of the phone decides
  about them. You can skip them: leave them as "not run".

How the app works: the start screen lists all G0 items. Tap an item to open it. Each item shows what the
design asks, the steps, buttons to run, a result (pass, fail, changed, not run), the measurements and a
notes field.

- **pass** = behaves as the design assumes. **fail** = does not. **changed** = it works, but not the way
  the design assumed (say how in the notes). **not run** = not enough measured yet.
- After a run the app proposes a result ("Measured suggestion") and lists its reasons. You may choose a
  different result with the four result buttons, but then the app asks for a reason and the report shows
  "tester override" next to the measured suggestion. A pass is therefore never silent when the
  measurements said otherwise.
- "Clear measurements of this item" also resets the result to "not run". Your notes stay.
- If you choose a result when no test has measured one yet, the app also asks for a reason and the report
  shows it as a tester override.
- A measurement line with a long name such as `check.hkdf_rfc5869_case1` or `provider.ecdh` is just a
  recorded value; you only need to read the ones the steps mention.

## G0-7 Crypto with the declared dependencies

**Preparation:** none.

**Steps**
1. Open G0-7, tap "1. Run crypto checks".
2. Every line starting with `check.` must read `ok`. If one does not, write it into the notes.
3. Export the report and give the vectors (lines starting with `vector.`) to whoever checks the server
   side. The report states the layout under `vector.format.*`. No private key is exported; the one
   throwaway key needed to open the test blob is a published test constant of the app source.
4. When the server side has opened the phone's blob and verified the phone's signature, tap
   "2. Record server check: passed" (or "failed") and write down who checked what. Running the checks again
   makes new vectors and removes that record.

**What the result means:** the phone side is checked here (the app compares the phone's crypto with answers
from a reference implementation). The app suggests **changed** ("partial: phone side only") until the server
direction is recorded; only then **pass**. A failed phone check or a failed server check is **fail**.
Covered: ECDH P-256, HKDF-SHA-256, AES-GCM and ECDSA P-256 on the phone, the sealed-box layout and the
presence statement. Not covered: the server direction (until recorded) and RFC 8291 push encryption (not in
this build, it belongs to G0-3).

## G0-12 On-device speech recognition and synthesis (German)

**Preparation:** Wi-Fi on for the first steps; a quiet room. Reference sentence to read aloud (shown in
the app): *Wie wird das Wetter morgen in Berlin*.

**Steps** (the numbers are the numbers of the buttons)
1. Button 1 "Inspect recognizers and voices". Check that the on-device recognizer was created, whether
   German is installed on the device, and how many offline German voices exist.
2. If German is not installed: button 2 "Request German model download" on Wi-Fi, wait a few minutes, then
   button 1 again.
3. Optional comparison, online: button 3 "Recognise German (on-device)", allow the microphone, read the
   sentence. Do it twice.
4. Switch on flight mode (Wi-Fi and mobile data off) and **stay offline until the last run is finished**.
   Tap button 3 and read the sentence, **at least five times**. Wait for "finished" before the next run.
   The app reads the network state at the start and again at the end of every run; a run during which the
   connection came back does not count. After each run the app shows the recognised text and asks "Does the
   text match what you said?": answer Yes or No. A run counts only with a non-empty text and Yes. A run in which you stayed silent counts as a failed run; to start
   over use "Clear measurements of this item".
5. Still offline: button 4 "Speak with the best offline German voice" and button 5 "Speak with the default
   voice". For the audio focus check start music in another app before tapping and note whether it paused or
   got quieter.
6. Switch flight mode off. Set the result.

**Pass rule for recognition:** the on-device recognizer exists, German is installed, and at least five offline
runs each produced a non-empty final text that you confirmed as matching. All offline runs are used, not the best one. The report gives the median and
the worst time from end of speech to final text. The design sets **no number** for this latency on the phone
(ADR-0013 names only the server-side `first_token_ms`), so the report marks the latency criterion "no
threshold in the design" and only reports the numbers. The word error rate against the reference sentence is
reported (median, worst), it is not a pass criterion. Synthesis passes when an offline German voice spoke
while the phone was offline (checked at start and end).

**Notes:** how good the recognition and the voice sounded (clear, robotic, wrong words), whether anything
needed a download or a settings change, audio focus behaviour of the other app, anything odd.

## G0-13 Keystore key with per-use user authentication

**Preparation:** screen lock and fingerprint set (see above). Allow notifications when asked.

**A PASS never needs a change to a phone setting.** The standard run below changes none.

**Standard run** (changes no phone setting)
1. "1a. Inspect" and "1b. Generate key". Read `key.hardware_backing` (TEE or StrongBox) and
   `keyinfo.security_level`. Below Android 12 (API 31) the phone cannot tell TEE and StrongBox apart; the
   report then says "TEE or StrongBox not distinguishable on this API level".
2. "2a. Sign with the prompt": authenticate with fingerprint or screen lock. Then "2b. Sign without
   authentication". It must say **refused because the user is not authenticated**. If it says
   "inconclusive", the test proved nothing (for example the key was missing); generate the key and run 2b
   again.
3. "3. Record attestation chain".
4. Unlocked phone: "4a. Notification A now", open the notification shade, tap the action
   "Confirm (variant A)", authenticate. Repeat with "4b" (variant B).
5. **Locked phone (needed for a pass):** tap "5b. Notification B in 20 s", press the side key at once to lock
   the phone and wait until the phone is locked and the notification shows on the lock screen. Tap its
   action **without unlocking first**. Write into the notes exactly what you saw and had to do: was the
   content visible on the lock screen, did it ask to unlock first, how many prompts, which screen showed.
   Repeat with "5a" (variant A; Android normally makes you unlock first). The app records whether the phone
   was locked when the notification was posted and when the prompt appeared. A run where you unlocked first
   is recorded as "unlocked first" and does **not** count as the locked case.
6. Set the result. In the notes write which steps you ran and anything unexpected.

## G0-13 optional security steps (change phone settings, not needed for a pass)

Skip this section unless the owner of the phone decides otherwise. Leave these steps as "not run".

**O1. Add a fingerprint - optional, changes a phone setting, reversible.** Do it last. Add one more
fingerprint in the phone's settings, come back, tap "O1/O2. Check the key", then "2a" again. If the key was
invalidated, run "1b" again.

> **WARNING, O1: adding a fingerprint changes your phone's security.** The owner of the phone decides.
> Side effects: Android may invalidate keys of other apps that are bound to your fingerprints, and apps
> that react to "a new fingerprint was added" may ask you to sign in again. How to undo it: after the
> test open the phone's settings (Security / Biometrics / Fingerprints) and delete the extra fingerprint.
> Keys of other apps that were invalidated cannot be restored; the app concerned asks you to set it up
> again. Then run "1b. Generate key" again in the G0 app if you want to continue testing.

**O2. Remove the screen lock - DO NOT RUN ON A PHONE IN DAILY USE.** Run "1b", remove the screen lock in the
settings (choose swipe or none), return to the app, tap "O1/O2. Check the key".

> **WARNING, O2: DO NOT RUN ON A PHONE IN DAILY USE.** Removing the screen lock deletes data that is bound
> to the lock: **all enrolled fingerprints and face data, payment cards and tokens (for example Samsung
> Wallet/Pay), Secure Folder content, passkeys and the authentication-bound keys of other apps**. This
> cannot be undone by setting the lock again. Restore path if it was done anyway: set the screen lock
> again, enrol your fingerprints again, add your payment cards to the wallet again, restore the Secure
> Folder from a backup, and check each app that signs in with biometrics or a passkey. Only do this on a
> spare phone or after backing up everything above.

Neither O1 nor O2 is part of the pass rule. Without them the result is judged on the standard run alone;
key invalidation is then simply not tested on this phone.

**Pass rule.** G0-13 passes only if all of this was measured:
- the key is hardware-backed (TEE or StrongBox, the report says which), per-use authentication is required
  and enforced by the hardware, and there is no validity window;
- the attestation chain has at least two certificates, the attestation extension is present, the challenge
  is echoed, and each certificate is signed by the next;
- signing without authentication was refused **because the user is not authenticated**, on a valid key
  (a missing or invalidated key gives "inconclusive", never a pass);
- at least one signature through the prompt verified with the public key;
- at least one prompt was started from a notification that was posted while the phone was locked **and was
  still locked when the prompt appeared** (not "unlocked first"), and produced a verified signature (lock
  state recorded when posted, when the prompt appeared and when signing).

If something measured contradicts this the app suggests **fail** (for example a software key or a signature
without authentication) or **changed** (for example no usable attestation); if something was not run yet it
suggests **not run** and lists what is open. Each suggestion lists its reasons.

**Notes:** per step what happened (for step 5 the exact behaviour), and, if you ran an optional step, the
settings path you used and which fingerprint or lock changes you made. The `key_check.N` lines contain the phone's own answer (for example
`KeyPermanentlyInvalidatedException`).

**Hand over:** `sign.statement_utf8`, `sign.statement_hex`, `sign.signature_der_hex`, `sign.public_point_hex`
and `sign.signed_layout` describe the exact bytes that were signed, so the server side can verify them.

## Export the report

1. On the start screen tap "Export report (JSON + Markdown) and share".
2. In the share sheet choose where to send both files (mail, a messenger, a cloud folder you own). The files
   are also kept in the app's private folder.
3. The report holds the phone model, brand and device name, Android version, security patch level, build
   display string, whether a screen lock is set, the app build and commit, and per item the result, the
   measurements, your notes and a timestamp. It also holds your spoken test sentence as recognised text and
   the attestation certificates of the test key, which can be specific to the phone's batch or device. It
   contains no account names, no server addresses and no device serial number or advertising id. **Send it
   only to the design team and do not post it publicly.**

## When you are done

1. Export the report (above) and check that you received both files.
2. Delete the shared copies you do not need (in the mail or messenger app, the downloads folder, the APK
   zip).
3. If you added a fingerprint (optional step O1), delete it in the phone's settings.
4. Uninstall **Lyndrix G0** (Settings > Apps). This removes the app's results (`g0_state`), the report
   copies in its private folder and the test key `g0_presence_key` from the keystore.
5. Switch "install unknown apps" off again for the file manager (or browser) you used.
6. Make sure flight mode is off and the screen lock and your fingerprints are as you want them.

## All G0 items of the design

| Item | What | This build |
|---|---|---|
| G0-1 | Push wake under Doze (UnifiedPush/ntfy, 30+ minutes screen off) | next build |
| G0-2 | Location foreground service from a push, tap-to-share, background location | next build |
| G0-3 | Encrypted push (RFC 8291) for notifications and wakes | next build |
| G0-4 (a-f) | Assistant role listing with runtime-enabled components, keyguard observation | next build |
| G0-5 | Microphone from the remote-loaded UI (getUserMedia, AudioWorklet, audio focus) | next build |
| G0-6 | Wi-Fi name permissions, activity and step APIs without Play Services | next build |
| G0-7 | Crypto with the declared dependencies, sealed reports, presence signatures | **in this build** (phone side; server direction recorded by hand) |
| G0-8 | Credential backup and restore on a new phone | next build |
| G0-9 | Who can publish to push topics (throwaway test server) | next build |
| G0-10 | App framework line (7.x with risk note or patched release) | next build |
| G0-11 | Background answer and periodic report per capability | next build |
| G0-12 | On-device speech recognition and synthesis | **in this build** |
| G0-13 | Keystore key with per-use authentication, notification prompt, attestation | **in this build** |
| G0-14 | Assist entry over the keyguard, native unlock and locked-voice screens | next build |
