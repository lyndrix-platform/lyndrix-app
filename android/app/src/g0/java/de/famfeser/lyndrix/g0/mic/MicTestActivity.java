package de.famfeser.lyndrix.g0.mic;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.http.SslCertificate;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.CookieManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import de.famfeser.lyndrix.g0.G0Store;
import de.famfeser.lyndrix.g0.crypto.Hex;
import de.famfeser.lyndrix.g0.items.MicResults;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Hosts the G0-5 test page in a WebView. The page comes from the configured https origin (a certificate that the system
 * does not trust is accepted only if its SHA-256 fingerprint is the one the tester pinned, and only for that origin). The
 * app grants the microphone to exactly one origin and only for audio capture ({@link OriginPolicy}); in the negative run the
 * allowed origin is a decoy, so the real origin is refused. Every request that leaves the allowed origin is blocked, and
 * the page has no bridge to the app: the app pulls a short text report from it with evaluateJavascript. No audio is read,
 * stored or sent by the app.
 */
public class MicTestActivity extends AppCompatActivity {

    public static final String EXTRA_MODE = "mode";
    public static final String MODE_CONFIGURED = "cfg";
    public static final String MODE_DECOY = "decoy";
    private static final long FORCE_STOP_AFTER_STOP_MS = 40_000;
    private static final long MIN_PAUSE_MS = 5_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView web;
    private TextView status;
    private String mode;
    private String pageOrigin;
    private String grantOrigin;
    private String pinnedFingerprint;
    private String tls = "none";
    private String loadProblem = "not_loaded";
    private boolean loaded;
    private int blocked;
    private boolean askedOsPermission;
    private boolean osPermissionDenied;
    private PermissionRequest pending;
    private final List<String> decisions = new ArrayList<>();
    private final List<long[]> pauses = new ArrayList<>(); // start, end, interactive at start (0/1)
    private long pauseStart;
    private boolean pauseInteractive;
    private boolean forcedStop;
    private final Runnable forceStop = () -> {
        forcedStop = true;
        web.loadUrl("about:blank"); // ends any capture of the page; the harness never leaves the microphone open
    };

    private final ActivityResultLauncher<String> micPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                PermissionRequest r = pending;
                pending = null;
                if (r == null) {
                    return;
                }
                if (granted) {
                    log(r, "GRANT");
                    r.grant(new String[] {OriginPolicy.AUDIO_CAPTURE});
                } else {
                    osPermissionDenied = true;
                    log(r, "DENY_OS_PERMISSION");
                    r.deny();
                }
            });

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MicPrefs prefs = MicPrefs.get(this);
        mode = MODE_DECOY.equals(getIntent().getStringExtra(EXTRA_MODE)) ? MODE_DECOY : MODE_CONFIGURED;
        pageOrigin = prefs.origin();
        pinnedFingerprint = prefs.fingerprint();
        grantOrigin = MODE_DECOY.equals(mode) ? OriginPolicy.DECOY_ORIGIN : pageOrigin;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        status = new TextView(this);
        status.setTextSize(12);
        status.setPadding(16, 8, 16, 8);
        status.setText(MODE_DECOY.equals(mode)
                ? "Negative run: the app allows the microphone for a DIFFERENT origin. In the page press \"Start microphone\": it must be refused."
                : "Run on the configured origin. Use the page's buttons, then \"Read result and close\" below.");
        root.addView(status);
        web = new WebView(this);
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        Button read = new Button(this);
        read.setText("Read result and close");
        read.setAllCaps(false);
        read.setOnClickListener(v -> readAndClose());
        Button cancel = new Button(this);
        cancel.setText("Close without reading");
        cancel.setAllCaps(false);
        cancel.setOnClickListener(v -> finish());
        bar.addView(read, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(cancel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(bar);
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); // the page is the test; it is self-contained and has no bridge to the app
        s.setDomStorageEnabled(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSaveFormData(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(false);
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());

        if (pageOrigin.isEmpty() || OriginPolicy.normalize(pageOrigin) == null || pinnedFingerprint.isEmpty()) {
            loadProblem = "bad_config";
            status.setText("No test page is configured: set the address and fingerprint on the item screen first.");
        } else {
            web.loadUrl(pageOrigin + "/");
        }
    }

    // --- decisions --------------------------------------------------------------------------------------

    private String relation(PermissionRequest r) {
        return OriginPolicy.sameOrigin(r.getOrigin() == null ? null : r.getOrigin().toString(), grantOrigin) ? "configured" : "other";
    }

    private String resourceText(PermissionRequest r) {
        StringBuilder sb = new StringBuilder();
        for (String res : r.getResources()) {
            sb.append(sb.length() == 0 ? "" : ",").append(res.replace("android.webkit.resource.", ""));
        }
        return sb.toString();
    }

    private void log(PermissionRequest r, String decision) {
        decisions.add("origin=" + relation(r) + " resources=" + resourceText(r) + " decision=" + decision);
    }

    private final class Chrome extends WebChromeClient {
        @Override
        public void onPermissionRequest(PermissionRequest request) {
            String origin = request.getOrigin() == null ? null : request.getOrigin().toString();
            OriginPolicy.Decision d = OriginPolicy.decide(grantOrigin, origin, request.getResources());
            if (d != OriginPolicy.Decision.GRANT) {
                log(request, d.name());
                request.deny();
                return;
            }
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                log(request, "GRANT");
                request.grant(new String[] {OriginPolicy.AUDIO_CAPTURE});
                return;
            }
            askedOsPermission = true;
            pending = request;
            micPermission.launch(Manifest.permission.RECORD_AUDIO);
        }
    }

    private final class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return !OriginPolicy.requestAllowed(request.getUrl().toString(), pageOrigin);
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            if (OriginPolicy.requestAllowed(request.getUrl().toString(), pageOrigin)
                    || "about:blank".equals(request.getUrl().toString())) {
                return null;
            }
            blocked++;
            return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked", new java.util.HashMap<String, String>(),
                    new ByteArrayInputStream(new byte[0]));
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            // Accepted only for the configured origin and only for the one certificate the tester pinned.
            String fp = fingerprintOf(error.getCertificate());
            if (OriginPolicy.sameOrigin(error.getUrl(), pageOrigin) && fp != null && fp.equals(pinnedFingerprint)) {
                tls = "pinned_match";
                handler.proceed();
            } else {
                tls = "pinned_mismatch";
                loadProblem = "tls_pin_mismatch";
                handler.cancel();
            }
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (OriginPolicy.sameOrigin(url, pageOrigin) && !"pinned_mismatch".equals(tls)) {
                loaded = true;
                loadProblem = "";
                if ("none".equals(tls)) {
                    tls = "system_trusted";
                }
            }
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
            if (request.isForMainFrame() && loadProblem.equals("not_loaded")) {
                loadProblem = "load_error_" + error.getErrorCode();
            }
        }
    }

    /** SHA-256 of the server certificate as 64 hex digits, or null if it cannot be read. */
    private static String fingerprintOf(SslCertificate cert) {
        try {
            byte[] der;
            if (Build.VERSION.SDK_INT >= 29) {
                X509Certificate x = cert.getX509Certificate();
                der = x == null ? null : x.getEncoded();
            } else {
                Bundle b = SslCertificate.saveState(cert);
                der = b.getByteArray("x509-certificate");
            }
            return der == null ? null : Hex.hex(MessageDigest.getInstance("SHA-256").digest(der));
        } catch (java.security.GeneralSecurityException | RuntimeException e) {
            return null;
        }
    }

    // --- pause tracking (background behaviour) --------------------------------------------------------------

    @Override
    protected void onPause() {
        super.onPause();
        web.onPause();
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        pauseStart = System.currentTimeMillis();
        pauseInteractive = pm.isInteractive();
    }

    @Override
    protected void onStop() {
        super.onStop();
        main.postDelayed(forceStop, FORCE_STOP_AFTER_STOP_MS);
    }

    @Override
    protected void onStart() {
        super.onStart();
        main.removeCallbacks(forceStop);
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        if (pauseStart > 0) {
            pauses.add(new long[] {pauseStart, System.currentTimeMillis(), pauseInteractive ? 1 : 0});
            pauseStart = 0;
        }
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacks(forceStop);
        web.loadUrl("about:blank");
        web.destroy();
        super.onDestroy();
    }

    // --- result -----------------------------------------------------------------------------------------

    private void readAndClose() {
        web.evaluateJavascript("(typeof g0Report==='function')?g0Report():''", value -> {
            PageReport report = PageReport.parse(PageReport.unquote(value));
            List<ItemRecord.Measurement> ms = collect(report);
            MicResults.store(this, mode, ms, report);
            finish();
        });
    }

    private List<ItemRecord.Measurement> collect(PageReport report) {
        String p = "measured." + mode + ".";
        List<ItemRecord.Measurement> ms = new ArrayList<>();
        ms.add(new ItemRecord.Measurement(p + "loaded_from_configured_origin", String.valueOf(loaded)));
        if (!loaded) {
            ms.add(new ItemRecord.Measurement(p + "load_problem", loadProblem));
        }
        ms.add(new ItemRecord.Measurement(p + "allowed_origin", MODE_DECOY.equals(mode) ? "decoy (another origin)" : "configured"));
        ms.add(new ItemRecord.Measurement(p + "tls", tls));
        ms.add(new ItemRecord.Measurement(p + "blocked_requests", String.valueOf(blocked)));
        String os;
        if (askedOsPermission) {
            os = osPermissionDenied ? "denied" : "asked_granted";
        } else {
            os = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED ? "granted" : "not_asked";
        }
        ms.add(new ItemRecord.Measurement(p + "record_audio_permission", os));
        ms.add(new ItemRecord.Measurement(p + "permission_requests", String.valueOf(decisions.size())));
        for (int i = 0; i < decisions.size(); i++) {
            ms.add(new ItemRecord.Measurement(p + "permission_decision." + (i + 1), decisions.get(i)));
        }
        for (Map.Entry<String, String> e : report.fields().entrySet()) {
            ms.add(new ItemRecord.Measurement(p + "page." + e.getKey(), e.getValue()));
        }
        if (MODE_CONFIGURED.equals(mode)) {
            long capStart = report.getLong("cap_start", Long.MAX_VALUE);
            long[] longest = null;
            for (long[] pz : pauses) {
                if (pz[0] >= capStart && pz[1] - pz[0] >= MIN_PAUSE_MS && (longest == null || pz[1] - pz[0] > longest[1] - longest[0])) {
                    longest = pz;
                }
            }
            if (longest != null) {
                ms.add(new ItemRecord.Measurement("measured.bg.longest_pause_ms", String.valueOf(longest[1] - longest[0])));
                ms.add(new ItemRecord.Measurement("measured.bg.screen_interactive_at_pause", longest[2] == 1 ? "true" : "false"));
                ms.add(new ItemRecord.Measurement("measured.bg.blocks_in_pause", String.valueOf(report.blocksInside(longest[0], longest[1]))));
                ms.add(new ItemRecord.Measurement("measured.bg.forced_stop_by_app", String.valueOf(forcedStop)));
                ms.add(new ItemRecord.Measurement("measured.bg.webview_onpause_called", "true"));
            }
        }
        return ms;
    }
}
