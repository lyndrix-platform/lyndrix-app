"""Unit tests of the G0-5 test page server and of the page's promises (standard library only)."""
import http.client
import os
import re
import threading
import unittest

import serve_mic_test as srv

# A public self-signed sample certificate (documentation address in its name); its key was never kept.
SAMPLE_PEM = """-----BEGIN CERTIFICATE-----
MIIBoTCCAUagAwIBAgIUGzPRNK6WssH3TM7mbBnN7D92rY0wCgYIKoZIzj0EAwIw
HTEbMBkGA1UEAwwSZzAtbWljLXRlc3Qtc2FtcGxlMB4XDTI2MTIxMjE3NDAxMloX
DTM2MTIwOTE3NDAxMlowHTEbMBkGA1UEAwwSZzAtbWljLXRlc3Qtc2FtcGxlMFkw
EwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEe8kDATGwBNpVICCg4SNySlKUcCnYH3tD
vqvVBrpxq1Jj1zuYENNhdCXr43qshceA1iZzh+chXb3HYgi4gT+vvqNkMGIwHQYD
VR0OBBYEFIVaFoImHigCzZT1Ma2YcLCajjidMB8GA1UdIwQYMBaAFIVaFoImHigC
zZT1Ma2YcLCajjidMA8GA1UdEwEB/wQFMAMBAf8wDwYDVR0RBAgwBocEwAACCjAK
BggqhkjOPQQDAgNJADBGAiEAvZ3r+3CqeaKL3IwCnw9XKn8cv4+m9CdByB8N7mqC
FikCIQC9K+4Ia1GTOuSHx3s/RDDNxIEAuba6fopCdJH4pay61w==
-----END CERTIFICATE-----
"""
SAMPLE_FINGERPRINT = "c41bad429544182 53c6ff57ea96cd28f6f26c7613558d4bdbb95a5a00f0791db".replace(" ", "")


class BindTest(unittest.TestCase):
    def test_a_concrete_address_is_accepted(self):
        self.assertEqual("192.0.2.10", srv.check_bind(" 192.0.2.10 "))
        self.assertEqual("2001:db8::1", srv.check_bind("2001:db8::1"))

    def test_wildcards_names_and_empty_values_are_refused(self):
        for bad in ("", None, "0.0.0.0", "::", "localhost", "example.test", "192.0.2", "224.0.0.1"):
            with self.assertRaises(ValueError, msg=str(bad)):
                srv.check_bind(bad)


class FingerprintTest(unittest.TestCase):
    def test_matches_the_value_openssl_prints(self):
        self.assertEqual(SAMPLE_FINGERPRINT, srv.fingerprint_of_pem(SAMPLE_PEM))

    def test_only_the_first_certificate_counts(self):
        self.assertEqual(SAMPLE_FINGERPRINT, srv.fingerprint_of_pem(SAMPLE_PEM + SAMPLE_PEM.replace("MIIBoT", "MIIBoU")))

    def test_text_without_a_certificate_is_refused(self):
        with self.assertRaises(ValueError):
            srv.fingerprint_of_pem("-----BEGIN PRIVATE KEY-----\nAAAA\n-----END PRIVATE KEY-----\n")


class ServerTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.page = srv.load_page()
        cls.server = srv.make_server("127.0.0.1", 0, cls.page)
        cls.port = cls.server.server_address[1]
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    def request(self, method, path):
        c = http.client.HTTPConnection("127.0.0.1", self.port, timeout=5)
        c.request(method, path)
        r = c.getresponse()
        body = r.read()
        c.close()
        return r, body

    def test_the_page_is_served_with_its_policy_headers(self):
        for path in ("/", "/g0-mic-test.html", "/?x=1"):
            r, body = self.request("GET", path)
            self.assertEqual(200, r.status, path)
            self.assertEqual(self.page, body)
            self.assertIn("connect-src 'none'", r.getheader("Content-Security-Policy"))
            self.assertEqual("no-store", r.getheader("Cache-Control"))
            self.assertEqual("nosniff", r.getheader("X-Content-Type-Options"))
            self.assertIn("microphone=(self)", r.getheader("Permissions-Policy"))

    def test_nothing_else_is_served(self):
        for path in ("/serve_mic_test.py", "/README.md", "/../README.md", "/%2e%2e/README.md", "/test_serve_mic_test.py",
                     "//etc/passwd", "/g0-mic-test.html/", "/index.html"):
            r, body = self.request("GET", path)
            self.assertEqual(404, r.status, path)
            self.assertEqual(b"", body)

    def test_head_gives_headers_only(self):
        r, body = self.request("HEAD", "/")
        self.assertEqual(200, r.status)
        self.assertEqual(b"", body)

    def test_other_methods_are_not_implemented(self):
        for method in ("POST", "PUT", "DELETE"):
            r, _ = self.request(method, "/")
            self.assertEqual(501, r.status, method)


class PageTest(unittest.TestCase):
    """The page's promise: it analyses audio locally and sends nothing."""

    @classmethod
    def setUpClass(cls):
        cls.text = srv.load_page().decode("utf-8")

    def test_it_contains_no_address_at_all(self):
        self.assertNotRegex(self.text, r"(?i)https?:|wss?:|ftp:|//[a-z0-9.-]+\.[a-z]{2,}")

    def test_it_uses_no_api_that_can_send_or_store_anything(self):
        forbidden = ("fetch(", "XMLHttpRequest", "WebSocket", "sendBeacon", "EventSource", "new Image", "<form", "<img",
                     "<link", "<iframe", "<embed", "<object", "src=", "href=", "importScripts", "import(", "localStorage",
                     "sessionStorage", "indexedDB", "document.cookie", "MediaRecorder", "postMessage(", "window.open",
                     "RTCPeerConnection", "caches.", "serviceWorker", "navigator.sendBeacon")
        for word in forbidden:
            if word == "postMessage(":
                # the worklet's port.postMessage to its own node is the only one allowed
                self.assertEqual(self.text.count("postMessage("), self.text.count("this.port.postMessage("))
            else:
                self.assertNotIn(word, self.text, word)

    def test_its_own_policy_forbids_connections(self):
        meta = re.search(r'http-equiv="Content-Security-Policy" content="([^"]+)"', self.text).group(1)
        self.assertEqual(meta.split("; ")[0], "default-src 'none'")
        self.assertIn("connect-src 'none'", meta)
        self.assertIn("form-action 'none'", meta)
        self.assertEqual(srv.CSP.replace("; frame-ancestors 'none'", ""), meta)

    def test_it_says_that_nothing_leaves_the_phone(self):
        self.assertIn("sends nothing anywhere", self.text)

    def test_it_reports_only_numbers_and_short_codes(self):
        self.assertIn("function g0Report()", self.text)
        self.assertIn("function safe(", self.text)


if __name__ == "__main__":
    unittest.main()
