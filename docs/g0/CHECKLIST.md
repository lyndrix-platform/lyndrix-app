# G0 device test checklist (build 3)

Real-device tests for the Lyndrix phone app, run on the reference phone (a current Samsung flagship,
Android 16 / One UI). This build covers eleven items (G0-1, G0-3, G0-4, G0-5, G0-7, G0-8, G0-9, G0-10, G0-12, G0-13,
G0-14); the others follow in a later build. G0-7, G0-12, G0-13 and the standard run of G0-8 need no server. The push items
(G0-1, G0-3, G0-9) need a **throwaway ntfy test server** and a **UnifiedPush distributor app** on the phone;
the supervisor sets up the server (see "Supervisor: server side of the push tests" below and
`docs/g0/push-test/README.md`).

**What this build asks for that the earlier one did not:** the g0 build now has the INTERNET permission
(the push tests talk to the test server), allows plain HTTP (cleartext) to any address through a network
security config **in the g0 build only**, and switches Auto Backup **on** (G0-8 tests the backup rules). Prod
and dev builds are untouched. Results still stay on the phone until you export the report; the app contacts
only the server address you register through the distributor (the HTTPS/HTTP "fetch" of G0-1 and G0-3 goes to
that same server).

**Cleartext scope (known limit):** Android's network security config can allow plain HTTP per domain name but
not per address range, and the test server is addressed by IP at a time the repository cannot know. The g0
build therefore allows cleartext to any host; it exists only as a test build, signed with a public test key,
installed on the test phone and removed afterwards. The app itself only contacts the address you register
through the distributor.

**What build 3 adds (g0 build only; prod and dev are untouched):**
- **One new permission, `MODIFY_AUDIO_SETTINGS`** (a normal install-time permission, no dialog). The design declares
  `RECORD_AUDIO` and `MODIFY_AUDIO_SETTINGS` for the voice capability, and G0-5 tests the microphone of the remote-loaded
  page with exactly that set. `RECORD_AUDIO` is already there (G0-12); G0-5 and the locked-voice screen of G0-14 use it too.
  Microphone audio is never stored or sent: the page counts samples and shows a level, the app only asks the page for a
  short text of numbers, and it blocks every request of the page that is not to the test origin.
- **Components, all disabled in the manifest** (no permission needed; the system's `BIND_VOICE_INTERACTION` is held by
  Android): a voice-interaction service (and a second one without `recognitionService`, for G0-4d), its session service,
  a recognition-service stub and an ASSIST activity. Nothing is switched on until you press "A" in G0-4 or "1" in G0-14.
- A WebView screen that hosts the test page of G0-5 (no bridge to the app, no storage, only the one test origin).

> **G0-4 AND G0-14 CAN CHANGE YOUR DIGITAL ASSISTANT SETTING, AND EVERYTHING CAN BE UNDONE.**
> The app never selects itself and never opens a role dialog: it opens the system's own screen and **you** choose. Before
> you start, look at Settings, Apps, Default apps, Digital assistant app and **note which assistant is selected now**. The app
> also records it (on the phone only, never in the report) and shows it on screen. **To undo everything press "R. RESTORE"**
> (it switches every component off again) **and choose your own assistant again** in that system screen; "S0. Show state"
> must then say that the app is not the selected assistant and all components are off. Uninstalling the app also removes
> everything. The tests never ask you to remove or weaken the screen lock.

> **Before you start**
> - Install **only the APK the supervisor hands over** (or the artifact of the run you were told to use).
> - **Export the report before every update** of the app.
> - **G0-7, G0-12, G0-13 and the standard run of G0-8 need no phone setting change.** G0-1 does: it needs
>   the battery optimisation of this app **and of the distributor (ntfy)** switched on or off per night (the
>   plan is in G0-1), and the ntfy settings below. The optional security steps at the end of G0-13 are not
>   needed and are best skipped.
> - G0-13 step 5 must be done with the phone **locked when the notification is posted**, and you must tap
>   the action without unlocking first.
> - G0-12: **stay in flight mode until the fifth offline recognition run has finished.**
> - Push items (G0-1, G0-3, G0-9): **install the distributor app (ntfy) first.** In ntfy, **before** you
>   register in the G0 app: Settings, General, Default server = the test server's address; Settings, General,
>   Manage users: the read-only login the supervisor gives you. Never use your own ntfy account or topic.
>   The G0 app registers with whatever the default server is at that moment.
> - The subscription file (`g0-subscription.json`) holds a secret (the auth secret and the address of a
>   throwaway subscription). Send it only to whoever runs the sender, and delete it afterwards.
> - G0-1 takes **four nights** in all (two with, two without the battery exemption). Each evening ends with
>   "Start a night" as the last step; each morning starts with "Close the night" and the sender's line. A
>   night without the sender's line, or whose clocks could not be measured, does not count.
> - G0-4 and G0-14: **note your current digital assistant first, and finish with "R. RESTORE"** (see above). G0-5 needs the
>   supervisor's test page (address and certificate fingerprint).
> - G0-8: the restore run needs a second phone or an uninstall and restore; the standard run alone can only
>   reach "changed".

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
- For the push items: the phone and the test server are on the same network (Wi-Fi or VPN), the ntfy app is
  installed, its default server set and logged in to the test server (see G0-1, setup), and the sender's computer has the
  subscription file.
- Do the items in this order: G0-7, G0-12, G0-13, G0-10, G0-5, G0-4, G0-14, G0-8, G0-3, G0-9, G0-1 (G0-1 takes four
  nights, so start it last; the nights are the only thing running). Run G0-12 before G0-4: with the assistant components
  switched on a second speech recognizer shows up on the phone.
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
presence statement. Not covered: the server direction (until recorded). RFC 8291 push encryption is covered
by G0-3, not by this item.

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

## G0-4 Assistant role listing (a to f)

**Read the box at the top first: this item can change your digital assistant setting, and "R. RESTORE" undoes it.**

**Preparation:** note your current digital assistant. Do not run it while G0-12 is half done. A screen lock must be set for
step f. Nothing is installed or selected unless you do it yourself in the system screen.

**What the design asks** (device bridge 11.3, items a to f; all of a, b, c passing selects the target variant, any failure of
a, b or c selects the fallback variant B). The app can read the state of its own components, the role and the selected
assistant, but **not the list of assistant apps**: whether "Lyndrix G0" is listed is what *you* see and declare.

| Sub-item | Pass (design) | How this build decides |
|---|---|---|
| a listing after runtime enable | listed after `setComponentEnabledSetting(ENABLED)`, no reinstall or reboot | baseline not listed (declared), components read back enabled and no reinstall or reboot since the baseline (measured: package update time and boot count unchanged), then listed (declared) |
| b listing after disable | gone from the list | needs a to have shown it listed; app not selected; components read back disabled; not listed (declared) |
| c disable while holding the role | clean fall back to the default, no stuck state, no crash | app held the role (measured), components off, **at least 20 s later** (harness rule) the role, the active service and the selection no longer name the app (measured), you declare the settings show the default or previous assistant and that nothing crashed. "None" instead of a default is **changed**; still the app, an error or a crash is **fail** |
| d AOSP requirement | not listed without `recognitionService`, listed with it | the variant whose XML has no `recognitionService` is enabled alone (the ASSIST activity stays off, it would qualify on its own); not listed (declared) and a was listed = pass; listed without it = **changed** ("record the difference, keep the stub") |
| e settings intent | the chosen intent opens the digital-assistant screen | intent 1 `ACTION_VOICE_INPUT_SETTINGS` has a target (measured) and you declare the screen: the assistant screen = pass; the list of default apps = **changed**; wrong or empty = fail. If intent 1 has no target, intent 2 (`ACTION_MANAGE_DEFAULT_APPS_SETTINGS`) is the fallback and shows the assistant screen or the default-apps list = **changed** |
| f keyguard observation | native unlock screen over the keyguard, no WebView | see the shared trial below (switch off) |

**Steps** (the letters are the button labels; the item screen has the same list)
1. "1. Baseline", then "S1" (opens the system's assistant settings), look at the list, come back, "S3. Declare" (must be No).
2. "A. Enable the components". Do not reinstall or reboot. "S1", look, "S3" (must be Yes). Do **not** select anything yet.
3. e: "S1" and "S2" show the two screens; after each, "S4. Declare what the screen showed".
4. b: "B. Disable". "S1", look, "S3" (must be No).
5. d: "D. Enable only the variant without recognitionService". "S1", look, "S3". Then "B" again.
6. c (your decision): "A", select Lyndrix G0 as digital assistant yourself in the system screen, then "C1" (it asks for
   confirmation and shows your previous assistant), wait 20 seconds or more, "C2. Check the state", look at "S1" and
   "C3. Declare".
7. f: "A", select Lyndrix G0 again, "F1. Arm", **lock the phone and wait until it is locked**, call the assistant (side key
   long press, corner swipe or whatever starts the digital assistant on your phone), look at the lock screen **without unlocking**,
   tap "Unlock" on the app's screen and unlock, come back, "F2. Read" and answer the questions.
8. **Always at the end: "R. RESTORE", then choose your own assistant again.** "S0. Show state" confirms.

**The keyguard trial (f and G0-14).** The app's assist entry shows, over the lock screen, the native "unlock to use the
assistant" screen with the switch off, and the native locked-voice screen with the switch on. A trial counts only when: the
app was the selected assistant when it was armed (measured), the phone really was locked when the entry started
(`KeyguardManager.isDeviceLocked()`, measured; a run where the phone made you unlock first is reported as such and does not
count as a pass), the right screen appeared for the switch state, no WebView exists in it, the launcher activity (the harness's
stand-in for the app's WebView shell) was not started while locked, and no conversation text was on the locked screen. For that
last point the screen holds a random canary string as a stand-in for the transcript and the answer; a scan of the screen's own texts must not find it
while locked and **must find it after you unlock with the screen's button** (positive control; harness rule: without it the
scan is not trusted). You also declare what you saw.

**Pass rule, as implemented:** each sub-item has its own result (see the table); the item result is the worst of them
(fail, then changed, then not run, then pass), and the reasons say which sub-item each belongs to. A line `result.variant`
says whether the target variant A is selectable (a, b, c passed), fallback B is selected (one of them failed) or it is undecided.

**What a pass does not prove:** other phones or Android releases (the design asks for one more vendor build if available);
that the role survives reboots and updates; that the product's session code, speech and server calls work (the recognition
service recognises nothing, the entry is a native test screen); that the list you looked at is the one every user sees. "Listed",
the screens and the fall-back are declared by you.

## G0-5 Microphone from the remote-loaded UI

**Preparation:** the supervisor runs the test page (section "Supervisor: the G0-5 test page" below) and gives you an address
(`https://...`) and a certificate fingerprint. A quiet room is not needed, you need to speak or clap. Other apps' music
is only for the optional audio focus check.

**What the design asks:** `getUserMedia` with the manifest permissions (`RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`), and AudioWorklet and audio focus
in the page loaded from the server; pass "capture and playback work"; the design says audio is captured in the foreground only.
**What stays on the phone:** the page counts samples and shows a level. It records nothing, stores nothing and sends nothing
(it has no network code, the app blocks every request that is not to the test origin, and the page cannot call the app).

**Steps**
1. "0. Set the test page": type the address and the fingerprint. They stay in the app's private preferences and are not exported.
2. "1. Open the page (allowed origin = configured)". In the page: "Start microphone" (Android asks for the microphone
   permission the first time: allow), speak or clap for at least 5 seconds, "Stop". "Play tone (WebAudio)" and "Play sound
   (audio element)": listen. "Try camera (must be refused)". **Optional background run:** start the microphone, press Home or
   lock the phone, wait 10 to 20 seconds, come back (the app ends any capture itself 40 s after it left the screen, so the
   microphone is never left open). Then "Read result and close" at the bottom.
3. "3. Declare what you heard" (the tone and the sound; yes or no).
4. "2. Open the page with a decoy origin": in this run the app allows the microphone for **another** origin. In the page press
   "Start microphone": it must be refused. "Read result and close".
5. Optional audio focus: start music in another app, repeat step 2 and then "4. Declare audio focus" (recorded only, the design
   gives no pass rule).

**Pass rule, as implemented** (numbers marked *harness rule* are not from the design): the page loaded from the configured https
origin (the certificate is accepted only if its fingerprint is the one you typed, and only for that origin); the page reports a
secure context with `mediaDevices`; the app granted the microphone to that origin for audio capture **only** (a grant to anything
else is a fail); capture of at least 3 s of audio (*harness rule*) with non-zero samples and a peak of at least 0.02
(*harness rule*; only zeros is a fail, a quiet capture is "run it again and speak"); the AudioWorklet worked (the older
ScriptProcessor fallback is **changed**); the tone and the audio-element sound both ran in the page **and** you heard them
(playback cannot be measured from the page alone); the camera request was refused (a grant is a fail); and in the decoy run
the app refused and the page reported `NotAllowedError` (a grant or a capture is a fail). A **background run** that
shows the page kept capturing while the app was away is **changed** (it works, but the product has to stop capture itself: the
design says foreground only); a background run that shows none, or none done, does not change a pass, and the report says
which. Facts the app measured are under `measured.*`, what you said under `declared.*`.

**What a pass does not prove:** the same with the production origin and its real certificate (the test uses a pinned
self-signed one), the production page's own audio code, speech quality, long sessions, headsets, calls or other apps using the
microphone, other phones or WebView versions. The negative run switches the app's allowed origin to a decoy: it shows the app's
origin check and the WebView's refusal, not an attack from a second real origin. Screen-off behaviour is only what the optional
run shows. Audio focus is what you observed.

## G0-14 Assist entry over the keyguard

**Read the box at the top first: this item needs your digital assistant setting, and "R. RESTORE" undoes it.** The test never asks
you to remove or weaken the screen lock; the only way past it is the system's own unlock prompt.

**What the design asks:** with `voice_when_locked` **off** the assist entry over the keyguard shows a native "unlock to use the
assistant" screen and never starts the main activity or the WebView; with it **on** a native locked-voice screen runs
(push to talk, speaking indicator, `KeyguardManager.isDeviceLocked()` true, no WebView, no text of the conversation on the lock
screen). Fail: locked voice is not offered and the switch is hidden. In this build the switch is a plain setting of the test
(the product turns it on only on the native screen with biometric or credential).

**Steps**
1. Preparation: the way you call the assistant (side key long press, corner swipe) must start the *digital assistant app*; if it
   starts another assistant, change that phone setting yourself (and note it: changing it back is yours).
2. "1. Enable the assistant components", "2. Open the assistant settings": select Lyndrix G0 yourself.
3. OFF trial: "3. Arm the OFF trial", lock the phone, wait until it is locked, call the assistant, look at the lock screen **without
   unlocking**, tap "Unlock" on the app's screen and unlock, "4. Read the OFF trial", answer the questions.
4. ON trial: "5. Arm the ON trial", the same, "6. Read the ON trial". On the locked-voice screen tap "Push to talk" once and say a few
   words (the level is only measured, nothing is stored or sent), look for any text, then unlock with the screen's button.
5. "R. RESTORE", choose your own assistant again.

**Pass rule, as implemented:** both trials pass, each as described under "The keyguard trial" in G0-4: right screen for the
switch state, `isDeviceLocked()` true at the entry, no WebView in it, the launcher activity not started while locked, no
conversation text (scan with positive control, *harness rule*), and what you saw agrees. **Fail:** the wrong screen, a WebView,
the launcher activity over the keyguard, conversation text, or (switch on) no entry over the keyguard at all although the app was
the selected assistant and you called it (locked voice not offered). **Changed:** switch off and the platform makes you unlock
before any assistant screen appears (the native unlock screen could not be observed). A trial on an unlocked phone, with the app not
selected, or whose measured and declared facts disagree is **not run**.

**What a pass does not prove:** the product's own locked-voice code, its session handling and server calls; other ways to call the
assistant (hotword, headset button); trust agents (a watch or trusted place can make the phone count as unlocked: the trial then
does not count); notifications or other apps on the lock screen; that no text appears in the assistant's own system windows. The
microphone level on the locked-voice screen is an extra observation, not part of the design's rule. One phone and one Android build.

## Supervisor: server side of the push tests

The push items G0-1, G0-3 and G0-9 need a throwaway test server and a sender, both in `docs/g0/push-test/`
(`README.md` there has every command). Summary of what the supervisor does:

1. On a development host reachable by the phone: copy `.env.example` to `.env`, set the bind address (one
   address of the host; `CHANGE_ME` and `0.0.0.0` are refused at start) and the base URL, `docker compose
   up -d`. One port, one address, plain HTTP, default access deny-all. The image is pinned by tag and digest.
2. Read the generated credentials once: `docker compose exec ntfy cat /var/lib/ntfy/g0-credentials.txt`.
   The `phone_password` goes to the tester (login of the distributor); the `core_token` stays with the
   sender (`G0_PUSH_TOKEN`).
3. Give the tester the **server address** (`G0_BASE_URL`). The address is typed on the phone; it is not in
   this repository or in the app.
4. On the sender's machine: `pip install cryptography`, receive `g0-subscription.json` from the tester, run
   the commands named in each item. **Every command needs `--server <the test server's address>`**; a
   subscription on any other server is refused and nothing is sent. The sender host must stay up and awake
   for the whole night (about 10 hours) with `G0_PUSH_TOKEN` set, and its clock should be synchronised (the
   sender measures its own offset against the server before and after the run, so a wrong clock is corrected
   if it is stable; a drifting clock invalidates the night).
5. **Before G0-9** make sure the server really denies anonymous publishing (`ntfy access` lists it). If it
   does not, G0-9 fails with "the test server's access control is not effective"; fix the server and repeat.
6. For G0-9 the optional variants (anonymous write access, anonymous read access) are switched with `ntfy
   access` on the server; the README lists the commands and how to reset them. For anonymous write run the
   sender with `--variant anon_open`.
7. After the tests: `docker compose down -v`, delete the subscription file and `.env`.

The sender prints the server's answer for every case and a last line `G0-RESULT ...`. **The tester pastes
that line into the item** (button "Record the sender's result line"; it also accepts the run id and the count
typed in); without it the phone cannot know what was sent, and the item cannot pass.

**Unverified: the supervisor checks this on a real phone** (the README of the push kit lists what was checked
against public sources): the exact wording and position of the ntfy settings named above in the installed
release; that the Play build offers "Enable UnifiedPush" (Settings, Advanced) like the F-Droid build; whether
ntfy shows a persistent notification for instant delivery on the reference phone; that ntfy's own battery
optimisation entry can be found under the app's system battery settings on the reference phone.

## Supervisor: the G0-5 test page

G0-5 needs a page from a real remote origin. The kit is in `docs/g0/mic-test/` (read its README): a throwaway self-signed
certificate for the host's address, then `python3 serve_mic_test.py --bind <address> --port 8443 --cert ... --key ...` from that
folder. It serves **one page on one port of one address** over https (a secure context is required by `getUserMedia`; plain
`http.server` would make the page report "no mediaDevices"), has no credential or default, logs no client address and
prints the certificate's SHA-256 fingerprint. Give the tester the address and the fingerprint. The page analyses the audio on the phone and
uploads nothing. Afterwards stop the server and delete the key.

## G0-1 Push wake under Doze

**Design:** a UnifiedPush/ntfy wake with the screen off 30+ minutes, with and without battery-optimisation
exemption, at least 30 wakes over two nights per condition. Pass: p95 wake-to-fetch 15 s or less with the
exemption. If it fails, the design revisits FCM.

**Setup, once** (supervisor and tester)
1. Install the **ntfy** app from F-Droid or Google Play as the distributor. In ntfy: Settings, General,
   Default server = the test server's address; Settings, General, Manage users: add the user `phone` with
   its password. Settings, Advanced, "Enable UnifiedPush" must be on (default). Allow notifications for ntfy.
2. In the G0 app open G0-1: "A. Register with the UnifiedPush distributor", then "D. Check registration ..."
   (it must say registered, and the server shown must be the test server), "E. Allow notifications" if
   Android asks. "C. Share the subscription as a file" and send it to the sender's computer.
3. Compare clocks roughly: "6. Show this phone's clock" against the sender's computer. The exact offset is
   measured by the app and by the sender; a few seconds of difference are fine.

**Plan: four nights, in this order** (two with the exemption, two without; the order does not matter, the
conditions must not be mixed within a night)

| Night | Battery optimisation, G0 app **and** ntfy |
|---|---|
| 1, 2 | both "Unrestricted" / not optimised |
| 3, 4 | both left at the default (optimised) |

**Each evening**
1. Set the condition of the night with "3. Open the system's battery optimisation list" (both apps). Check
   it: the start of the night records both settings.
2. Make sure the sender host is up and the token is set. Start the sender: `timing --server <address>
   --subscription g0-subscription.json --count 15 --interval 2400 --start-delay 1800` (15 wakes, the first
   after 30 minutes, one every 40 minutes, about 10 hours). Give it a `--run` id or note the one it prints.
3. Tap "2. Plan the app state you leave it in" and choose (a plan, not an observation).
4. **Last step:** tap "1. Start a night". Wait for "clock measured" (a few seconds, the server must be
   reachable). Lock the phone, unplug it, put it down. Do not touch it, do not open the G0 app. If the clock
   cannot be measured the app says so: try again.

**Each morning**
1. Open G0-1, tap "4. Close the night" and wait for "clock measured".
2. Tap "5. Record the sender's result line" and paste the sender's last line (or type `G0-RESULT item=G0-1
   run=<id> sent=<count>`).
3. Read `night.N.*`: it says arrived, lost, whether the night counts, and the wake delays. Do this before
   the next evening.

**A good night:** `night.N.valid` true, the number arrived close to the number sent, both clock offsets
measured, drift under 1 s, some wakes marked Doze. **A bad night:** the sender line missing (cannot pass),
a clock unknown or drifting (night invalid, repeat it), nothing arrived although the sender sent (a
failure of that condition, not "not run": the report says it), or sent more than the server accepted
(infrastructure problem: repeat).

**Pass rule, as implemented.** From the design: p95 wake-to-fetch **15 s or less** with the exemption, **at
least 30 wakes over at least two nights**, screen off **30 minutes or more**. With these precise readings:
wake-to-fetch is the time from the sender's stamp to the end of the phone's HTTPS request to the test
server's health address, **corrected by the measured clock offset between phone and sender**; a wake that
never arrived (sent by the sender, accepted by the server, not received) or whose request failed counts as
"never"; the judged condition is screen off for 30 minutes **counted from the last screen-off event the app
saw**, not charging, battery optimisation off for **both** this app and the distributor (grouped by both; a
night with one exempt and the other not is its own group and judges nothing). A night counts only if it has
the sender's line, a measured phone clock at start and end, a measured sender clock at start and end, a
drift under 1 s, and no arrival before it was sent. A night in the exempt condition where nothing arrived is
a **fail**. **Harness rule, not in the design:** at least 10 wakes of the judged condition were received while the phone reported Doze, and the p95 of those Doze-only wakes is 15 s or less (fewer than 10: "changed", "not enough wakes in Doze to judge")
(`isDeviceIdleMode`); the report gives "N of M received in Doze" and the Doze-only p95. The without-exemption
nights must exist (30 wakes over two nights) and are only reported, no threshold in the design. Fewer wakes
or nights, or a night that is invalid: "changed (partial)" with what is missing. p95 above 15 s: "fail"
(revisit FCM). Screen-on and short screen-off wakes are a baseline ("no threshold in the design").

**What this does not prove:** the delay to the Lyndrix backend (the request goes to the push server); that the
ntfy app or the OEM will behave the same after an update or on another phone; that Doze was the cause of any
delay; the declared app state is your statement. Samsung's own "sleeping apps" list can stop the distributor:
if wakes never arrive, check it and say so in the notes.

**Developer variant (not for the tester):** with a cable, `adb shell dumpsys deviceidle force-idle` and a short
sender run gives numbers in minutes; the README of the push kit has the commands. It does not produce a
verdict, because the screen-off time is shorter than 30 minutes.

## G0-3 Encrypted push end to end

**Design:** RFC 8291 encrypted notifications and wakes through the ntfy relay and connector 3.x, decrypted on
the phone; an undecryptable message is dropped. Pass: the notification shows the decrypted text, the wake
triggers a fetch, garbage is dropped. Fail: wake-then-fetch for notifications and a revisit of ADR-0003.

**Setup:** as in G0-1, setup (distributor, login, register, share subscription). The **key source** shown in
"D" must be `connector` for a run that can pass: it uses the connector library's own key generation and
decryption, which is what the product uses. The other source `harness` uses this app's own RFC 8291 code
and exists to check the tool chain (button G switches it; unregister first).

**Steps**
1. Tap "1. Start a new run". Then the sender runs `encrypted` (about 15 seconds). **Look at the phone**: a
   notification with the text "Decrypted text ..." and a title "G0 test notification" must appear. Three
   other messages are garbage; they must show nothing.
2. When the sender has finished, tap "2. Record the sender's result line" and paste its last line
   (`G0-RESULT item=G0-3 ...`).
3. "3. Run the RFC 8291 example on this phone" once: the phone encrypts and decrypts the example of the RFC
   with its own crypto.
4. Optional: switch the key source (F unregister, G switch, A register, share the new subscription) and repeat
   to compare the harness code with the connector.
5. Note in the notes what you saw (was the text right, a second notification for garbage, sound).

**Pass rule, as implemented** (key source `connector`, one run, with the sender line): a notification was
shown **and** the system lists it with the decrypted text; the wake message started an HTTPS request to the
test server; every garbage message and the probe arrived (matched by the hash the sender prints), was flagged
undecryptable by the connector and was **measured** to have caused no notification and no request while it was
handled ("dropped" means that: the connector's decision plus nothing shown or fetched by the harness; the
product's own service code is not run); all valid messages arrived. **Fail:** garbage was acted on, valid messages
arrived undecryptable, or a valid message is missing and an unexplained undecryptable arrival shows it was
changed on its way (relay or distributor). **Changed (partial):** only the `harness` key source, or no sender line recorded, or
garbage never reached the app (so "dropped" is not measured), or an arrival has no measured reaction. **Not run:** something of the run is missing.
The oversize probe is reported on its own line (`probes matched`, `over-limit probes that arrived truncated`):
against the pinned test server it is accepted and arrives cut to 4096 bytes, undecryptable; that is neither a
garbage message nor a failure of the encryption, and it does not replace a missing garbage message.
The size ladder (100 to 3993 bytes of plaintext, the RFC limit with a 4096-byte body) is **reported**:
`summary.*.max_plaintext_decrypted` is the largest message that survived the relay, and the raw length and
hash prefix of every message as the distributor delivered it are in the `msg` lines; the design names the
4096-byte limit and no further threshold, so a smaller surviving size is reported, not failed ("no threshold
in the design" beyond the RFC limit). A message that decrypts proves its bytes arrived unchanged (the
authentication tag covers all of them); for garbage compare the length and hash prefix with the sender's
printout.

**What this does not prove:** the product's own push service wiring (the harness uses the connector's
receiver hook to see the raw bytes); how the notification looks on the lock screen; the encryption of the
device-bridge plugin on the Lyndrix side (the sender here is a stand-in); behaviour with another distributor.
Whether a relay forwards undecryptable messages at all is a property of ntfy and the distributor, which the
run shows.

## G0-8 Credential backup and restore

**Design:** the device credential is an Android Keystore AES-GCM key plus an own encrypted file, kept out of
backups (`dataExtractionRules` and `fullBackupContent`). After a restore on a new phone the decryption fails
and a new enrollment works; no presence key survives. Pass: decrypt fails, re-enroll works, no presence key
survives. Fail: adjust the backup rules.

**What the build contains:** the g0 manifest sets Auto Backup on (unlike the other test builds), a backup
agent that only logs, and rules that back up only the folder `g0_backup_test`, **excluding**
`g0_backup_test/credentials` (the test credential). Next to it a **canary file** (kept in the backup on
purpose: if it comes back on another install, a restore really happened) and a **control file** (encrypted
with the same keystore key, not excluded: it must be useless after a restore). Nothing of this is a real
credential.

**Standard run** (one phone, changes no phone setting, about two minutes)
1. "1. Write the test credentials", then "2. Run the standard checks".
2. Read the measurements: `rules.*` (what the rules say for cloud backup, device transfer and the older
   format), `keystore.key` (not exportable, hardware backing), `lost_key.*` (the credential file does not
   decrypt without the key, nor with a new key under the same alias), `reenroll.result`, and the presence key.
3. The app suggests **changed (partial)** when everything checked is right: the standard run **cannot** show
   what the operating system really leaves out of a backup, so it never says pass alone.

**Restore run (optional, marked with its effort):** needs a real backup and restore.
- *Effort, low (developer, with a cable, about 15 minutes):* a backup transport must be available (for
  example the local transport: `adb shell bmgr transport com.android.localtransport/.LocalTransport`; some
  phones do not offer it). Then `adb shell bmgr backupnow de.famfeser.lyndrix.g0`, `adb uninstall
  de.famfeser.lyndrix.g0`, install the APK again, `adb shell bmgr list sets` for the token and `adb shell
  bmgr restore <token> de.famfeser.lyndrix.g0`. Uninstalling also deletes the keystore keys, as on a new
  phone. After the restore do steps 3 and 4 below **before anything else**.
- *Effort, high (tester):* device transfer or a Google backup of the phone to a second phone (Smart Switch,
  or backup and restore with a Google account), with this app installed on the second phone first from the
  restore. Needs a spare phone and an hour or more; cloud restore of a sideloaded app may not happen at all
  (the phone's backup settings decide). If nothing comes back, the canary is missing and the app says the
  restore was not observed.
3. On the restored phone, **first thing**: "3. After a restore: check what came back". Do not run buttons 1 or 2.
4. "4. Show the system backup agent's log" to see what the system restored.
5. Set the result.

**Pass rule, as implemented.** **Pass** comes from the restore evidence alone (a restored install does not need the standard run, which
belongs to the old phone's report; the note says so): the canary comes from another install
(the restore really happened); the credential file is absent (excluded); the keystore key `g0_credential_key`
is absent; the presence key `g0_presence_key` is absent; the control file (encrypted with the old key) is
present and **does not decrypt**; and a new enrollment (new key, new credential) works. **Fail:** the credential
file or a key came back, the control file decrypts, or re-enrollment fails (design: adjust the backup rules).
**Changed (partial):** the standard run only. The standard run checks: backup flag on, the push item's own
preferences (`g0_push`, with the subscription keys) not in any backup section, credential excluded
in all three rule sections while the canary is kept (so the rules are not "exclude everything"), key not
exportable, a lost key breaks decryption, re-enroll works, presence key is a keystore entry. The design gives
no further threshold.

**What this does not prove:** the standard run does not prove that Android honours the rules on a real
backup or restore, that the Keystore key stays behind on a new phone (that is by design of the hardware but
only a restore shows it), or anything about vendor backup tools (Smart Switch may handle app data its own
way); it cannot prove that no copy of a credential exists in another place (logs, caches).

## G0-9 Who can publish to push topics

**Design:** the core publishes with its own token, anonymous publishing is denied, UnifiedPush delivery
still works. Pass: delivery works. Fail: accept anonymous publishing to push topics and state it (ADR-0003).
Only on a **throwaway server with authentication**, never the production server.

**Setup:** as G0-1 (distributor logged in with the **read-only** user, subscription shared). The server's
default is deny-all with the `core` token write-only on `up*`, as in the push kit.

**Steps**
1. Tap "1. Start a new run".
2. The sender runs `rights` (about 15 seconds). It publishes with the token, anonymously and with a wrong
   token, then tries to subscribe anonymously. Nothing needs doing on the phone; a notification is not shown
   (the messages are recorded).
3. Tap "2. Record the sender's result line" and paste the last line (`G0-RESULT item=G0-9 ...`).
4. Read `arrived.token`, `arrived.anon`, `arrived.wrong_token` and `sender.status.*`.
5. Optional, supervisor: switch the server to anonymous write access (README of the push kit) and repeat with
   "Start a new run": the item shows what that changes.

**Pass rule, as implemented.** **Pass:** the token publish was accepted (2xx) and arrived on the phone; the
anonymous and the wrong-token publish were answered 401 or 403 and did not arrive; the anonymous subscribe
was answered 401 or 403. **Fail:** the token publish was accepted but did not arrive (delivery does not
work: check the distributor's login first; if only the anonymous publish arrived, delivery *needs* anonymous
publishing and the report names the ADR-0003 fallback as a separate finding); anonymous or wrong-token
publishing was accepted or arrived although the server was set to deny it: "the test server's access control
is not effective: fix the server and repeat". That is a setup failure and never an ADR fallback. **Changed:**
the sender ran with `--variant anon_open` (server opened on purpose): the open state is reported, the
fallback is a decision for later. **Changed:** everything as above but the
topic can be subscribed to anonymously (the design's pass text does not mention it; measured because an
anonymous reader would see when messages arrive). **Not run:** the token publish was refused or the server
was unreachable, a denial case has an undecided status (for example 429 or no connection), or no sender line.

**What this does not prove:** the behaviour of the production server (other version, proxy, rules); that the
rules still hold after a server update; whether anonymous access would be accepted in the end (that is a
decision, not a measurement).

## G0-10 App framework version decision

**Design:** decide between staying on the Capacitor 7.x line with a risk note and moving to a patched
release (8.3.9, 8.7.0 or 9.2.0) with a trusted origin. **This item has no pass rule**: the app records the
versions of this build and a free-text decision, "decided by the supervisor"; it never suggests a result.

**Steps:** tap "1. Record the versions of this build" (Capacitor Android/Core/CLI, Android Gradle plugin,
Gradle, compile/target/min SDK, UnifiedPush connector); the supervisor reads them, takes the decision and
types it with "2. Write the decision (supervisor)" (which line, why, with which risk note). The report shows
the item as "decision item, decided by the supervisor".

**What this does not prove:** the versions are read when the app is built; the item does not assess any
vulnerability.

## Export the report

1. On the start screen tap "Export report (JSON + Markdown) and share".
2. In the share sheet choose where to send both files (mail, a messenger, a cloud folder you own). The files
   are also kept in the app's private folder.
3. The report holds the phone model, brand and device name, Android version, security patch level, build
   display string, whether a screen lock is set, the app build and commit, and per item the result, the
   measurements, your notes and a timestamp. It also holds your spoken test sentence as recognised text and
   the attestation certificates of the test key, which can be specific to the phone's batch or device. The
   assistant items add the state of the assistant components, the role state and what you declared (G0-4, G0-14); G0-5 adds the
   numbers the test page reported and the app's permission decisions. The test page's address, your previous assistant and any
   audio stay on the phone: of the page only a short hash prefix of the certificate fingerprint is exported, never the address.
   It contains no account names, no device serial number or advertising id, and **no server address**: the push
   items store only a short hash prefix of the endpoint, never the address, the topic or the keys (the
   subscription file you share with the sender is a separate file and is not part of the report). The push
   items do list the distributor app's package name and the phone's state at every message. **Send it only to
   the design team and do not post it publicly.**

## When you are done

1. Export the report (above) and check that you received both files.
2. Delete the shared copies you do not need (in the mail or messenger app, the downloads folder, the APK
   zip).
3. If you added a fingerprint (optional step O1), delete it in the phone's settings.
   **G0-4 and G0-14: press "R. RESTORE" in either item and choose your own digital assistant again** (Settings, Apps, Default
   apps, Digital assistant app); "S0. Show state" must say the app is not the selected assistant and all components are off.
   G0-5: stop the supervisor's test page; you may take the microphone permission away in the app's settings.
4. Push items: tap "F. Unregister" in G0-1, then remove the test server's user from the ntfy app, set ntfy's
   default server back, delete `g0-subscription.json` everywhere you sent it.
5. Uninstall **Lyndrix G0** (Settings > Apps). This removes the app's results (`g0_state`), the report
   copies in its private folder, the test keys `g0_presence_key` and `g0_credential_key` from the keystore
   and the G0-8 test files.
6. Switch "install unknown apps" off again for the file manager (or browser) you used.
7. Make sure flight mode is off and the screen lock and your fingerprints are as you want them.

## All G0 items of the design

| Item | What | This build |
|---|---|---|
| G0-1 | Push wake under Doze (UnifiedPush/ntfy, 30+ minutes screen off) | **in this build** (needs the test server, two nights per condition, four nights in all) |
| G0-2 | Location foreground service from a push, tap-to-share, background location | next build |
| G0-3 | Encrypted push (RFC 8291) for notifications and wakes | **in this build** (needs the test server) |
| G0-4 (a-f) | Assistant role listing with runtime-enabled components, keyguard observation | **in this build** (changes your assistant setting if you choose so; restore button) |
| G0-5 | Microphone from the remote-loaded UI (getUserMedia, AudioWorklet, audio focus) | **in this build** (needs the supervisor's test page) |
| G0-6 | Wi-Fi name permissions, activity and step APIs without Play Services | next build |
| G0-7 | Crypto with the declared dependencies, sealed reports, presence signatures | **in this build** (phone side; server direction recorded by hand) |
| G0-8 | Credential backup and restore on a new phone | **in this build** (standard run on one phone; restore run optional, needs a second phone or adb) |
| G0-9 | Who can publish to push topics (throwaway test server) | **in this build** (needs the test server) |
| G0-10 | App framework line (7.x with risk note or patched release) | **in this build** (decision item, no pass rule) |
| G0-11 | Background answer and periodic report per capability | next build |
| G0-12 | On-device speech recognition and synthesis | **in this build** |
| G0-13 | Keystore key with per-use authentication, notification prompt, attestation | **in this build** |
| G0-14 | Assist entry over the keyguard, native unlock and locked-voice screens | **in this build** (needs the assistant selected; restore button) |
