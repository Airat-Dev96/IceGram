package org.icegram.messenger.icecore;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;

public final class IcecoreDirectNetwork {
    private IcecoreDirectNetwork() {}

    public static Network find(Context context) throws IOException {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (manager == null) throw new IOException("DIRECT_NETWORK_UNAVAILABLE");
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
            if (capabilities == null || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) continue;
            return network;
        }
        throw new IOException("DIRECT_NETWORK_UNAVAILABLE_OR_LOCKDOWN");
    }

    public static HttpURLConnection open(Network network, URL url) throws IOException {
        if (network == null) throw new IOException("DIRECT_NETWORK_UNAVAILABLE_OR_LOCKDOWN");
        return (HttpURLConnection) network.openConnection(url);
    }
}
