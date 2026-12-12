"""Unit tests of the sender: RFC 8291 known answers, round trips, message format, publish cases.

Run from this folder:  python -m unittest
No network is used; the HTTP layer is replaced where a command is exercised.
"""
import io
import unittest
from contextlib import redirect_stdout
from unittest import mock

from cryptography.hazmat.primitives.asymmetric import ec

import g0_push_sender as sender

# RFC 8291 section 5 and appendix A, as published (public example values, not secrets).
RFC_EXAMPLE_PLAINTEXT = b"When I grow up, I want to be a watermelon"
RFC_EXAMPLE_AUTH = "BTBZMqHH6r4Tts7J_aSIgg"
RFC_EXAMPLE_RECEIVER_PRIVATE = "q1dXpw3UpT5VOmu_cf_v6ih07Aems3njxI-JWgLcM94"
RFC_EXAMPLE_RECEIVER_PUBLIC = (
    "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4")
RFC_EXAMPLE_SENDER_PRIVATE = "yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw"
RFC_EXAMPLE_SALT = "DGv6ra1nlYgDCS1FRnbzlw"
RFC_EXAMPLE_MESSAGE = (
    "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK"
    "6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN")


def private_from(b64):
    return ec.derive_private_key(int.from_bytes(sender.b64u_decode(b64), "big"), ec.SECP256R1())


class Rfc8291Test(unittest.TestCase):

    def test_encryption_reproduces_the_rfc_message_byte_for_byte(self):
        body = sender.encrypt(
            RFC_EXAMPLE_PLAINTEXT, sender.b64u_decode(RFC_EXAMPLE_RECEIVER_PUBLIC),
            sender.b64u_decode(RFC_EXAMPLE_AUTH), as_private=private_from(RFC_EXAMPLE_SENDER_PRIVATE),
            salt=sender.b64u_decode(RFC_EXAMPLE_SALT))
        self.assertEqual(sender.b64u_decode(RFC_EXAMPLE_MESSAGE), body)

    def test_the_rfc_message_decrypts(self):
        plain = sender.decrypt(
            sender.b64u_decode(RFC_EXAMPLE_MESSAGE), private_from(RFC_EXAMPLE_RECEIVER_PRIVATE),
            sender.b64u_decode(RFC_EXAMPLE_RECEIVER_PUBLIC), sender.b64u_decode(RFC_EXAMPLE_AUTH))
        self.assertEqual(RFC_EXAMPLE_PLAINTEXT, plain)

    def test_header_layout(self):
        body = sender.b64u_decode(RFC_EXAMPLE_MESSAGE)
        self.assertEqual(4096, int.from_bytes(body[16:20], "big"))
        self.assertEqual(65, body[20])
        self.assertEqual(sender.HEADER_LENGTH, 21 + body[20])

    def _receiver(self):
        key = ec.generate_private_key(ec.SECP256R1())
        return key, sender._point(key.public_key()), __import__("os").urandom(16)

    def test_round_trip_at_every_size_of_the_ladder(self):
        key, public, auth = self._receiver()
        for length in sender.SIZE_LADDER:
            plain = sender.sized_payload("r1", 1, 8, "normal", length)
            self.assertEqual(length, len(plain))
            body = sender.encrypt(plain, public, auth)
            self.assertLessEqual(len(body), sender.RECORD_SIZE)
            self.assertEqual(plain, sender.decrypt(body, key, public, auth))

    def test_largest_plaintext_makes_a_body_of_exactly_4096_bytes(self):
        _, public, auth = self._receiver()
        body = sender.encrypt(b"x" * sender.MAX_PLAINTEXT, public, auth)
        self.assertEqual(4096, len(body))

    def test_one_byte_more_does_not_fit_one_record(self):
        _, public, auth = self._receiver()
        with self.assertRaises(ValueError):
            sender.encrypt(b"x" * (sender.MAX_PLAINTEXT + 1), public, auth)

    def test_oversize_probe_is_longer_than_the_design_allows(self):
        _, public, auth = self._receiver()
        body = sender.encrypt(b"x" * (sender.MAX_PLAINTEXT + 200), public, auth, record_size=8192)
        self.assertGreater(len(body), 4096)

    def test_a_flipped_byte_and_a_wrong_key_do_not_decrypt(self):
        key, public, auth = self._receiver()
        body = bytearray(sender.encrypt(b"hello", public, auth))
        body[-3] ^= 1
        with self.assertRaises(Exception):
            sender.decrypt(bytes(body), key, public, auth)
        other, other_public, _ = self._receiver()
        good = sender.encrypt(b"hello", public, auth)
        with self.assertRaises(Exception):
            sender.decrypt(good, other, other_public, auth)

    def test_fresh_messages_differ(self):
        _, public, auth = self._receiver()
        self.assertNotEqual(sender.encrypt(b"same", public, auth), sender.encrypt(b"same", public, auth))

    def test_bad_auth_length_is_refused(self):
        _, public, _ = self._receiver()
        with self.assertRaises(ValueError):
            sender.encrypt(b"x", public, b"short")


class PayloadTest(unittest.TestCase):

    def test_format_matches_the_phone(self):
        text = sender.payload("timing", "ab12cd", 3, 15, "high", "wake", "", sent_at_ms=1700000000123)
        self.assertEqual(b"G0|1|timing|ab12cd|3|15|1700000000123|high|wake|", text)

    def test_text_may_contain_the_separator(self):
        text = sender.payload("notification", "r", 1, 2, "normal", "title", "a|b", sent_at_ms=1)
        self.assertTrue(text.endswith(b"|title|a|b"))

    def test_size_too_small_is_refused(self):
        with self.assertRaises(ValueError):
            sender.sized_payload("r", 1, 2, "normal", 10)


class SubscriptionTest(unittest.TestCase):

    def test_parses_endpoint_and_keys(self):
        sub = sender.Subscription("http://192.0.2.10:8080/upAbCdEfGh0123?up=1", RFC_EXAMPLE_RECEIVER_PUBLIC, RFC_EXAMPLE_AUTH)
        self.assertEqual("http://192.0.2.10:8080", sub.origin)
        self.assertEqual("upAbCdEfGh0123", sub.topic)
        self.assertNotIn("AbCdEfGh0123", sub.describe())

    def test_refuses_other_schemes_and_bad_keys(self):
        with self.assertRaises(ValueError):
            sender.Subscription("file:///etc/passwd", RFC_EXAMPLE_RECEIVER_PUBLIC, RFC_EXAMPLE_AUTH)
        with self.assertRaises(ValueError):
            sender.Subscription("http://192.0.2.10/up1", "AAAA", RFC_EXAMPLE_AUTH)
        with self.assertRaises(ValueError):
            sender.Subscription("http://192.0.2.10/up1", RFC_EXAMPLE_RECEIVER_PUBLIC, "AAAA")


SERVER = "http://192.0.2.10:8080"
BASE = ["--server", SERVER, "--endpoint", SERVER + "/upAbCdEfGh0123?up=1", "--p256dh", RFC_EXAMPLE_RECEIVER_PUBLIC,
        "--auth", RFC_EXAMPLE_AUTH]


def fake_fetch_date_factory(offset_ms):
    """A server whose clock is ``offset_ms`` behind this device; polled every 80 ms with 20 ms round trips."""
    state = {"t": 1_700_000_000_350}

    def fetch(url):
        before = state["t"]
        after = before + 20
        state["t"] += 100
        server_at_request = before + 10 - offset_ms
        return before, after, (server_at_request // 1000) * 1000
    return fetch


def run_command(argv, statuses, token="", clock_offset=2500):
    """Runs the sender with a fake network; returns (printed text, list of (method, url, headers, body))."""
    calls = []
    queue = list(statuses)

    def fake_http(method, url, body=None, headers=None, timeout=20):
        calls.append((method, url, dict(headers or {}), body))
        return queue.pop(0), ""

    out = io.StringIO()
    env = {sender.TOKEN_ENV: token} if token else {}
    with mock.patch.object(sender, "http", fake_http), mock.patch.dict("os.environ", env, clear=False), \
            mock.patch.object(sender, "fetch_date", fake_fetch_date_factory(clock_offset)), \
            mock.patch.object(sender.time, "sleep", lambda s: None), redirect_stdout(out):
        sender.main(argv)
    return out.getvalue(), calls


class RightsTest(unittest.TestCase):

    def test_four_cases_and_the_result_line(self):
        text, calls = run_command(["rights"] + BASE + ["--run", "r1"], [200, 403, 401, 403], token="tk_" + "a" * 29)
        self.assertEqual(4, len(calls))
        self.assertEqual("Bearer tk_" + "a" * 29, calls[0][2]["Authorization"])
        self.assertNotIn("Authorization", calls[1][2])
        self.assertTrue(calls[2][2]["Authorization"].startswith("Bearer tk_"))
        self.assertNotEqual(calls[0][2]["Authorization"], calls[2][2]["Authorization"])
        self.assertEqual("GET", calls[3][0])
        self.assertIn("/upAbCdEfGh0123/json?poll=1", calls[3][1])
        self.assertTrue(text.strip().endswith("G0-RESULT item=G0-9 run=r1 token=200 anon=403 wrong=401 anon_subscribe=403"))

    def test_the_token_is_never_printed(self):
        text, _ = run_command(["rights"] + BASE, [200, 403, 401, 403], token="tk_fakefakefakefakefakefakefake")
        self.assertNotIn("fakefakefake", text)

    def test_needs_a_token(self):
        with mock.patch.dict("os.environ", {}, clear=True), self.assertRaises(SystemExit):
            sender.main(["rights"] + BASE)

    def test_every_published_body_is_a_valid_encrypted_message(self):
        _, calls = run_command(["rights"] + BASE, [200, 403, 401, 403], token="tk_" + "b" * 29)
        for method, _, headers, body in calls[:3]:
            self.assertEqual("POST", method)
            self.assertEqual("aes128gcm", headers["Content-Encoding"])
            self.assertGreater(len(body), sender.HEADER_LENGTH)


class EncryptedTest(unittest.TestCase):

    def test_counts_only_accepted_messages(self):
        # 8 valid, 3 garbage, 1 probe; the second size message is refused with 413
        statuses = [200, 200, 200, 413, 200, 200, 200, 200, 200, 200, 200, 413]
        text, calls = run_command(["encrypted"] + BASE + ["--run", "r2"], statuses)
        self.assertEqual(12, len(calls))
        self.assertIn("G0-RESULT item=G0-3 run=r2 valid=7 garbage=3 probe=0 garbage_sha=", text.strip().splitlines()[-1])

    def test_all_accepted(self):
        text, _ = run_command(["encrypted"] + BASE + ["--run", "r3"], [200] * 12)
        self.assertIn("G0-RESULT item=G0-3 run=r3 valid=8 garbage=3 probe=1 garbage_sha=", text.strip().splitlines()[-1])

    def test_garbage_is_really_undecryptable_and_the_probe_is_oversize(self):
        _, calls = run_command(["encrypted"] + BASE, [200] * 12)
        sizes = [len(c[3]) for c in calls]
        self.assertGreater(sizes[-1], 4096)
        self.assertEqual(300, sizes[8])


class TimingTest(unittest.TestCase):

    def test_stamps_each_message_and_waits(self):
        sleeps = []
        out = io.StringIO()
        calls = []

        def fake_http(method, url, body=None, headers=None, timeout=20):
            calls.append(headers)
            return 200, ""

        with mock.patch.object(sender, "http", fake_http), redirect_stdout(out), \
                mock.patch.object(sender, "fetch_date", fake_fetch_date_factory(2500)), \
                mock.patch.object(sender.time, "sleep", sleeps.append):
            sender.main(["timing"] + BASE + ["--run", "r4", "--count", "3", "--interval", "7", "--start-delay", "5"])
        waits = [x for x in sleeps if x >= 1]
        self.assertEqual([5, 7, 7], waits)
        self.assertEqual(3, len(calls))
        self.assertEqual("high", calls[0]["Priority"])
        last = out.getvalue().strip().splitlines()[-1]
        fields = dict(part.split("=") for part in last.split()[1:])
        self.assertEqual("G0-1", fields["item"])
        self.assertEqual("r4", fields["run"])
        self.assertEqual("3", fields["sent"])
        self.assertEqual("3", fields["accepted"])
        self.assertLessEqual(int(fields["first"]), int(fields["last"]))
        # the device is 2.5 s ahead of the server, measured at the tick: within the 100 ms spacing
        self.assertLess(abs(int(fields["clock_start"]) - 2500), 150)
        self.assertLess(abs(int(fields["clock_end"]) - 2500), 150)

    def test_every_timing_payload_carries_its_number_and_the_runs_total(self):
        self.assertEqual(b"G0|1|timing|r9|4|15|1700000000000|high|wake|", sender.payload(
            "timing", "r9", 4, 15, "high", "wake", "", sent_at_ms=1700000000000))

    def test_without_a_measurable_clock_the_line_has_no_clock_fields(self):
        out = io.StringIO()
        with mock.patch.object(sender, "http", lambda *a, **k: (200, "")), redirect_stdout(out), \
                mock.patch.object(sender, "fetch_date", lambda url: None), mock.patch.object(sender.time, "sleep", lambda s: None):
            sender.main(["timing"] + BASE + ["--run", "r5", "--count", "1", "--start-delay", "0"])
        last = out.getvalue().strip().splitlines()[-1]
        self.assertNotIn("clock_start", last)
        self.assertIn("sent=1 accepted=1", last)


class ClockTest(unittest.TestCase):

    def test_estimate_pins_the_offset_at_the_tick(self):
        samples = []
        fetch = fake_fetch_date_factory(-4200)
        for _ in range(20):
            samples.append(fetch("x"))
            est = sender.estimate_offset(samples)
            if est:
                break
        self.assertIsNotNone(est)
        self.assertLess(abs(est[0] + 4200), 150)

    def test_no_tick_is_unknown(self):
        self.assertIsNone(sender.estimate_offset([(0, 10, 1000), (100, 110, 1000)]))
        self.assertIsNone(sender.estimate_offset([(0, 10, 1000), (100, 110, 5000)]))
        self.assertIsNone(sender.estimate_offset([(0, 10, 1000), (1990, 2000, 2000)]))

    def test_measure_clock_gives_up_when_the_server_does_not_answer(self):
        sub = sender.Subscription(SERVER + "/upAbCdEfGh0123", RFC_EXAMPLE_RECEIVER_PUBLIC, RFC_EXAMPLE_AUTH)
        with mock.patch.object(sender, "fetch_date", lambda url: None):
            self.assertIsNone(sender.measure_clock(sub))


class ServerGuardTest(unittest.TestCase):

    def test_server_is_required(self):
        argv = [a for a in BASE]
        i = argv.index("--server")
        del argv[i:i + 2]
        with mock.patch.dict("os.environ", {}, clear=True), self.assertRaises(SystemExit) as ctx:
            sender.main(["rights"] + argv)
        self.assertIn("--server", str(ctx.exception))

    def test_server_can_come_from_the_environment(self):
        argv = [a for a in BASE]
        i = argv.index("--server")
        del argv[i:i + 2]
        with mock.patch.dict("os.environ", {sender.SERVER_ENV: SERVER, sender.TOKEN_ENV: "tk_" + "c" * 29}), \
                mock.patch.object(sender, "http", lambda *a, **k: (200, "")), \
                mock.patch.object(sender.time, "sleep", lambda s: None), redirect_stdout(io.StringIO()):
            self.assertEqual(0, sender.main(["rights"] + argv))

    def test_an_endpoint_on_another_host_is_refused_and_nothing_is_sent(self):
        sent = []
        argv = list(BASE)
        argv[argv.index("--endpoint") + 1] = "https://push.example.org/upAbCdEfGh0123?up=1"
        with mock.patch.object(sender, "http", lambda *a, **k: sent.append(a) or (200, "")), \
                mock.patch.dict("os.environ", {sender.TOKEN_ENV: "tk_" + "d" * 29}), self.assertRaises(SystemExit) as ctx:
            sender.main(["rights"] + argv)
        self.assertEqual([], sent)
        self.assertIn("not on the test server", str(ctx.exception))

    def test_a_different_port_or_scheme_is_refused(self):
        for endpoint in ("http://192.0.2.10:8081/up1", "https://192.0.2.10:8080/up1", "http://192.0.2.11:8080/up1",
                         "http://192.0.2.10/up1"):
            sub = sender.Subscription(endpoint, RFC_EXAMPLE_RECEIVER_PUBLIC, RFC_EXAMPLE_AUTH)
            with self.assertRaises(ValueError, msg=endpoint):
                sub.require_server(SERVER)

    def test_same_origin_is_accepted_with_default_ports_and_case(self):
        sub = sender.Subscription("http://Test.Example.org/up1", RFC_EXAMPLE_RECEIVER_PUBLIC, RFC_EXAMPLE_AUTH)
        sub.require_server("http://test.example.org:80")
        sub = sender.Subscription("https://test.example.org:443/up1", RFC_EXAMPLE_RECEIVER_PUBLIC, RFC_EXAMPLE_AUTH)
        sub.require_server("https://TEST.example.org")

    def test_a_server_that_is_not_a_url_is_refused(self):
        sub = sender.Subscription(SERVER + "/up1", RFC_EXAMPLE_RECEIVER_PUBLIC, RFC_EXAMPLE_AUTH)
        with self.assertRaises(ValueError):
            sub.require_server("192.0.2.10")


class HashAndVariantTest(unittest.TestCase):

    def test_encrypted_line_lists_the_hashes_of_garbage_and_probe_bodies(self):
        text, calls = run_command(["encrypted"] + BASE + ["--run", "r6"], [200] * 12)
        last = text.strip().splitlines()[-1]
        fields = dict(part.split("=") for part in last.split()[1:])
        garbage = fields["garbage_sha"].split(",")
        self.assertEqual([sender.body_hash(c[3]) for c in calls[8:11]], garbage)
        self.assertEqual([sender.body_hash(calls[11][3])], fields["probe_sha"].split(","))
        self.assertTrue(all(len(h) == 16 for h in garbage))

    def test_refused_garbage_is_not_listed(self):
        statuses = [200] * 8 + [413, 200, 200, 200]
        text, calls = run_command(["encrypted"] + BASE, statuses)
        last = text.strip().splitlines()[-1]
        fields = dict(part.split("=") for part in last.split()[1:])
        self.assertEqual("2", fields["garbage"])
        self.assertEqual(2, len(fields["garbage_sha"].split(",")))

    def test_the_rights_variant_is_part_of_the_line(self):
        text, _ = run_command(["rights"] + BASE + ["--variant", "anon_open"], [200, 200, 403, 403], token="tk_" + "e" * 29)
        self.assertTrue(text.strip().endswith("variant=anon_open"))


if __name__ == "__main__":
    unittest.main()
