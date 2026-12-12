package de.famfeser.lyndrix.g0.items;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.provider.Settings;

/** Measured (not self-reported) connectivity, so "offline" runs are labelled by what the phone saw. */
final class NetworkState {

    final boolean offline;
    final String description;

    private NetworkState(boolean offline, String description) {
        this.offline = offline;
        this.description = description;
    }

    static NetworkState read(Context context) {
        boolean airplane = Settings.Global.getInt(context.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
        boolean internet = false;
        String transports = "none";
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm != null) {
            Network n = cm.getActiveNetwork();
            NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
            if (caps != null) {
                internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                StringBuilder t = new StringBuilder();
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    t.append("wifi ");
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    t.append("cellular ");
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    t.append("vpn ");
                }
                transports = t.length() == 0 ? "other" : t.toString().trim();
            }
        }
        boolean offline = !internet;
        return new NetworkState(offline, (offline ? "offline" : "online") + " (airplane_mode="
                + (airplane ? "on" : "off") + ", validated_internet=" + internet + ", transports=" + transports + ")");
    }
}
