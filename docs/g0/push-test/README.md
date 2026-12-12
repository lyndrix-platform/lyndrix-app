# G0 push test kit

A throwaway ntfy server and a sender tool for the push items of the G0 device tests:
G0-1 (wake under Doze), G0-3 (encrypted push end to end) and G0-9 (who can publish). The phone runs the
Lyndrix G0 app; this kit runs on a development host. **Never use it for production**: the server is
started for the test and thrown away afterwards.

| File | What it is |
|---|---|
| `docker-compose.yml`, `.env.example`, `g0-init.sh` | Throwaway ntfy server, one port on one address, access control on |
| `g0_push_sender.py` | Sender: `timing` (G0-1), `encrypted` (G0-3), `rights` (G0-9); prints what it did |
| `test_g0_push_sender.py` | Unit tests of the sender (RFC 8291 known answers); `python -m unittest` |

## What you need

- A host with Docker and Compose, reachable from the phone (same Wi-Fi or VPN).
- On the sender's machine: Python 3.9 or newer and `pip install cryptography`. Nothing else.
- On the phone: the **Lyndrix G0** app and a UnifiedPush distributor. The tests were designed around the
  **ntfy** Android app (F-Droid or Google Play), because the design names ntfy. See the checklist.

Addresses in this document use the documentation range `192.0.2.x`; use your own.

## 1. Start the server (supervisor)

```sh
cd docs/g0/push-test
cp .env.example .env
# edit .env: G0_BIND_ADDRESS = an address of this host the phone can reach, for example 192.0.2.10
#            G0_BASE_URL     = http://192.0.2.10:8080  (address and port above)
docker compose up -d
```

Compose refuses empty values; the init script refuses `CHANGE_ME` and `0.0.0.0` and stops. It publishes **one** port
(`G0_PORT`, default 8080) on **one** address (`G0_BIND_ADDRESS`), plain HTTP. The g0 build of the
app allows plain HTTP for this purpose only (the checklist says so too).

On the first start the server creates, with random values, two users and one token:

| Credential | Rights on topics `up*` | Used by |
|---|---|---|
| user `phone` + password | read only | the distributor app on the phone |
| token of user `core` | write only | the sender (this plays the Lyndrix core) |

Default access is `deny-all`: anyone else can neither publish nor subscribe. Read the credentials once:

```sh
docker compose exec ntfy cat /var/lib/ntfy/g0-credentials.txt
```

Hand the `phone` password to the person holding the phone (not by chat history that outlives the test).
Keep the token for the sender.

Measured against the pinned server version on a loopback run (not a statement about other versions):

- The **first start takes a few seconds longer**: the user commands need the auth database, which only a running
  server creates, so the init script starts the server once in the background until the database exists, stops it and
  then creates the users. Later starts skip this.
- **A body over 4096 bytes is accepted with HTTP 200 and delivered truncated to 4096 bytes.** The sender's
  4356-byte oversize probe arrived as 4096 bytes with a different hash and could not be decrypted. The server does
  not refuse an oversized message, so whoever sends must enforce the limit. The G0 app reports such a probe exactly
  so ("over-limit probe arrived truncated, accepted not refused"); it is neither a garbage message nor a failure of
  the encryption.

## 2. Set up the phone (tester)

1. Install the ntfy app and open it. **Before registering anything:** Settings, General, **Default server**:
   enter the `G0_BASE_URL` above. Then Settings, General, **Manage users**: add the user `phone` and its password
   for that server. The G0 app registers with whatever the default server is at that moment; a registration made
   earlier points at the public service and has to be undone ("F. Unregister") and redone.
2. Settings, Advanced, **Enable UnifiedPush** must be on (it is on by default). Allow notifications for ntfy.
3. Open an item (G0-1, G0-3 or G0-9) in the G0 app, tap "A. Register with the UnifiedPush distributor",
   then "D. Check ..." until it says it is registered. Tap "C. Share the subscription as a file" and send
   `g0-subscription.json` to the sender's machine. It holds the endpoint and the receiver keys of a
   throwaway subscription; the private key never leaves the phone.

## 3. Run the sender

The token goes into an environment variable (or a file), never onto the command line:

```sh
export G0_PUSH_TOKEN='tk_...'           # from g0-credentials.txt (core_token)
python3 g0_push_sender.py encrypted --server http://192.0.2.10:8080 --subscription g0-subscription.json
```

`--server` is required (or the environment variable `G0_BASE_URL`): the sender refuses an endpoint whose scheme,
host or port differ from it and sends nothing, so a subscription that still points at a public push service never
receives the test token. The endpoint and keys come from the file; prefer the file. `--endpoint`, `--p256dh` and
`--auth` exist for the values the "B" button shows, but the auth secret then lands in the shell history. The last line printed starts with `G0-RESULT`: paste it into the item on the phone (button
"Record the sender's result line"). The phone cannot know what was sent; a message that never arrives
leaves no trace there.

| Command | Item | What it does |
|---|---|---|
| `encrypted` | G0-3 | notification, wake, six sizes up to the RFC limit (3993 bytes of plaintext), three kinds of garbage, one oversize probe |
| `timing --count 15 --interval 2400 --start-delay 1800` | G0-1 | wake messages numbered 1..N and stamped with the sender's clock, one every `--interval` seconds after `--start-delay` seconds; `--priority normal|high`; measures its own clock against the server's `Date` header before the first and after the last message; the last line carries run id, number sent and accepted, first and last sent-at and both clock offsets |
| `rights` | G0-9 | publish with the token, anonymously, with a wrong token; then subscribe anonymously; prints every HTTP status; `--variant anon_open` says the server was opened on purpose |

Run `timing` for four nights (two per condition); the checklist has the plan. Before a run, compare the clocks:
the harness shows the phone's time (button "Show this phone's clock"); sender and phone should agree within
about a second (NTP on both).

### G0-9 variants the supervisor can switch on the server

Default (access control on) is the setup ADR-0003 wants. ntfy's documentation for UnifiedPush describes
anonymous write access on `up*`. To see what that changes, run `rights` once more after:

```sh
docker compose exec ntfy ntfy access '*' 'up*' write-only      # anyone may publish; run the sender with --variant anon_open
docker compose exec ntfy ntfy access --reset '*'               # back to deny-all
```

With `--variant anon_open` the harness reports the open state as "changed" (the state ADR-0003 accepts as a
fallback and that has to be stated if chosen). **Without** the variant flag, anonymous publishing that gets
through is reported as a failure of the test setup ("the test server's access control is not effective"), never as
the ADR fallback: that fallback applies only when delivery works *only* with anonymous publishing, which the item
reports separately. Repeat with `read-only` for `'*'` to see "anonymous subscribe allowed" (result "changed").

### Developer variant for G0-1 (adb)

A tester cannot force Doze; a developer with a cable can, for a quick look. Connect the phone, then:

```sh
adb shell dumpsys battery unplug
adb shell dumpsys deviceidle enable deep
# lock the screen, then:
adb shell dumpsys deviceidle force-idle
python3 g0_push_sender.py timing --server http://192.0.2.10:8080 --subscription g0-subscription.json --count 5 --interval 20 --start-delay 5
# afterwards, always:
adb shell dumpsys deviceidle unforce
adb shell dumpsys battery reset
```

The messages are recorded with the phone's real state (`idle` true), but the harness only judges wakes after a
screen-off of at least 30 minutes, so this variant gives numbers, not a verdict.

## 4. Tear down

```sh
docker compose down -v        # stops the server and deletes users, token and cached messages
```

Then, on the phone: unregister in the G0 app ("F. Unregister"), remove the test user from the ntfy app, and
set the ntfy default server back. The subscription file and `.env` can be deleted; they hold nothing that
works any more once the volume is gone.

## Notes on safety

- The credentials are random, created at the first start, and live only in the data volume.
- `.env` holds no secret (an address and a port) and is not committed; `.env.example` holds `CHANGE_ME`.
- The sender never prints the token or the auth secret; it prints the server origin and the length of the topic.
- The sender does not follow redirects (a redirect would carry the token elsewhere).

## What was checked against primary sources (2026-12-12)

Public documentation, public source code and registry pages only. Nothing about this project was sent anywhere.

| Claim | Source | Result |
|---|---|---|
| The image tag `binwiederhier/ntfy:v2.38.4` exists | Docker Hub tag API of the image; GitHub release page `v2.38.4` of the project | exists; published 2026-12-08; index digest `sha256:921f9adc...c15559` is pinned in `docker-compose.yml` |
| Connector 3.3.6 is the latest 3.x and still offers the receiver hook | Maven Central metadata of `org.unifiedpush.android:connector`; the 3.3.6 sources: `MessagingReceiver` (marked deprecated in its KDoc in favour of `PushService`) has `open fun getKeyManager(context)` and abstract `onMessage`, `onNewEndpoint`, `onRegistrationFailed`, `onUnregistered` | yes; 3.3.6 is the newest release listed. The deprecation means the hook may go in a later major version; the CI build compiles against it |
| The ntfy app has "Default server", "Manage users" (both under Settings, General) and "Enable UnifiedPush" (Settings, Advanced) | the app's public string and preference resources (`strings.xml`, `main_preferences.xml`, main branch) | yes. The labels on a released build may differ slightly |
| A UnifiedPush registration uses the **default server** at the moment of registering, creates a topic `up` + random id, and hands out `<server>/<topic>?up=1`; it is refused when "Enable UnifiedPush" is off; the switch is on by default | the app's public source of its UnifiedPush broadcast receiver and settings repository (main branch) | yes. This is why the default server has to be set before registering |
| Play and F-Droid builds differ in Firebase only; the Firebase path is used only for the main public host, never for a self-hosted server, and the F-Droid build always uses instant delivery | ntfy documentation, "From your phone" (instant delivery, Firebase) | yes. For the self-hosted test server both builds behave alike; on the Play build "instant delivery" is a per-subscription option that the UnifiedPush subscriptions always have on (source above) |
| A user configured for a server is used for that server's subscriptions; a wrong login shows as "Not authorized (401/403)" | ntfy documentation, "From your phone" (custom headers note, troubleshooting list) | yes |

Not verified (no phone available): the exact wording and layout of the settings screens of the installed release,
whether the app shows the persistent "instant delivery" notification on the reference phone, and that the Play
build offers the same "Enable UnifiedPush" switch. The checklist marks these "unverified: the supervisor checks
this on a real phone".
