package de.famfeser.lyndrix.g0.push;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * Measures the phone's clock against the test server's clock with the {@code Date} header of the server's health
 * URL (see {@link ClockOffset} for the arithmetic). Blocking: call it off the main thread.
 */
final class ClockProbe {

    private static final int MAX_REQUESTS = 40;
    private static final long SPACING_MS = 80;

    private ClockProbe() {
    }

    /** @return the estimate, or null when the server is unreachable or no usable tick was seen */
    static ClockOffset.Estimate measure(String url) {
        if (url == null || url.isEmpty()) {
            return null;
        }
        List<ClockOffset.Sample> samples = new ArrayList<>();
        for (int i = 0; i < MAX_REQUESTS; i++) {
            HttpURLConnection conn = null;
            try {
                long before = System.currentTimeMillis();
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(Fetcher.TIMEOUT_MS);
                conn.setReadTimeout(Fetcher.TIMEOUT_MS);
                conn.setRequestMethod("GET");
                conn.getResponseCode();
                long date = conn.getHeaderFieldDate("Date", -1);
                long after = System.currentTimeMillis();
                if (date > 0) {
                    samples.add(new ClockOffset.Sample(before, after, date));
                    ClockOffset.Estimate e = ClockOffset.estimate(samples);
                    if (e != null) {
                        return e;
                    }
                }
            } catch (java.io.IOException | RuntimeException e) {
                return null;
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
            try {
                Thread.sleep(SPACING_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }
}
