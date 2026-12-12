package de.famfeser.lyndrix.g0.push;

import android.content.Context;
import android.content.Intent;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.unifiedpush.android.connector.FailedReason;
import org.unifiedpush.android.connector.MessagingReceiver;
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
 * after a wake does not block the main thread.</p>
 */
public class G0PushReceiver extends MessagingReceiver {

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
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
            try {
                receivedAt = arrived;
                super.onReceive(app, intent);
            } catch (RuntimeException e) {
                // Never let one broken message take the process down; the harness would lose the whole run.
                final PushEvent ev = new PushEvent().put("t", arrived).put("outcome", "error")
                        .put("error", e.getClass().getSimpleName());
                android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
                h.post(() -> PushLog.append(app, PushPrefs.get(app).activeItem(), ev));
            } finally {
                pending.finish();
            }
        });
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
        prefs.setEndpoint(endpoint.getUrl(), pub, auth, endpoint.getTemporary(),
                org.unifiedpush.android.connector.UnifiedPush.getAckDistributor(context) == null ? prefs.distributor()
                        : org.unifiedpush.android.connector.UnifiedPush.getAckDistributor(context),
                System.currentTimeMillis());
        final Context app = context.getApplicationContext();
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> PushLog.recordRegistration(app,
                "endpoint received"));
    }

    @Override
    public void onRegistrationFailed(Context context, FailedReason reason, String instance) {
        final Context app = context.getApplicationContext();
        final String why = reason.name();
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> PushLog.recordRegistration(app,
                "registration failed: " + why));
    }

    @Override
    public void onUnregistered(Context context, String instance) {
        PushPrefs.get(context).clearEndpoint();
        final Context app = context.getApplicationContext();
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> PushLog.recordRegistration(app,
                "unregistered by the distributor"));
    }
}
