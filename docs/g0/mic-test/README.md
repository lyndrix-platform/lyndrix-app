# G0-5 microphone test page

A single static page and a tiny https server for item G0-5 of the G0 device tests (microphone from a page loaded from a
remote origin). Run it on a development host for the duration of the test and throw it away afterwards.

| File | What it is |
|---|---|
| `g0-mic-test.html` | The page: Start/Stop microphone, a level meter, two playback buttons, a camera request that must be refused. |
| `serve_mic_test.py` | Serves that one page over https. Nothing else is served. Python 3.9 or newer, standard library only. |
| `test_serve_mic_test.py` | Unit tests of the server and of the page's promises (`python3 -m unittest`). |

**What the page does with the audio:** it counts samples and draws a level on the phone. It records nothing, stores
nothing and sends nothing anywhere. It contains no network code, its own content security policy and the server's headers
forbid every connection, and the G0 app blocks every request that is not to this origin. The only data that leave the page
are the numbers and short codes the app pulls (sample count, peak level, error names), never audio. The unit tests check
the page for forbidden APIs and addresses.

**Why https:** `getUserMedia` only works in a secure context. A plain `python3 -m http.server` on a private address is not
one, so the page would report "no mediaDevices" and the test could not tell anything. The server therefore speaks https
with a certificate you create for this test. Nothing is hard-coded: there is no default certificate, key or credential.

## 1. Create a throwaway certificate (supervisor)

Use the address of your host that the phone can reach (this document uses the documentation range `192.0.2.x`). The key
and certificate go into a folder that is not in the repository:

```sh
mkdir -p "$HOME/g0-mic-cert" && cd "$HOME/g0-mic-cert"
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -days 14 \
  -keyout g0-mic.key -out g0-mic.crt -subj "/CN=g0-mic-test" -addext "subjectAltName=IP:192.0.2.10"
chmod 600 g0-mic.key
```

## 2. Serve the page (supervisor)

```sh
cd docs/g0/mic-test
python3 serve_mic_test.py --bind 192.0.2.10 --port 8443 --cert "$HOME/g0-mic-cert/g0-mic.crt" --key "$HOME/g0-mic-cert/g0-mic.key"
```

It publishes **one port on one address** (a wildcard address is refused), logs only the method and path of each request
(no client address) and prints two lines:

```
Serving https://192.0.2.10:8443/  (one page, nothing else)
Certificate SHA-256 fingerprint (type this into the G0 app): <64 hex digits>
```

Give the tester the address (`https://192.0.2.10:8443`) and the fingerprint. The app trusts exactly that certificate for
exactly that address, and nothing else; it does not install or trust anything system-wide.

## 3. Afterwards

Stop the server with Ctrl-C and delete the key and certificate: `rm -rf "$HOME/g0-mic-cert"`. The G0 app keeps the
address and fingerprint only in its private preferences and does not export them.
