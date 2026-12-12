#!/usr/bin/env python3
"""Serves the G0-5 microphone test page over https, to one phone, from one folder.

The page (g0-mic-test.html, next to this file) is the only thing served. There is no directory listing, no other file,
no upload, no login and no default credential: the certificate and key are files you create yourself (see README.md).
The server refuses to bind to a wildcard address, logs no client address, and prints the SHA-256 fingerprint of the
certificate, which the tester types into the G0 app so that the app trusts exactly this certificate.

    python3 serve_mic_test.py --bind 192.0.2.10 --port 8443 --cert g0-mic.crt --key g0-mic.key

Stop it with Ctrl-C and delete the key afterwards.
"""
import argparse
import hashlib
import http.server
import ipaddress
import os
import re
import ssl
import sys

FOLDER = os.path.dirname(os.path.abspath(__file__))
PAGE_FILE = "g0-mic-test.html"
PAGE_PATHS = ("/", "/" + PAGE_FILE)

CSP = ("default-src 'none'; script-src 'unsafe-inline' blob:; style-src 'unsafe-inline'; media-src blob:; "
       "worker-src blob:; connect-src 'none'; img-src 'none'; form-action 'none'; base-uri 'none'; "
       "frame-ancestors 'none'")

HEADERS = (
    ("Content-Type", "text/html; charset=utf-8"),
    ("Cache-Control", "no-store"),
    ("X-Content-Type-Options", "nosniff"),
    ("Referrer-Policy", "no-referrer"),
    ("Content-Security-Policy", CSP),
    ("Permissions-Policy", "microphone=(self), camera=(), geolocation=()"),
)

_PEM_BLOCK = re.compile(r"-----BEGIN CERTIFICATE-----[A-Za-z0-9+/=\s]+-----END CERTIFICATE-----")


def check_bind(address):
    """Returns the address if it is one concrete IP address; refuses empty, wildcard and names."""
    try:
        ip = ipaddress.ip_address((address or "").strip())
    except ValueError:
        raise ValueError("--bind must be one IP address of this host, not a name") from None
    if ip.is_unspecified:
        raise ValueError("--bind must not be a wildcard address (0.0.0.0 or ::)")
    if ip.is_multicast:
        raise ValueError("--bind must not be a multicast address")
    return str(ip)


def fingerprint_of_pem(pem_text):
    """SHA-256 of the first certificate in the PEM text, as 64 lower-case hex digits."""
    match = _PEM_BLOCK.search(pem_text)
    if not match:
        raise ValueError("no certificate found in the file")
    der = ssl.PEM_cert_to_DER_cert(match.group(0))
    return hashlib.sha256(der).hexdigest()


def load_page(folder=FOLDER):
    with open(os.path.join(folder, PAGE_FILE), "rb") as f:
        return f.read()


def make_handler(page):
    class Handler(http.server.BaseHTTPRequestHandler):
        server_version = "g0-mic-test"
        sys_version = ""

        def _headers(self, status, length):
            self.send_response(status)
            for key, value in HEADERS:
                self.send_header(key, value)
            self.send_header("Content-Length", str(length))
            self.end_headers()

        def _is_page(self):
            return self.path.split("?", 1)[0] in PAGE_PATHS

        def do_GET(self):
            if self._is_page():
                self._headers(200, len(page))
                self.wfile.write(page)
            else:
                self._headers(404, 0)

        def do_HEAD(self):
            self._headers(200 if self._is_page() else 404, len(page) if self._is_page() else 0)

        def log_message(self, fmt, *args):
            # no client address, no user agent: only what was asked for and the status
            sys.stderr.write("%s %s\n" % (self.command, self.path.split("?", 1)[0][:60]))

    return Handler


def make_server(bind, port, page):
    return http.server.HTTPServer((check_bind(bind), port), make_handler(page))


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--bind", required=True, help="the IP address of this host the phone can reach (not 0.0.0.0)")
    ap.add_argument("--port", type=int, default=8443)
    ap.add_argument("--cert", required=True, help="certificate file (PEM) you created, see README.md")
    ap.add_argument("--key", required=True, help="its private key file (PEM)")
    args = ap.parse_args(argv)
    try:
        with open(args.cert, "r", encoding="ascii") as f:
            fingerprint = fingerprint_of_pem(f.read())
        server = make_server(args.bind, args.port, load_page())
    except (OSError, ValueError) as e:
        print("serve_mic_test: %s" % e, file=sys.stderr)
        return 2
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    try:
        context.load_cert_chain(args.cert, args.key)
    except (OSError, ssl.SSLError) as e:
        print("serve_mic_test: cannot load the certificate and key: %s" % e, file=sys.stderr)
        return 2
    server.socket = context.wrap_socket(server.socket, server_side=True)
    host, port = server.server_address[:2]
    print("Serving https://%s:%d/  (one page, nothing else)" % (host, port))
    print("Certificate SHA-256 fingerprint (type this into the G0 app): %s" % fingerprint)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("stopped")
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
