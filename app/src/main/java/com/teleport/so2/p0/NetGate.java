package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public final class NetGate {

    private static final AtomicBoolean registered = new AtomicBoolean(false);
    private static final AtomicBoolean cachedOnline = new AtomicBoolean(true);
    private static final AtomicLong lastToastMs = new AtomicLong(0L);
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private NetGate() {}

    public static void init(Context ctx) {
        if (ctx == null) return;
        final Context appCtx = ctx.getApplicationContext();
        cachedOnline.set(querySystemOnline(appCtx));
        if (!registered.compareAndSet(false, true)) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    cachedOnline.set(querySystemOnline(appCtx));
                }

                @Override
                public void onLost(Network network) {
                    cachedOnline.set(querySystemOnline(appCtx));
                }

                @Override
                public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                    if (caps != null) {
                        boolean hasNet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
                        boolean notCaptive = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                                || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL);
                        boolean hasTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                                || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                                || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
                        cachedOnline.set(hasNet && notCaptive && hasTransport);
                    } else {
                        cachedOnline.set(querySystemOnline(appCtx));
                    }
                }
            };
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(cb);
            } else {
                NetworkRequest req = new NetworkRequest.Builder()
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .build();
                cm.registerNetworkCallback(req, cb);
            }
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    private static boolean querySystemOnline(Context ctx) {
        if (ctx == null) return false;
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network active = cm.getActiveNetwork();
                if (active == null) return false;
                NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                if (caps == null) return false;
                boolean hasNet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
                boolean notCaptive = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL);
                boolean hasTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                        || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                        || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
                return hasNet && notCaptive && hasTransport;
            } else {
                NetworkInfo ni = cm.getActiveNetworkInfo();
                return ni != null && ni.isConnected();
            }
        } catch (Throwable ignored) {
            return cachedOnline.get();
        }
    }

    static boolean isOnline(Context ctx) {
        Context appCtx = (ctx != null) ? ctx.getApplicationContext() : I0lO.getInstance();
        if (appCtx == null) return cachedOnline.get();
        boolean live = querySystemOnline(appCtx);
        cachedOnline.set(live);
        return live;
    }

    public static boolean requireOnline(Context ctx) {
        if (isOnline(ctx)) return true;
        final Context appCtx = (ctx != null) ? ctx.getApplicationContext() : I0lO.getInstance();
        long now = System.currentTimeMillis();
        long prev = lastToastMs.get();
        if (appCtx != null && (now - prev) >= 2200L && lastToastMs.compareAndSet(prev, now)) {
            mainHandler.post(() -> {
                try {
                    Toast.makeText(appCtx, StrVault.d(33280, new byte[]{122,74,-31,59,23,-22,-97,37,127,80,-32,-63,-120,-40,-120,-47,28,-60,110,78,78,-44,-121,79,-63,60,-101,42,-27,-10,-28,-108,-88,-38,-126,-69,-21,45,-58,120,7,7,10,82,72,125,-17,116,57,-1,-71,-20,35,-104,-11,-12,-87,67,-124,-90,-87,36,-70,-118,-87,-121,99,-15,15,-60,-51,-97,-32,-120,5,-23,-50,47,69,77,-63,-42,111,-69,-45,-117,3}), Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {}
            });
        }
        return false;
    }
}
