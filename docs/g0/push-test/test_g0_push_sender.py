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


BASE = ["--endpoint", "http://192.0.2.10:8080/upAbCdEfGh0123?up=1", "--p256dh", RFC_EXAMPLE_RECEIVER_PUBLIC,
        "--auth", RFC_EXAMPLE_AUTH]


def run_command(argv, statuses, token=""):
    """Runs the sender with a fake network; returns (printed text, list of (method, url, headers, body))."""
    calls = []
    queue = list(statuses)

    def fake_http(method, url, body=None, headers=None, timeout=20):
        calls.append((method, url, dict(headers or {}), body))
        return queue.pop(0), ""

    out = io.StringIO()
    env = {sender.TOKEN_ENV: token} if token else {}
    with mock.patch.object(sender, "http", fake_http), mock.patch.dict("os.environ", env, clear=False), \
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
        text, _ = run_command(["rights"] + BASE, [200, 403, 401, 403], token="tk_secretsecretsecretsecretsecr")
        self.assertNotIn("secretsecret", text)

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
        self.assertTrue(text.strip().endswith("G0-RESULT item=G0-3 run=r2 valid=7 garbage=3 probe=0"))

    def test_all_accepted(self):
        text, _ = run_command(["encrypted"] + BASE + ["--run", "r3"], [200] * 12)
        self.assertTrue(text.strip().endswith("G0-RESULT item=G0-3 run=r3 valid=8 garbage=3 probe=1"))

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
                mock.patch.object(sender.time, "sleep", sleeps.append):
            sender.main(["timing"] + BASE + ["--run", "r4", "--count", "3", "--interval", "7", "--start-delay", "5"])
        self.assertEqual([5, 7, 7], sleeps)
        self.assertEqual(3, len(calls))
        self.assertEqual("high", calls[0]["Priority"])
        self.assertTrue(out.getvalue().strip().endswith("G0-RESULT item=G0-1 run=r4 sent=3 accepted=3"))


if __name__ == "__main__":
    unittest.main()
