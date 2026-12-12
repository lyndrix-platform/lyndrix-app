package de.famfeser.lyndrix.g0.push;

import android.os.SystemClock;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * The harness's stand-in for the product's "wake, then fetch over HTTPS": one small GET (the push server's
 * health URL, which needs no login). It measures what a fetch right after a wake costs on this phone and
 * network; it is not the product's request.
 */
final class Fetcher {

    static final int TIMEOUT_MS = 8000;

    static final class Outcome {
        boolean ok;
        long doneAtMs;
        long durationMs;
        String error = "";
    }

    /** Requests the harness started since the process began (for measuring what a receiver did). */
    static final java.util.concurrent.atomic.AtomicInteger REQUESTS = new java.util.concurrent.atomic.AtomicInteger();

    private Fetcher() {
    }

    static Outcome get(String url) {
        Outcome o = new Outcome();
        REQUESTS.incrementAndGet();
        long t0 = SystemClock.elapsedRealtime();
        HttpURLConnection conn = null;
        try {
            if (url == null || url.isEmpty()) {
                o.error = "no fetch URL (register first)";
                return o;
            }
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestMethod("GET");
            int code = conn.getResponseCode();
            try (InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream()) {
                if (in != null) {
                    byte[] buf = new byte[512];
                    while (in.read(buf) >= 0) {
                        // the answer is not used
                    }
                }
            }
            o.ok = code >= 200 && code < 300;
            if (!o.ok) {
                o.error = "HTTP " + code;
            }
        } catch (IOException | RuntimeException e) {
            o.error = Redact.error(e); // class name only: the message names host and port
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
            o.doneAtMs = System.currentTimeMillis();
            o.durationMs = SystemClock.elapsedRealtime() - t0;
        }
        return o;
    }
}
