#!/usr/bin/env python3
"""Sender for the G0 push tests of the Lyndrix Android test build (items G0-1, G0-3, G0-9).

Standard library plus the ``cryptography`` package only. It encrypts messages the way RFC 8291 describes
(aes128gcm content coding), posts them to the UnifiedPush endpoint of the phone's subscription on a throwaway
ntfy server, and prints what it did. The phone's harness records what arrives; the last line printed
(``G0-RESULT ...``) is typed or pasted into the matching item so the phone knows what was sent.

    g0_push_sender.py timing    --server http://192.0.2.10:8080 --subscription g0-subscription.json --count 15
    g0_push_sender.py encrypted --server http://192.0.2.10:8080 --subscription g0-subscription.json
    g0_push_sender.py rights    --server http://192.0.2.10:8080 --subscription g0-subscription.json

--server (or the environment variable G0_BASE_URL) is required and names the test server. The endpoint of the
subscription must have exactly that scheme, host and port, otherwise nothing is sent: the subscription file comes
from the phone, and a phone still pointing at a public push service must never receive the test token.

The server token is read from the environment variable G0_PUSH_TOKEN or from a file (--token-file), never from
the command line. The endpoint comes from the subscription file or from --endpoint.
"""
import argparse
import base64
import hashlib
import email.utils
import json
import os
import secrets
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

HEADER_LENGTH = 86
RECORD_SIZE = 4096
MAX_PLAINTEXT = RECORD_SIZE - HEADER_LENGTH - 1 - 16  # 3993, RFC 8291 section 4 (one record)
SIZE_LADDER = (100, 500, 1000, 2000, 3000, MAX_PLAINTEXT)
TOKEN_ENV = "G0_PUSH_TOKEN"
SERVER_ENV = "G0_BASE_URL"
DEFAULT_PORTS = {"http": 80, "https": 443}
MAX_CLOCK_UNCERTAINTY_MS = 500


# --- RFC 8291 ---------------------------------------------------------------------------------------------

def b64u_decode(text):
    text = text.strip()
    return base64.urlsafe_b64decode(text + "=" * (-len(text) % 4))


def b64u_encode(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def _point(public_key):
    return public_key.public_bytes(serialization.Encoding.X962, serialization.PublicFormat.UncompressedPoint)


def _hkdf(length, salt, info, ikm):
    return HKDF(algorithm=hashes.SHA256(), length=length, salt=salt, info=info).derive(ikm)


def encrypt(plaintext, ua_public, auth, as_private=None, salt=None, record_size=RECORD_SIZE):
    """RFC 8291 section 3/4: returns the complete request body (header and one ciphertext record).

    ``record_size`` above 4096 is only for the oversize probe: the single record is then longer than the
    4096 bytes the design allows.
    """
    if len(auth) != 16:
        raise ValueError("auth secret must be 16 bytes")
    if as_private is None:
        as_private = ec.generate_private_key(ec.SECP256R1())
    if salt is None:
        salt = secrets.token_bytes(16)
    if record_size == RECORD_SIZE and len(plaintext) > MAX_PLAINTEXT:
        raise ValueError("plaintext longer than %d bytes does not fit one record" % MAX_PLAINTEXT)
    as_public = _point(as_private.public_key())
    ua_key = ec.EllipticCurvePublicKey.from_encoded_point(ec.SECP256R1(), ua_public)
    shared = as_private.exchange(ec.ECDH(), ua_key)
    ikm = _hkdf(32, auth, b"WebPush: info\x00" + ua_public + as_public, shared)
    cek = _hkdf(16, salt, b"Content-Encoding: aes128gcm\x00", ikm)
    nonce = _hkdf(12, salt, b"Content-Encoding: nonce\x00", ikm)
    ciphertext = AESGCM(cek).encrypt(nonce, plaintext + b"\x02", None)
    header = salt + record_size.to_bytes(4, "big") + bytes([len(as_public)]) + as_public
    return header + ciphertext


def decrypt(body, ua_private, ua_public, auth):
    """Counterpart of ``encrypt`` (used by the unit tests and as a self-check of the generated messages)."""
    salt = body[:16]
    id_len = body[20]
    as_public = body[21:21 + id_len]
    ciphertext = body[21 + id_len:]
    as_key = ec.EllipticCurvePublicKey.from_encoded_point(ec.SECP256R1(), as_public)
    shared = ua_private.exchange(ec.ECDH(), as_key)
    ikm = _hkdf(32, auth, b"WebPush: info\x00" + ua_public + as_public, shared)
    cek = _hkdf(16, salt, b"Content-Encoding: aes128gcm\x00", ikm)
    nonce = _hkdf(12, salt, b"Content-Encoding: nonce\x00", ikm)
    padded = AESGCM(cek).decrypt(nonce, ciphertext, None).rstrip(b"\x00")
    if not padded.endswith(b"\x02"):
        raise ValueError("missing final record delimiter")
    return padded[:-1]


# --- message format shared with the phone (see PushPayload.java) ---------------------------------------------

def now_ms():
    return int(time.time() * 1000)


def payload(kind, run, seq, total, priority, label, text, sent_at_ms=None):
    """``G0|1|kind|run|seq|total|sent_at_ms|priority|label|text``; the sender's clock is stamped last."""
    stamp = now_ms() if sent_at_ms is None else sent_at_ms
    return ("G0|1|%s|%s|%d|%d|%d|%s|%s|%s" % (kind, run, seq, total, stamp, priority, label, text)).encode("utf-8")


def sized_payload(run, seq, total, priority, plain_length):
    """A ``size`` message whose plaintext is exactly ``plain_length`` bytes."""
    probe = payload("size", run, seq, total, priority, str(plain_length), "")
    if len(probe) > plain_length:
        raise ValueError("size too small for the message header")
    return payload("size", run, seq, total, priority, str(plain_length), "x" * (plain_length - len(probe)))


# --- subscription and publishing ----------------------------------------------------------------------------

def origin_of(url):
    """(scheme, host, port) of a URL, with the default port filled in and the host in lower case."""
    parsed = urllib.parse.urlsplit(url)
    if parsed.scheme not in ("http", "https") or not parsed.hostname:
        raise ValueError("%r is not an http or https URL" % (url,))
    try:
        port = parsed.port or DEFAULT_PORTS[parsed.scheme]
    except ValueError:
        raise ValueError("the URL has an invalid port")
    return parsed.scheme, parsed.hostname.lower(), port


class Subscription:
    def __init__(self, endpoint, p256dh, auth):
        parsed = urllib.parse.urlsplit(endpoint)
        if parsed.scheme not in ("http", "https") or not parsed.netloc:
            raise ValueError("the endpoint must be an http or https URL")
        self.endpoint = endpoint
        self.ua_public = b64u_decode(p256dh)
        self.auth = b64u_decode(auth)
        if len(self.ua_public) != 65 or self.ua_public[0] != 4:
            raise ValueError("p256dh must be an uncompressed P-256 point (65 bytes)")
        if len(self.auth) != 16:
            raise ValueError("auth must be 16 bytes")
        self.origin = "%s://%s" % (parsed.scheme, parsed.netloc)
        self.topic = parsed.path.strip("/").split("/")[-1]

    def require_server(self, server):
        """Refuses an endpoint that is not on the named test server (so the token never goes elsewhere)."""
        want = origin_of(server)
        have = origin_of(self.endpoint)
        if want != have:
            raise ValueError("the subscription's endpoint is on %s://%s:%d, not on the test server %s://%s:%d; "
                             "nothing was sent (check the default server of the distributor app on the phone)"
                             % (have + want))

    def describe(self):
        return "%s topic %s... (%d characters)" % (self.origin, self.topic[:3], len(self.topic))


def load_subscription(args):
    data = {}
    if args.subscription:
        with open(args.subscription, "r", encoding="utf-8") as handle:
            data = json.load(handle)
    endpoint = args.endpoint or data.get("endpoint")
    if args.auth or args.p256dh:
        sys.stderr.write("warning: --auth/--p256dh put the secret into the shell history; use --subscription FILE\n")
    p256dh = args.p256dh or data.get("p256dh")
    auth = args.auth or data.get("auth")
    if not (endpoint and p256dh and auth):
        raise SystemExit("need --subscription FILE (from the harness) or --endpoint, --p256dh and --auth")
    server = args.server or os.environ.get(SERVER_ENV, "").strip()
    if not server:
        raise SystemExit("--server (or %s) is required: the address of the throwaway test server" % SERVER_ENV)
    try:
        sub = Subscription(endpoint, p256dh, auth)
        sub.require_server(server)
    except ValueError as err:
        raise SystemExit(str(err))
    return sub


def load_token(args):
    if args.token_file:
        with open(args.token_file, "r", encoding="utf-8") as handle:
            return handle.read().strip()
    return os.environ.get(TOKEN_ENV, "").strip()


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    """A redirect would carry the token to another place; report it as the status it is instead."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


_OPENER = urllib.request.build_opener(_NoRedirect)


def http(method, url, body=None, headers=None, timeout=20):
    """Returns (status, error text); status 0 means the server could not be reached."""
    request = urllib.request.Request(url, data=body, method=method, headers=headers or {})
    try:
        with _OPENER.open(request, timeout=timeout) as response:
            response.read(1024)
            return response.status, ""
    except urllib.error.HTTPError as err:
        return err.code, ""
    except (urllib.error.URLError, OSError) as err:
        return 0, type(err).__name__


def fetch_date(url):
    """One GET; returns (device clock before, device clock after, server time from the Date header in ms)."""
    request = urllib.request.Request(url, method="GET")
    before = now_ms()
    try:
        with _OPENER.open(request, timeout=10) as response:
            response.read(512)
            header = response.headers.get("Date")
    except urllib.error.HTTPError as err:
        header = err.headers.get("Date")
    except (urllib.error.URLError, OSError):
        return None
    after = now_ms()
    if not header:
        return None
    parsed = email.utils.parsedate_to_datetime(header)
    return before, after, int(parsed.timestamp()) * 1000


def estimate_offset(samples):
    """Device clock minus server clock from Date headers (whole seconds), pinned to the moment the server's second
    changes. Same arithmetic as ClockOffset.java on the phone. Returns (offset_ms, uncertainty_ms) or None."""
    for i in range(1, len(samples)):
        a, b = samples[i - 1], samples[i]
        if b[2] > a[2]:
            if b[2] - a[2] != 1000:
                return None
            mid_a, mid_b = (a[0] + a[1]) // 2, (b[0] + b[1]) // 2
            uncertainty = (mid_b - mid_a) // 2 + max(a[1] - a[0], b[1] - b[0]) // 2
            if uncertainty > MAX_CLOCK_UNCERTAINTY_MS:
                return None
            return (mid_a + mid_b) // 2 - b[2], uncertainty
    return None


def measure_clock(sub, max_requests=40, spacing=0.08):
    """Sender clock minus test-server clock in ms, or None when it cannot be measured."""
    url = sub.origin + "/v1/health"
    samples = []
    for _ in range(max_requests):
        sample = fetch_date(url)
        if sample is None:
            return None
        samples.append(sample)
        estimate = estimate_offset(samples)
        if estimate is not None:
            say("  (clock offset uncertainty up to %d ms)" % estimate[1])
            return estimate[0]
        time.sleep(spacing)
    return None


def publish(sub, body, token="", priority="normal"):
    headers = {
        "Content-Encoding": "aes128gcm",
        "Content-Type": "application/octet-stream",
        "TTL": "3600",
        "Urgency": "high" if priority == "high" else "normal",
    }
    if priority == "high":
        headers["Priority"] = "high"
    if token:
        headers["Authorization"] = "Bearer " + token
    return http("POST", sub.endpoint, body, headers)


def body_hash(body):
    """First 16 hex digits of the SHA-256 of the delivered bytes: the phone records the same prefix."""
    return hashlib.sha256(body).hexdigest()[:16]


def say(text):
    print(text, flush=True)


def new_run_id():
    return secrets.token_hex(3)


# --- G0-1 -------------------------------------------------------------------------------------------------

def command_timing(args):
    sub, token = load_subscription(args), load_token(args)
    run = args.run or new_run_id()
    say("G0-1 timing run %s to %s; %d messages, one every %d s, first after %d s, priority %s, %s"
        % (run, sub.describe(), args.count, args.interval, args.start_delay, args.priority,
           "with token" if token else "without token (anonymous)"))
    say("Start the night on the phone first (button 1), then lock it and leave it alone.")
    clock_start = measure_clock(sub)
    say("  clock sender minus server at the start: %s" % ("unknown" if clock_start is None else "%d ms" % clock_start))
    time.sleep(args.start_delay)
    accepted = 0
    first = last = 0
    for seq in range(1, args.count + 1):
        # Stamp right before the request; the message is tiny, so encrypting takes about a millisecond.
        sent = now_ms()
        body = encrypt(payload("timing", run, seq, args.count, args.priority, "wake", "", sent_at_ms=sent),
                       sub.ua_public, sub.auth)
        status, error = publish(sub, body, token, args.priority)
        accepted += 1 if 200 <= status < 300 else 0
        first = first or sent
        last = sent
        say("  #%d/%d sent_at_ms=%d http=%d%s" % (seq, args.count, sent, status, " " + error if error else ""))
        if seq < args.count:
            time.sleep(args.interval)
    clock_end = measure_clock(sub)
    say("  clock sender minus server at the end: %s" % ("unknown" if clock_end is None else "%d ms" % clock_end))
    say("Close the night on the phone in the morning (button 4), then record this line (button 5):")
    fields = ["item=G0-1", "run=%s" % run, "sent=%d" % args.count, "accepted=%d" % accepted, "first=%d" % first,
              "last=%d" % last]
    if clock_start is not None:
        fields.append("clock_start=%d" % clock_start)
    if clock_end is not None:
        fields.append("clock_end=%d" % clock_end)
    say("G0-RESULT " + " ".join(fields))
    return 0


# --- G0-3 -------------------------------------------------------------------------------------------------

def command_encrypted(args):
    sub, token = load_subscription(args), load_token(args)
    run = args.run or new_run_id()
    valid_total = 2 + len(SIZE_LADDER)
    say("G0-3 encrypted run %s to %s, %s" % (run, sub.describe(), "with token" if token else "without token (anonymous)"))
    counts = {"valid": 0, "garbage": 0, "probe": 0}
    hashes = {"garbage": [], "probe": []}

    def send(label, body, kind):
        status, error = publish(sub, body, token)
        ok = 200 <= status < 300
        digest = body_hash(body)
        if ok:
            counts[kind] += 1
            if kind in hashes:
                hashes[kind].append(digest)
        say("  %-34s %5d bytes  sha256 %s  http=%d%s" % (label, len(body), digest, status, " " + error if error else ""))
        time.sleep(args.pause)

    seq = 0
    seq += 1
    send("notification", encrypt(payload("notification", run, seq, valid_total, "normal", "G0 test notification",
                                         "Decrypted text %s" % run), sub.ua_public, sub.auth), "valid")
    seq += 1
    send("wake", encrypt(payload("wake", run, seq, valid_total, "normal", "wake", ""), sub.ua_public, sub.auth), "valid")
    for length in SIZE_LADDER:
        seq += 1
        send("size %d bytes plaintext" % length,
             encrypt(sized_payload(run, seq, valid_total, "normal", length), sub.ua_public, sub.auth), "valid")

    # Garbage: none of these may produce a notification or a fetch on the phone.
    send("garbage: random bytes", secrets.token_bytes(300), "garbage")
    good = encrypt(payload("notification", run, 90, valid_total, "normal", "TAMPERED", "must not be shown"),
                   sub.ua_public, sub.auth)
    flipped = bytearray(good)
    flipped[-3] ^= 0x01
    send("garbage: one byte flipped", bytes(flipped), "garbage")
    other = ec.generate_private_key(ec.SECP256R1())
    send("garbage: encrypted for another key",
         encrypt(payload("notification", run, 91, valid_total, "normal", "WRONGKEY", "must not be shown"),
                 _point(other.public_key()), secrets.token_bytes(16)), "garbage")

    # Probe: a record longer than the 4096 bytes of the design. The pinned server accepts it (HTTP 200) and delivers
    # it cut to 4096 bytes (measured); another relay might refuse it. Either way nothing must be acted on, and not
    # arriving is not an error.
    big = payload("notification", run, 92, valid_total, "normal", "OVERSIZE", "x" * (MAX_PLAINTEXT + 200))
    send("probe: 4200 bytes plaintext", encrypt(big, sub.ua_public, sub.auth, record_size=8192), "probe")

    say("G0-RESULT item=G0-3 run=%s valid=%d garbage=%d probe=%d garbage_sha=%s probe_sha=%s"
        % (run, counts["valid"], counts["garbage"], counts["probe"], ",".join(hashes["garbage"]) or "-",
           ",".join(hashes["probe"]) or "-"))
    return 0


# --- G0-9 -------------------------------------------------------------------------------------------------

def command_rights(args):
    sub, token = load_subscription(args), load_token(args)
    run = args.run or new_run_id()
    if not token:
        raise SystemExit("G0-9 needs the server token (environment variable %s or --token-file)" % TOKEN_ENV)
    say("G0-9 publish rights run %s against %s" % (run, sub.describe()))
    wrong = "tk_" + "".join(secrets.choice("abcdefghijklmnopqrstuvwxyz0123456789") for _ in range(29))
    results = {}
    cases = (("token", token), ("anon", ""), ("wrong", wrong))
    for seq, (case, credential) in enumerate(cases, start=1):
        body = encrypt(payload("rights", run, seq, len(cases), "normal", case, "publish as " + case),
                       sub.ua_public, sub.auth)
        status, error = publish(sub, body, credential)
        results[case] = status
        say("  publish %-6s http=%d%s" % (case, status, " " + error if error else ""))
        time.sleep(args.pause)
    status, error = http("GET", "%s/%s/json?poll=1" % (sub.origin, urllib.parse.quote(sub.topic, safe="")))
    results["anon_subscribe"] = status
    say("  anonymous subscribe  http=%d%s" % (status, " " + error if error else ""))
    variant = " variant=%s" % args.variant if args.variant else ""
    say("G0-RESULT item=G0-9 run=%s token=%d anon=%d wrong=%d anon_subscribe=%d%s"
        % (run, results["token"], results["anon"], results["wrong"], results["anon_subscribe"], variant))
    return 0


# --- command line -----------------------------------------------------------------------------------------

def build_parser():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)

    def common(p):
        p.add_argument("--server", help="the throwaway test server, for example http://192.0.2.10:8080 (or set "
                       + SERVER_ENV + "); the subscription's endpoint must be on it")
        p.add_argument("--subscription", help="g0-subscription.json shared from the harness (recommended)")
        p.add_argument("--endpoint", help="UnifiedPush endpoint URL (overrides the file)")
        p.add_argument("--p256dh", help="receiver public key, base64url (overrides the file)")
        p.add_argument("--auth", help="auth secret, base64url (overrides the file; it is a secret, so it is better "
                       "taken from the file than typed into a shell history)")
        p.add_argument("--token-file", help="file holding the server token (default: environment %s)" % TOKEN_ENV)
        p.add_argument("--run", help="run id (default: random)")

    t = sub.add_parser("timing", help="G0-1: timed wake messages")
    common(t)
    t.add_argument("--count", type=int, default=15, help="messages in this run (default 15; two nights make 30)")
    t.add_argument("--interval", type=int, default=2400, help="seconds between messages (default 2400)")
    t.add_argument("--start-delay", type=int, default=1800, help="seconds before the first message (default 1800)")
    t.add_argument("--priority", choices=("normal", "high"), default="high")
    t.set_defaults(func=command_timing)

    e = sub.add_parser("encrypted", help="G0-3: notification, wake, size ladder and garbage")
    common(e)
    e.add_argument("--pause", type=float, default=1.0, help="seconds between messages")
    e.set_defaults(func=command_encrypted)

    r = sub.add_parser("rights", help="G0-9: token, anonymous and wrong-token publishing, anonymous subscribe")
    common(r)
    r.add_argument("--pause", type=float, default=1.0, help="seconds between cases")
    r.add_argument("--variant", choices=("anon_open",), help="say that the supervisor opened the server to anonymous "
                   "publishing on purpose; the phone then reports that state instead of a broken access control")
    r.set_defaults(func=command_rights)
    return parser


def main(argv=None):
    args = build_parser().parse_args(argv)
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main())
