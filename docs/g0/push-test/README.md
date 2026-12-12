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

The compose file refuses to start while a value is still `CHANGE_ME`. It publishes **one** port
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

## 2. Set up the phone (tester)

1. Install the ntfy app. Open it, then Settings: set the **default server** to the `G0_BASE_URL` above and
   add the user `phone` with its password for that server (Manage users). Without this login the distributor
   cannot read the push topic and nothing arrives.
2. In the ntfy app switch on UnifiedPush if it offers a switch (Settings, UnifiedPush) and allow notifications.
3. Open an item (G0-1, G0-3 or G0-9) in the G0 app, tap "A. Register with the UnifiedPush distributor",
   then "D. Check ..." until it says it is registered. Tap "C. Share the subscription as a file" and send
   `g0-subscription.json` to the sender's machine. It holds the endpoint and the receiver keys of a
   throwaway subscription; the private key never leaves the phone.

## 3. Run the sender

The token goes into an environment variable (or a file), never onto the command line:

```sh
export G0_PUSH_TOKEN='tk_...'           # from g0-credentials.txt (core_token)
python3 g0_push_sender.py encrypted --subscription g0-subscription.json
```

The endpoint comes from the file; `--endpoint`, `--p256dh` and `--auth` override it (with the values the "B"
button shows). The last line printed starts with `G0-RESULT`: paste it into the item on the phone (button
"Record the sender's result line"). The phone cannot know what was sent; a message that never arrives
leaves no trace there.

| Command | Item | What it does |
|---|---|---|
| `encrypted` | G0-3 | notification, wake, six sizes up to the RFC limit (3993 bytes of plaintext), three kinds of garbage, one oversize probe |
| `timing --count 15 --interval 2400 --start-delay 1800` | G0-1 | wake messages stamped with the sender's clock, one every `--interval` seconds after `--start-delay` seconds; `--priority normal|high` |
| `rights` | G0-9 | publish with the token, anonymously, with a wrong token; then subscribe anonymously; prints every HTTP status |

Run `timing` twice (two nights) per condition; the checklist has the plan. Before a run, compare the clocks:
the harness shows the phone's time (button "Show this phone's clock"); sender and phone should agree within
about a second (NTP on both).

### G0-9 variants the supervisor can switch on the server

Default (access control on) is the setup ADR-0003 wants. ntfy's documentation for UnifiedPush describes
anonymous write access on `up*`. To see what that changes, run `rights` once more after:

```sh
docker compose exec ntfy ntfy access '*' 'up*' write-only      # anyone may publish
docker compose exec ntfy ntfy access --reset '*'               # back to deny-all
```

The harness then reports that anonymous publishing is accepted (result "fail", with the design's fallback
"accept anonymous publishing and state it"). Repeat with `read-only` for `'*'` to see "anonymous subscribe
allowed" (result "changed").

### Developer variant for G0-1 (adb)

A tester cannot force Doze; a developer with a cable can, for a quick look. Connect the phone, then:

```sh
adb shell dumpsys battery unplug
adb shell dumpsys deviceidle enable deep
# lock the screen, then:
adb shell dumpsys deviceidle force-idle
python3 g0_push_sender.py timing --subscription g0-subscription.json --count 5 --interval 20 --start-delay 5
# afterwards, always:
adb shell dumpsys deviceidle unforce
adb shell dumpsys battery reset
```

The messages are recorded with the phone's real state (`idle` true), but the harness only judges runs that
started with "Start the idle phase" at least 30 minutes earlier, so this variant gives numbers, not a verdict.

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
