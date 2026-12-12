package de.famfeser.lyndrix.g0.push;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.unifiedpush.android.connector.FailedReason;
import org.unifiedpush.android.connector.MessagingReceiver;
import org.unifiedpush.android.connector.UnifiedPush;
import org.unifiedpush.android.connector.data.PushEndpoint;
import org.unifiedpush.android.connector.data.PushMessage;
import org.unifiedpush.android.connector.keys.KeyManager;

/**
 * Receives the UnifiedPush events. The library's ready-made service path always uses its own key manager; to
 * record the raw bytes the distributor delivers, this app declares the receiver itself (a documented, if
 * deprecated, way: a receiver with the intent filter at normal priority replaces the library's) and supplies
 * {@link HarnessKeyManager}. TODO(agent): the product uses a PushService subclass; that glue is not exercised here.
 *
 * <p>Like the library's own receiver it works off the main thread with {@code goAsync()}, so the HTTPS fetch
 * after a wake does not block the main thread. The record is written (on the main thread) before the broadcast
 * is finished, so a process that the system freezes right after cannot lose the wake.</p>
 */
public class G0PushReceiver extends MessagingReceiver {

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final long STORE_WAIT_SECONDS = 5;
    /** Time of the broadcast's arrival, taken before the connector does any work (worker thread only). */
    private static long receivedAt;

    @Override
    public KeyManager getKeyManager(Context context) {
        return new HarnessKeyManager(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        final long arrived = System.currentTimeMillis();
        final PendingResult pending = goAsync();
        final Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            PushIntake.Pending result = null;
            boolean actedNotification = false;
            boolean actedFetch = false;
            try {
                receivedAt = arrived;
                ScreenWatcher.ensure(app);
                int activeBefore = PushNotifier.activeCount(app);
                int postedBefore = PushNotifier.POSTED.get();
                int fetchesBefore = Fetcher.REQUESTS.get();
                super.onReceive(app, intent);
                result = PushIntake.takePending();
                actedNotification = PushNotifier.activeCount(app) > activeBefore || PushNotifier.POSTED.get() > postedBefore;
                actedFetch = Fetcher.REQUESTS.get() > fetchesBefore;
            } catch (RuntimeException e) {
                // Never let one broken message take the process down; the harness would lose the whole run.
                result = new PushIntake.Pending(PushPrefs.get(app).activeItem(), new PushEvent().put("t", arrived)
                        .put("outcome", "error").put("error", Redact.error(e)));
            }
            try {
                if (result != null) {
                    if (result.undecryptable() || "unparsed".equals(result.event.get("outcome"))) {
                        // Measured around the whole connector call: did the receiver show or fetch anything?
                        result.event.put("acted_notification", actedNotification).put("acted_fetch", actedFetch)
                                .put("acted", actedNotification || actedFetch);
                    }
                    store(app, result);
                }
            } finally {
                pending.finish();
            }
        });
    }

    private static void store(Context app, PushIntake.Pending p) {
        CountDownLatch done = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                PushLog.append(app, p.item, p.event);
            } finally {
                done.countDown();
            }
        });
        try {
            done.await(STORE_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void onMessage(Context context, PushMessage message, String instance) {
        PushIntake.handle(context, receivedAt, message, RawCapture.take());
    }

    @Override
    public void onNewEndpoint(Context context, PushEndpoint endpoint, String instance) {
        PushPrefs prefs = PushPrefs.get(context);
        String pub = endpoint.getPubKeySet() == null ? "" : endpoint.getPubKeySet().getPubKey();
        String auth = endpoint.getPubKeySet() == null ? "" : endpoint.getPubKeySet().getAuth();
        String ack = UnifiedPush.getAckDistributor(context);
        prefs.setEndpoint(endpoint.getUrl(), pub, auth, endpoint.getTemporary(),
                ack == null ? prefs.distributor() : ack, System.currentTimeMillis());
        final Context app = context.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> PushLog.recordRegistration(app, "endpoint received"));
    }

    @Override
    public void onRegistrationFailed(Context context, FailedReason reason, String instance) {
        final Context app = context.getApplicationContext();
        final String why = reason.name();
        new Handler(Looper.getMainLooper()).post(() -> PushLog.recordRegistration(app, "registration failed: " + why));
    }

    @Override
    public void onUnregistered(Context context, String instance) {
        PushPrefs.get(context).clearEndpoint();
        final Context app = context.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> PushLog.recordRegistration(app, "unregistered by the distributor"));
    }
}
