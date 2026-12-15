package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.ProxyInfo;
import android.os.Build;

import java.io.IOException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import okhttp3.CertificatePinner;
import okhttp3.Handshake;
import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Layer 24: Network Anti-Interception & Anti-MITM Shield.
 * - Blocks HTTP/HTTPS/SOCKS system proxies (Charles/Burp/Fiddler/mitmproxy)
 * - Blocks known packet-capture / MITM sniffer apps (HttpCanary/Reqable/PCAPdroid)
 * - Enforces system-only CA TrustManager & inspects peer X.509 chain for rogue MITM issuers
 * - Normal VPNs (WireGuard/Amnezia/VLESS) remain 100% functional.
 */
final class NetSecurityGuard {

    private static final String[] MITM_ISSUER_MARKERS = new String[]{
        StrVault.d(41216, new byte[]{9,55,56,33,46,90,-83,-5,-83,-72,-8}),
        StrVault.d(41245, new byte[]{23,-88,-80,-53}),
        StrVault.d(41274, new byte[]{-82,10,67,-69,-127,-55,-108}),
        StrVault.d(41303, new byte[]{-95,-34,-40,-106,120,-75,35}),
        StrVault.d(41332, new byte[]{-31,-94,-65,-111,-27,-84,24,68,-86,-113}),
        StrVault.d(41361, new byte[]{77,-87,82,-25,-11,95,95}),
        StrVault.d(41390, new byte[]{-82,-98,29,-105,69,-76,-83,59,-36}),
        StrVault.d(41419, new byte[]{60,-1,-55,-10,37,-27,-58,67,1,81,78,75,-126}),
        StrVault.d(41448, new byte[]{-17,68,-64,14,-22,-71,78,91,-11}),
        StrVault.d(41477, new byte[]{8,-16,82,103,32,40,125,-69,-53,93,-101,44}),
        StrVault.d(36379, new byte[]{68,-97,121,32,34,60,-26,14}),
        StrVault.d(40172, new byte[]{61,-87,-66,50,98,77,-78,56,28,-37,65}),
        StrVault.d(43965, new byte[]{-66,-111,-74,-1,63,41,-1,-115,45,-7,-66}),
        StrVault.d(47758, new byte[]{104,-12,102,52,1,44,36,-106,-29,-25,97,115}),
        StrVault.d(51551, new byte[]{-114,87,96,-56,66,-92,-57,-25,71,-106,-24,-5,115,38})
    };

    private static final String[] SNIFFER_PACKAGES = new String[]{
        StrVault.d(41728, new byte[]{120,-47,41,53,-84,38,-119,81,108,-14,-118,-7,-29,15,-16,26,24,121,75,13,37}),
        StrVault.d(41759, new byte[]{86,-50,-87,-4,-10,-43,103,71,-101,-75,98,-91,98,83,112,27,-23,-62,-21,-14,27,89,43,88,19,-40,39,-128,-42}),
        StrVault.d(41790, new byte[]{-42,-86,101,111,-34,74,-59,123,-40,-58,-30,-113,49,-72,-47,-54,-47,-104,43}),
        StrVault.d(41821, new byte[]{-43,122,74,83,73,-25,-65,-115,-19,24,-107,-112,-106,-61,-50,-95,-40,-107,54,-4,83,-107,-112,-98,-10,56,111,123}),
        StrVault.d(41852, new byte[]{-123,-94,-88,123,-55,-108,-58,21,-117,-47,-60,79,22,64,-73,-33,18,79,-5,-23,-26,100,-48,50,27}),
        StrVault.d(41883, new byte[]{-101,102,-92,-11,107,92,10,115,-84,104,-126,34,-15,1,-57,35,8,78,122,108,-70,-126,59,12,-29,41,-9,32,28,97,-11,-71,102,38,-83,45,-74,-120,3}),
        StrVault.d(41914, new byte[]{-82,15,51,50,47,52,-68,88,112,-78,63,-24,-88,114,48,20,127,-38,-51,34,-112,111,-109,59,-76}),
        StrVault.d(41945, new byte[]{-115,81,12,-29,71,107,123,-77,-13,30,-70,-2,107,-109,-89,69,-100,10,9,59,87,101,-94,59,25,-82,-18,23,-47}),
        StrVault.d(55344, new byte[]{67,11,81,112,35,18,6,125,-101,108,-27,-25,62,58,110,48,107,106,-42,76,75,74,116,-52,-65,92}),
        StrVault.d(59137, new byte[]{-127,10,-89,116,127,-95,-36,116,-58,-110,105,45,45,120,44,31,-74,-100,-36,69}),
        StrVault.d(62930, new byte[]{9,-104,126,92,100,-3,-38,-45,-106,-66,123,-47,112,54,41,108,-101,19,-4})
    };

    private static volatile SSLSocketFactory hardenedSslFactory;
    private static volatile X509TrustManager hardenedTrustManager;
    private static volatile long lastSnifferScanMs = 0L;
    private static volatile boolean cachedSnifferFound = false;

    private NetSecurityGuard() {}

    static boolean isSystemProxyActive(Context ctx) {
        try {
            String h1 = System.getProperty(StrVault.d(5544, new byte[]{106,105,121,-10,-17,-83,-122,45,-28,28,124,-102,17,-37}));
            String h2 = System.getProperty(StrVault.d(9127, new byte[]{-59,68,87,-65,62,-69,88,53,-119,-104,-19,13,-82,-118,-15}));
            String h3 = System.getProperty(StrVault.d(12710, new byte[]{-75,-55,-94,-113,28,-13,57,-99,51,44,-41,-18,107,-11}));
            if ((h1 != null && !h1.trim().isEmpty())
                    || (h2 != null && !h2.trim().isEmpty())
                    || (h3 != null && !h3.trim().isEmpty())) {
                return true;
            }
            Context appCtx = (ctx != null) ? ctx.getApplicationContext() : I0lO.getInstance();
            if (appCtx != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                ConnectivityManager cm = (ConnectivityManager) appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm != null) {
                    ProxyInfo pi = cm.getDefaultProxy();
                    if (pi != null && pi.getHost() != null && !pi.getHost().trim().isEmpty()) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    static boolean isSnifferAppInstalled(Context ctx) {
        long now = System.currentTimeMillis();
        if (now - lastSnifferScanMs < 15_000L) {
            return cachedSnifferFound;
        }
        lastSnifferScanMs = now;
        boolean found = false;
        try {
            Context appCtx = (ctx != null) ? ctx.getApplicationContext() : I0lO.getInstance();
            if (appCtx != null) {
                PackageManager pm = appCtx.getPackageManager();
                for (String pkg : SNIFFER_PACKAGES) {
                    try {
                        pm.getPackageInfo(pkg, 0);
                        found = true;
                        break;
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
        cachedSnifferFound = found;
        return found;
    }

    static void assertNetworkClean(Context ctx) throws IOException {
        if (isSystemProxyActive(ctx)) {
            throw new IOException(StrVault.d(16293, new byte[]{86,20,7,117,-64,-77,113,-39,-55,25,84,125,-53,-54,109,28,109}));
        }
        if (isSnifferAppInstalled(ctx)) {
            throw new IOException(StrVault.d(19876, new byte[]{41,-43,33,7,59,-78,-100,-63,-1,15,-13,-38,-82,-128,57,106,45,126,-78}));
        }
        if (!NativeGuard.isIntegrityOk() || SecurityShield.getIntegrityOffset() != 0) {
            throw new IOException(StrVault.d(23459, new byte[]{-98,-88,90,-89,-61,45,23,44,58,36,26,-12,-33,-13,-2,31,-95,-6,-3,-85,86}));
        }
    }

    static boolean isPeerChainClean(Certificate[] chain) {
        if (chain == null || chain.length == 0) return false;
        for (Certificate c : chain) {
            if (!(c instanceof X509Certificate)) continue;
            X509Certificate x = (X509Certificate) c;
            String issuer = (x.getIssuerX500Principal() != null)
                    ? x.getIssuerX500Principal().getName().toLowerCase(Locale.US)
                    : "";
            String subject = (x.getSubjectX500Principal() != null)
                    ? x.getSubjectX500Principal().getName().toLowerCase(Locale.US)
                    : "";
            for (String m : MITM_ISSUER_MARKERS) {
                if (issuer.contains(m) || subject.contains(m)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static synchronized void ensureSslInitialized() {
        if (hardenedSslFactory != null && hardenedTrustManager != null) return;
        try {
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init((KeyStore) null);
            X509TrustManager baseTm = null;
            TrustManager[] tms = tmf.getTrustManagers();
            if (tms != null) for (TrustManager tm : tms) {
                if (tm instanceof X509TrustManager) {
                    baseTm = (X509TrustManager) tm;
                    break;
                }
            }
            if (baseTm == null) return;
            final X509TrustManager delegate = baseTm;
            X509TrustManager guarded = new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                    delegate.checkClientTrusted(chain, authType);
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                    if (!isPeerChainClean(chain)) {
                        throw new CertificateException(StrVault.d(27042, new byte[]{86,56,-99,-13,-67,46,50,18,48,48,106,-33,-68,-85,83,35,-84,11}));
                    }
                    delegate.checkServerTrusted(chain, authType);
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return delegate.getAcceptedIssuers();
                }
            };
            SSLContext sc = SSLContext.getInstance(StrVault.d(30625, new byte[]{30,-106,120}));
            sc.init(null, new TrustManager[]{guarded}, null);
            hardenedTrustManager = guarded;
            hardenedSslFactory = sc.getSocketFactory();
        } catch (Throwable ignored) {}
    }

    static SSLSocketFactory getHardenedSslSocketFactory() {
        ensureSslInitialized();
        return hardenedSslFactory;
    }

    static X509TrustManager getHardenedTrustManager() {
        ensureSslInitialized();
        return hardenedTrustManager;
    }

    static void hardenHttpsConnection(HttpsURLConnection conn) {
        if (conn == null) return;
        SSLSocketFactory sf = getHardenedSslSocketFactory();
        if (sf != null) {
            conn.setSSLSocketFactory(sf);
        }
    }

    private static boolean isIpOrLocalHost(String host) {
        if (host == null || host.isEmpty()) return true;
        String h = host.trim().toLowerCase(Locale.US);
        if (StrVault.x(40395, new byte[]{18,-65,-33,105}, new byte[]{39,-108,9,76,-87}).equals(h) || h.contains(":")) return true;
        boolean allDigitsAndDots = true;
        for (int i = 0; i < h.length(); i++) {
            char c = h.charAt(i);
            if (!((c >= '0' && c <= '9') || c == '.')) {
                allDigitsAndDots = false;
                break;
            }
        }
        return allDigitsAndDots;
    }

    private static String extractHostFromUrlOrDomain(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        int schemeIdx = s.indexOf(StrVault.d(62644, new byte[]{11,114,118}));
        if (schemeIdx >= 0) {
            s = s.substring(schemeIdx + 3);
        }
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(0, slash);
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(0, colon);
        return s.trim().toLowerCase(Locale.US);
    }

    /**
     * v291 SSL CertificatePinner:
     * - Attaches ONLY to a permanent HTTPS domain (explicit slot 23 or permanent https:// API host),
     *   NEVER to temporary trycloudflare.com or raw HTTP IP:9999 so current connectivity stays unbroken.
     * - Always pins Let's Encrypt ISRG Root X1 CA (slot 22) + optional leaf pin (slot 24).
     */
    static CertificatePinner buildCertificatePinner() {
        try {
            String pinnedHost = extractHostFromUrlOrDomain(NativeGuard.getSecretSlot(23));
            if (pinnedHost.isEmpty()) {
                String apiHost = NativeGuard.getApiHost();
                if (apiHost != null && apiHost.trim().toLowerCase(Locale.US).startsWith(StrVault.k(301367041, 1079406690, new byte[]{-19,19,28,16,103,-44,-24,-54}))) {
                    String candidate = extractHostFromUrlOrDomain(apiHost);
                    if (!candidate.isEmpty()
                            && !isIpOrLocalHost(candidate)
                            && !candidate.equals(StrVault.k(742575118, 1834951764, new byte[]{-111,90,-67,-96,31,-78,-99,-15,114,-33,57,-60,-81,-112,-86,-121,42}))
                            && !candidate.endsWith(StrVault.d(25400, new byte[]{26,123,42,-59,-57,38,41,-56,36,23,125,40,101,6,-89,12,-125,-76}))) {
                        pinnedHost = candidate;
                    }
                }
            }
            if (pinnedHost.isEmpty() || isIpOrLocalHost(pinnedHost)) {
                return CertificatePinner.DEFAULT;
            }
            String isrgRootX1Pin = NativeGuard.getSecretSlot(22);
            if (isrgRootX1Pin == null || !isrgRootX1Pin.startsWith(StrVault.d(5289, new byte[]{39,-55,77,86,-29,-86,-105}))) {
                return CertificatePinner.DEFAULT;
            }
            CertificatePinner.Builder pb = new CertificatePinner.Builder();
            pb.add(pinnedHost, isrgRootX1Pin);
            pb.add(StrVault.x(32825, new byte[]{83,-49}) + pinnedHost, isrgRootX1Pin);
            String leafPin = NativeGuard.getSecretSlot(24);
            if (leafPin != null && leafPin.startsWith(StrVault.m(1079173282, new byte[]{37,64,60,31,110,-21,12})) && leafPin.length() >= 48) {
                pb.add(pinnedHost, leafPin);
                pb.add(StrVault.d(26238, new byte[]{72,-94}) + pinnedHost, leafPin);
            }
            return pb.build();
        } catch (Throwable ignored) {
            return CertificatePinner.DEFAULT;
        }
    }

    static Interceptor createAntiMitmInterceptor() {
        return new Interceptor() {
            @Override
            public Response intercept(Chain chain) throws IOException {
                assertNetworkClean(I0lO.getInstance());
                Request orig = chain.request();
                if (!orig.url().isHttps()) {
                    String allowedBase = NativeGuard.getApiHost();
                    String allowedHost = "";
                    if (allowedBase != null && !allowedBase.isEmpty()) {
                        String tmp = allowedBase.replace(StrVault.d(42058, new byte[]{41,-49,103,-22,-12,-95,-8,72}), "").replace(StrVault.d(45631, new byte[]{104,-19,-19,-83,-107,117,111}), "");
                        int slash = tmp.indexOf('/');
                        if (slash > 0) tmp = tmp.substring(0, slash);
                        int colon = tmp.indexOf(':');
                        if (colon > 0) tmp = tmp.substring(0, colon);
                        allowedHost = tmp.trim();
                    }
                    if (allowedHost.isEmpty() || !allowedHost.equalsIgnoreCase(orig.url().host())) {
                        throw new IOException(StrVault.d(49204, new byte[]{13,17,-102,-123,-42,4,-105,84,2,-90,121,116,100,-2,-98,-103,-66,-105,-37,-102,119,108}));
                    }
                }
                long ts = System.currentTimeMillis() / 1000L;
                String nonce = orig.header(StrVault.d(58113, new byte[]{118,-72,-114,50,-126,73,104,34,60,-74}));
                if (nonce == null || nonce.isEmpty()) {
                    nonce = Long.toHexString(ts ^ System.nanoTime());
                }
                SimpleDateFormat sdf = new SimpleDateFormat(StrVault.d(34208, new byte[]{61,2,-32,98,-126,-97,-52,-56,-91,-52}), Locale.US);
                sdf.setTimeZone(TimeZone.getTimeZone(StrVault.d(37791, new byte[]{-73,121,125})));
                String dayUtc = sdf.format(new Date(ts * 1000L));
                String sigPayload = orig.method() + StrVault.k(1098535870, 1571034283, new byte[]{-87}) + orig.url().encodedPath() + StrVault.m(1327585353, new byte[]{-96}) + ts + StrVault.m(1237729364, new byte[]{-77}) + nonce;
                String sig = O0Il.isLoaded() ? O0Il.m11(sigPayload, dayUtc) : "";

                Request.Builder rb = orig.newBuilder()
                        .header(StrVault.d(41374, new byte[]{-53,41,-95,125,35,-111,-17,18,7,100,-29,-127,-27}), StrVault.d(44957, new byte[]{103,-92,-65,127,22,-45,79,-49}))
                        .header(StrVault.d(58129, new byte[]{-17,92,-45,-15,77,-36,98}), String.valueOf(ts));
                if (sig != null && !sig.isEmpty()) {
                    rb.header(StrVault.d(58145, new byte[]{105,-117,68,120,17,81,86,35}), sig);
                }
                Response resp = chain.proceed(rb.build());
                Handshake hs = resp.handshake();
                if (hs != null) {
                    java.util.List<Certificate> peers = hs.peerCertificates();
                    if (!isPeerChainClean(peers.toArray(new Certificate[0]))) {
                        resp.close();
                        throw new IOException(StrVault.d(48540, new byte[]{3,107,-114,11,49,68,-89,-8,-86,82,18,-69,77,119,-69,-15,18,-103,-4,-30,-118,-21,112}));
                    }
                }
                return resp;
            }
        };
    }
}
