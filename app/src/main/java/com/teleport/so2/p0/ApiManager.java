package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.os.Build;
import android.util.Base64;

import org.json.JSONObject;

import java.io.IOException;
import java.net.ConnectException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NoRouteToHostException;
import java.net.Proxy;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.Dns;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class ApiManager {

    public static final boolean TEST_MODE = false;
    public static final int CLIENT_BUILD_VERSION = 403;

    private static final MediaType JSON_MEDIA_TYPE = MediaType.get(StrVault.d(10700, new byte[]{-15,-108,-84,49,61,107,-4,-35,-62,-31,36,76,-73,-100,-26,101,25,74,-48,84,18,76,4,72,-103,-79,64,120,-1,46,99}));
    private static final Pattern KEY_EXTRACT_PATTERN = Pattern.compile("((?:TP|TRIAL|UNLIM|PROMO)[A-Z0-9]*-[A-Z0-9]+(?:-[A-Z0-9]+)?(?:_[A-Z0-9]+)?)");
    private static final Pattern KEY_NO_DASH_PATTERN = Pattern.compile("^(TP(?:1H|1D|7D|14D|21D|30D|50D|60D|90D|999D|LIFE|BP)?|TRIAL|UNLIM)([A-Z]{3})([0-9]{6})$");

    private static final ExecutorService raceExecutor = Executors.newCachedThreadPool();

    private static final SecureRandom SECURE_RNG = new SecureRandom();

    private static String generateRequestNonce() {
        byte[] b = new byte[12];
        SECURE_RNG.nextBytes(b);
        StringBuilder sb = new StringBuilder(24);
        for (byte x : b) sb.append(String.format(Locale.US, StrVault.d(21449, new byte[]{-64,-118,-26,82}), x & 0xFF));
        return sb.toString();
    }

    private static boolean isLoopbackOrSpoofIp(InetAddress addr) {
        if (addr == null) return true;
        if (addr.isLoopbackAddress() || addr.isAnyLocalAddress() || addr.isLinkLocalAddress()) return true;
        String ip = addr.getHostAddress();
        return ip != null && (ip.startsWith(StrVault.d(25032, new byte[]{115,-63,-85,-126})) || ip.equals(StrVault.d(28615, new byte[]{-103,47,76,90,115,15,111})) || ip.equals(StrVault.d(32198, new byte[]{95,92,-54,-38,-61,-42,-50,116})) || ip.equals(StrVault.d(35781, new byte[]{110,69,-51})));
    }

    private static final Dns IPV4_FIRST_DNS = hostname -> {
        List<InetAddress> all = Dns.SYSTEM.lookup(hostname);
        List<InetAddress> v4 = new ArrayList<>();
        List<InetAddress> other = new ArrayList<>();
        for (InetAddress addr : all) {
            if (isLoopbackOrSpoofIp(addr)) {
                throw new UnknownHostException(StrVault.d(39364, new byte[]{-98,-42,-96,70,89,-24,-35,83,-83,21,95,45,30,-10,4,126,91,-122}));
            }
            if (addr instanceof Inet4Address) v4.add(addr);
            else other.add(addr);
        }
        v4.addAll(other);
        return v4;
    };

    private static OkHttpClient buildHardenedPrimaryClient() {
        OkHttpClient.Builder b = new OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY)
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(6, TimeUnit.SECONDS)
                .callTimeout(11, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .followRedirects(false)
                .followSslRedirects(false)
                .protocols(Collections.singletonList(Protocol.HTTP_1_1))
                .dns(IPV4_FIRST_DNS)
                .addInterceptor(NetSecurityGuard.createAntiMitmInterceptor());
        javax.net.ssl.SSLSocketFactory sf = NetSecurityGuard.getHardenedSslSocketFactory();
        javax.net.ssl.X509TrustManager tm = NetSecurityGuard.getHardenedTrustManager();
        if (sf != null && tm != null) {
            b.sslSocketFactory(sf, tm);
        }
        b.certificatePinner(NetSecurityGuard.buildCertificatePinner());
        return b.build();
    }

    private static final OkHttpClient PRIMARY_CLIENT = buildHardenedPrimaryClient();

    private static final OkHttpClient DIRECT_CLIENT = PRIMARY_CLIENT.newBuilder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .callTimeout(9, TimeUnit.SECONDS)
            .build();

    private static final OkHttpClient PULSE_CLIENT = PRIMARY_CLIENT.newBuilder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(3200, TimeUnit.MILLISECONDS)
            .readTimeout(3200, TimeUnit.MILLISECONDS)
            .writeTimeout(3200, TimeUnit.MILLISECONDS)
            .callTimeout(4000, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build();

    private static final Object ACTIVATE_LOCK = new Object();

    private static boolean probeEndpointWithClient(OkHttpClient client, String baseUrl) {
        if (baseUrl == null || baseUrl.isEmpty()) return false;
        try {
            Request req = new Request.Builder()
                    .url(baseUrl)
                    .get()
                    .header(StrVault.d(42947, new byte[]{-51,125,100,68,-20,87}), StrVault.d(46530, new byte[]{-18,-13,85,-39,121,25,-112,-112,-87,-42,-23,103,78,-103,-26,-82}))
                    .header(StrVault.d(50113, new byte[]{-106,-95,108,-67,-14,87,31,-5,14,-56,-121,23,75,112}), String.valueOf(CLIENT_BUILD_VERSION))
                    .header(StrVault.d(53696, new byte[]{119,45,-18,-5,-56,4,-126,-76,-82,124}), StrVault.d(57279, new byte[]{-30,-46,-2,-48,-50}))
                    .build();
            try (Response resp = client.newCall(req).execute()) {
                if (hasMitmResponseHeader(resp)) return false;
                int code = resp.code();
                return code >= 200 && code < 500;
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean probeEndpointOnce(String baseUrl) {
        return probeEndpointWithClient(PULSE_CLIENT, baseUrl);
    }

    /**
     * Read-only parallel GET discovery (v266):
     * Finds the fastest reachable endpoint WITHOUT sending any mutating POST requests in parallel.
     */
    private static String discoverWorkingBaseReadOnly(String skipBase, long totalWaitMs) {
        String cached = lastWorkingBase;
        if (cached != null && !cached.isEmpty() && !cached.equals(skipBase)) {
            return cached;
        }
        String[] endpoints = getApiEndpoints();
        if (endpoints.length == 0) {
            lastNetErrorCode = StrVault.x(29705, new byte[]{-53,121,-4,-103,15}, new byte[]{72,-20,-80,7,-57});
            return null;
        }
        List<String> targets = new ArrayList<>(endpoints.length);
        for (String ep : endpoints) {
            if (ep != null && !ep.isEmpty() && !ep.equals(skipBase)) {
                targets.add(ep);
            }
        }
        if (targets.isEmpty()) return null;

        OkHttpClient[] clients = new OkHttpClient[]{PULSE_CLIENT, DIRECT_CLIENT};
        for (int round = 0; round < clients.length; round++) {
            final OkHttpClient cli = clients[round];
            int lim = (round == 0) ? targets.size() : Math.min(4, targets.size());
            CompletionService<String> cs = new ExecutorCompletionService<>(raceExecutor);
            List<Future<String>> futures = new ArrayList<>(lim);
            for (int i = 0; i < lim; i++) {
                final String ep = targets.get(i);
                futures.add(cs.submit(() -> probeEndpointWithClient(cli, ep) ? ep : null));
            }
            long roundMs = (round == 0) ? totalWaitMs : Math.min(4000L, totalWaitMs);
            long deadline = System.currentTimeMillis() + roundMs;
            String winner = null;
            try {
                for (int i = 0; i < lim; i++) {
                    long rem = deadline - System.currentTimeMillis();
                    if (rem <= 0) break;
                    Future<String> f = cs.poll(rem, TimeUnit.MILLISECONDS);
                    if (f == null) break;
                    try {
                        String hit = f.get();
                        if (hit != null && !hit.isEmpty()) {
                            winner = hit;
                            break;
                        }
                    } catch (Throwable ignored) {}
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            } finally {
                for (Future<String> f : futures) {
                    try { f.cancel(true); } catch (Throwable ignored) {}
                }
            }
            if (winner != null) {
                lastWorkingBase = winner;
                return winner;
            }
        }
        return null;
    }

    /**
     * Strictly single-shot POST for mutating endpoints (/api/activate, cloud upload):
     * - NEVER races POSTs across multiple ports in parallel!
     * - Only retries once sequentially on a DIFFERENT endpoint if a pre-connect error proves
     *   the first request never reached the server.
     * - On post-connect timeout/IO error, marks "ambiguous":true so caller verifies read-only instead of double-activating!
     */
    private static final class HttpJsonResult {
        final String body;
        final String serverSigHeader;
        HttpJsonResult(String body, String serverSigHeader) {
            this.body = (body == null) ? "" : body;
            this.serverSigHeader = (serverSigHeader == null) ? "" : serverSigHeader;
        }
        static HttpJsonResult empty() { return new HttpJsonResult("", ""); }
        static HttpJsonResult offline(boolean ambiguous) {
            return new HttpJsonResult(
                ambiguous ? StrVault.m(1262794541, new byte[]{108,27,-76,92,6,70,-24,58,-91,-10,-12,-98,-61,117,-97,98,28,121,-102,53,23,59,99,-109,-124,-98,83,-37,-71,-122,34,-49,-5,36,17,105,-44,47,-60,-74,31,-23,-17,64,36,-109,72,-44})
                          : StrVault.m(355156677, new byte[]{-31,51,93,-96,-118,105,32,-69,-88,-119,-85,-88,-98,-101,44,-40,115,49,81,-118,122,127,55,-123,-16,54,123,-99,-9,-6,0}),
                ""
            );
        }
    }

    private static HttpJsonResult postSingleMutating(String path, String jsonBody) {
        String base = discoverWorkingBaseReadOnly(null, 6500L);
        if (base == null || base.isEmpty()) {
            return HttpJsonResult.offline(false);
        }
        String failedBase = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            String targetBase = (attempt == 0) ? base : discoverWorkingBaseReadOnly(failedBase, 4200L);
            if (targetBase == null || targetBase.isEmpty()) break;
            try {
                HttpJsonResult res = postJsonOkHttp(PRIMARY_CLIENT, targetBase + path, jsonBody);
                if (res != null && isValidJsonObject(res.body)) {
                    lastWorkingBase = targetBase;
                    return new HttpJsonResult(res.body.trim(), res.serverSigHeader);
                }
                return HttpJsonResult.offline(true);
            } catch (ConnectException | UnknownHostException | NoRouteToHostException preConnErr) {
                recordNetworkError(preConnErr);
                failedBase = targetBase;
                if (targetBase.equals(lastWorkingBase)) lastWorkingBase = null;
            } catch (Throwable t) {
                recordNetworkError(t);
                if (targetBase.equals(lastWorkingBase)) lastWorkingBase = null;
                return HttpJsonResult.offline(true);
            }
        }
        return HttpJsonResult.offline(false);
    }

    public static boolean pingServerReachable(android.content.Context ctx) {
        if (!NetGate.isOnline(ctx)) return false;
        try {
            NetSecurityGuard.assertNetworkClean(ctx);
        } catch (Throwable t) {
            return false;
        }
        String cached = lastWorkingBase;
        if (cached != null && !cached.isEmpty()) {
            if (probeEndpointOnce(cached)) return true;
        }
        String[] endpoints = getApiEndpoints();
        if (endpoints.length == 0) return false;
        int limit = Math.min(4, endpoints.length);
        CompletionService<String> cs = new ExecutorCompletionService<>(raceExecutor);
        List<Future<String>> futures = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            final String ep = endpoints[i];
            futures.add(cs.submit(() -> probeEndpointOnce(ep) ? ep : null));
        }
        boolean ok = false;
        long deadline = System.currentTimeMillis() + 4200L;
        try {
            for (int i = 0; i < limit; i++) {
                long rem = deadline - System.currentTimeMillis();
                if (rem <= 0) break;
                Future<String> f = cs.poll(rem, TimeUnit.MILLISECONDS);
                if (f == null) break;
                try {
                    String hit = f.get();
                    if (hit != null && !hit.isEmpty()) {
                        lastWorkingBase = hit;
                        ok = true;
                        break;
                    }
                } catch (Throwable ignored) {}
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } finally {
            for (Future<String> f : futures) {
                try { f.cancel(true); } catch (Throwable ignored) {}
            }
        }
        return ok;
    }

    private static volatile boolean sessionVerified = false;
    private static volatile String lastWorkingBase = null;
    private static volatile String lastNetErrorCode = StrVault.d(60862, new byte[]{-50,-58,-106,18,-78,-52,-48});
    private static volatile String lastIssuedNativeTicket = "";
    private static volatile long lastServerClockOffsetMs = 0L;
    private static volatile boolean hasServerClockOffset = false;
    public static String getLastIssuedNativeTicket() { return lastIssuedNativeTicket; }
    public static long getServerClockOffsetMs() { return lastServerClockOffsetMs; }
    public static boolean hasServerClockOffset() { return hasServerClockOffset; }
    private static void recordServerClockMs(long serverEpochMs) {
        if (serverEpochMs > 1_600_000_000_000L) {
            long offset = serverEpochMs - System.currentTimeMillis();
            if (Math.abs(offset) <= 86400_000L) {
                lastServerClockOffsetMs = offset;
                hasServerClockOffset = true;
            }
        }
    }

    private static String getBaseHost() {
        String h = NativeGuard.getApiHost();
        return (h != null && !h.isEmpty()) ? h : "";
    }

    private static String[] getApiEndpoints() {
        String base = getBaseHost();
        if (base.isEmpty()) return new String[0];
        return new String[]{
            base + NativeGuard.getSecretSlot(3),
            base + NativeGuard.getSecretSlot(4),
            base + NativeGuard.getSecretSlot(5),
            base + NativeGuard.getSecretSlot(6),
            base + NativeGuard.getSecretSlot(7),
            base + NativeGuard.getSecretSlot(8),
            base + NativeGuard.getSecretSlot(9),
            base
        };
    }

    private static String getClientSalt() {
        return NativeGuard.getClientSalt();
    }

    public static boolean isSessionVerified() {
        return sessionVerified;
    }

    public static void setSessionVerified(boolean verified) {
        sessionVerified = verified;
    }

    public static void invalidateSession() {
        sessionVerified = false;
    }

    public static String buildOfflineDiagnosticMessage() {
        String code = lastNetErrorCode == null ? StrVault.d(6445, new byte[]{119,0,66,11,32,34,-41}) : lastNetErrorCode;
        if (StrVault.d(10028, new byte[]{108,-37,-42,-108,-34,11,53,122,90,52}).equals(code)) {
            return StrVault.d(29928, new byte[]{82,38,-17,33,57,112,-126,64,-124,-119,-82,-36,-114,-14,-89,-63,27,70,-18,38,-30,-125,14,-60,33,-125,106,109,-51,-85,-115,43,-48,-58,-96,82,127,101,-116,28,47,33,84,-106,4,67,-36,89,-29,58,57,-76,120,-105,-22,-109,-106,-2,-11,-13,90,119,-10,53,-17,-6,9,54,8,102,-41,-124,42,-112,-42,108,-35,119,-25,127,67,79,-79,-68,-5,29,-2,-102,126,88,-60,76,23,107,117,-13,-56,-33,31,70,57,118,47,-37,-128,6,-102,30,113,-126,-100,77,-28,82,82,87,92,27,-101,90,127,-38,-23,-123,-19,-84,-15,58,-31,-60,-23});
        }
        if (StrVault.d(13611, new byte[]{89,85,-127,57,87,8,-32}).equals(code)) {
            return StrVault.d(29969, new byte[]{-43,-16,-79,-69,-13,-77,63,120,20,33,-85,-121,119,-46,4,8,98,49,-55,15,33,-107,-128,-90,-71,57,91,-117,12,-49,44,-28,28,-52,-55,76,-36,-47,73,-54,55,-43,94,-56,-123,-37,-82,-74,120,-73,7,17,91,94,112,-103,13,-29,-31,99,-20,98,-104,-78,-109,-43,-42,40,-69,113,-59,-55,-103,26,69,91,-1,-80,12,48,17,-106,85,-127,-112,29,-30,-24,41,38,3,-24,-81,-45,11,-103,-110,26,38,74,44,-101,-46,-84,-70,-88,44});
        }
        if (StrVault.d(17194, new byte[]{82,124,-6,-85,-128}).equals(code)) {
            return StrVault.d(30010, new byte[]{-79,121,90,-31,-92,73,-37,-126,37,8,-101,22,112,92,12,60,-88,109,-125,60,92,-96,-30,-25,-117,116,87,-75,-37,108,-20,-128,56,31,19,-43,50,54,70,-20,3,5,-72,93,-113,59,55,28,-17,76,-56,-101,115,-56,-32,118,72,-113,119,-105,-111,74,-37,-112,-74,110,92,45,4,51,-62,77,-120,91,97,41,-115,-59,105,110,95,-105,123,-115,55,-49,122,-70,72,74,117,47,119,-14,52,-46,-18,80,78,-12,-125,-80,121,81,88,121,3,-81,122,38,121,11,44,-125,61,-74,18,13,-56,-124,14,8,43,76});
        }
        if (StrVault.d(20777, new byte[]{-19,40,-104}).equals(code) || StrVault.d(24360, new byte[]{55,88,-110,-103,-101,-119,41,66}).equals(code)) {
            return StrVault.d(30051, new byte[]{119,117,-19,-5,108,29,86,63,-76,-78,-42,-86,-59,-59,127,88,-55,81,-29,17,-101,-30,-102,88,-22,-104,-83,-8,65,-105,-124,-61,36,45,-42,1,-60,-38,-83}) + code + StrVault.d(30092, new byte[]{-30,101,-65,37,-83,-34,42,-104,93,81,25,-61,2,-126,109,6,-113,-72,11,-47,-48,48,58,-99,26,110,116,-56,-116,-60,55,-121,111,-84,125,-102,-57,101,100,123,-13,84,-92,-58,35,90,-128,69,-74,-116,80,4,-30,-12,86,-16,-90,-67,108,58,-122,-81,77,82,-46,-78,-43,-112,19,-40,49,-103,-21,-33,-8});
        }
        return StrVault.d(30133, new byte[]{-73,-13,-78,80,7,-99,42,14,-31,51,115,84,18,-70,90,28,-10,62,-41,-75,-11,23,-108,-86,14,8,-9,-4,2,-52,65,-42,8,93,-43,-58,-117,-117,11,-118,55,-20,1,-101,90,-81,-105,-20,-101,-91,66,86,-118,-45,39}) + code + StrVault.d(30174, new byte[]{-29,-121,114,-11,-44,120,53,1,8,-42,91,-114,-9,-59,105,78,-102,96,-16,2,-105,-18,-100,-45,-85,14,69,-17,86,-117,-79,-25,124,45,-79,-118,-125,55,23,63,-125,-81,0,45,-57,-113,94,88,111,98,-101,26,-70,124,81,-71,-63,83,122,18,68,-109,67,17,79,-86,127,-57,-111,83,10});
    }

    private static String transliterateLookalikes(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case 'А': sb.append('A'); break;
                case 'В': sb.append('B'); break;
                case 'Е':
                case 'Ё': sb.append('E'); break;
                case 'І':
                case 'Ї': sb.append('I'); break;
                case 'К': sb.append('K'); break;
                case 'М': sb.append('M'); break;
                case 'Н': sb.append('H'); break;
                case 'О': sb.append('O'); break;
                case 'Р': sb.append('P'); break;
                case 'С': sb.append('C'); break;
                case 'Т': sb.append('T'); break;
                case 'У': sb.append('Y'); break;
                case 'Х': sb.append('X'); break;
                default: sb.append(c); break;
            }
        }
        return sb.toString();
    }

    public static String normalizeKeyInput(String rawKey) {
        if (rawKey == null) return "";
        String s = transliterateLookalikes(rawKey.toUpperCase(Locale.US).trim())
                .replace('\u2010', '-')
                .replace('\u2011', '-')
                .replace('\u2012', '-')
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .replace('\u2015', '-')
                .replace('\u2212', '-')
                .replace('\uFE58', '-')
                .replace('\uFE63', '-')
                .replace('\uFF0D', '-')
                .replaceAll("[\\u200B-\\u200D\\uFEFF\\u00A0]", "")
                .replaceAll(StrVault.d(27943, new byte[]{69,-82,53}), "");
        Matcher m = KEY_EXTRACT_PATTERN.matcher(s);
        if (m.find()) {
            return m.group(1);
        }
        Matcher noDash = KEY_NO_DASH_PATTERN.matcher(s);
        if (noDash.matches()) {
            return noDash.group(1) + StrVault.m(1232466532, new byte[]{99}) + noDash.group(2) + StrVault.k(12333890, 1049538421, new byte[]{-95}) + noDash.group(3);
        }
        return s;
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance(StrVault.d(31526, new byte[]{-98,124,-33,-68,77,-84,93}));
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format(StrVault.d(35109, new byte[]{9,-85,-72,-103}), b));
            }
            return sb.toString();
        } catch (Exception e) {
            return StrVault.d(38692, new byte[]{-102,-92,80,55,-125,-13,-91,-82,-92,-40,-122,-73});
        }
    }

    private static List<String> parseCandidates(String rawHwidInput) {
        Set<String> set = new LinkedHashSet<>();
        if (rawHwidInput != null) {
            String[] parts = rawHwidInput.split(StrVault.m(527889136, new byte[]{-95}));
            for (String p : parts) {
                String trimmed = p.trim().toLowerCase(Locale.US);
                if (!trimmed.isEmpty()) {
                    if (trimmed.contains(StrVault.m(89637546, new byte[]{74}))) {
                        String[] sub = trimmed.split(StrVault.d(42275, new byte[]{-4,74}));
                        for (String s : sub) {
                            if (s != null && s.trim().length() >= 6) {
                                set.add(s.trim().toLowerCase(Locale.US));
                            }
                        }
                    } else if (trimmed.length() >= 6) {
                        set.add(trimmed);
                    }
                }
            }
        }
        if (set.isEmpty()) {
            set.add(StrVault.d(45858, new byte[]{91,-76,-107,-17,-70,-52,45,-128,117,-69,-111,-38,-40,-46,115,-70}));
        }
        return new ArrayList<>(set);
    }

    private static boolean isResponseSuccess(JSONObject res) {
        if (res == null) return false;
        String status = res.optString(StrVault.d(49441, new byte[]{16,100,-61,66,-33,119}), "");
        boolean blocked = res.optBoolean(StrVault.d(53024, new byte[]{-62,118,21,-102,-63,104,-46}), false)
                || StrVault.d(56607, new byte[]{110,39,-26,49,-63,-17,-90}).equalsIgnoreCase(status)
                || StrVault.d(60190, new byte[]{106,86,13,-88,-122,35,-128}).equalsIgnoreCase(status)
                || StrVault.d(5773, new byte[]{35,-113,-34,24,-106,-18}).equalsIgnoreCase(status)
                || StrVault.d(9356, new byte[]{-66,-87,2,-67,-78,-62,30,-102,-8,-38,51,51,99,-36,-119}).equalsIgnoreCase(status);
        return (res.optBoolean(StrVault.d(12939, new byte[]{34,118}), false)
                || StrVault.d(16522, new byte[]{-63,-25}).equalsIgnoreCase(status)
                || StrVault.d(20105, new byte[]{118,77,-32,-119,86,46}).equalsIgnoreCase(status)
                || StrVault.d(23688, new byte[]{104,82,-61,-116,-3,-38,30}).equalsIgnoreCase(status)) && !blocked;
    }

    private static volatile String sWidevineSha256 = "";
    private static volatile String sRawAndroidId = "";
    private static volatile String sDeviceInfoTriplet = "";

    public static void setDeviceTelemetry(String widevineSha256, String rawAndroidId, String deviceInfo) {
        if (widevineSha256 != null) {
            String w = widevineSha256.trim().toLowerCase(Locale.US);
            if (w.length() == 64 && w.matches(StrVault.d(9578, new byte[]{73,66,116,48,46,-114,-85,70,20,-95,95,13,-67,34}))) {
                sWidevineSha256 = w;
            }
        }
        if (rawAndroidId != null && !rawAndroidId.trim().isEmpty()) {
            sRawAndroidId = rawAndroidId.trim().toLowerCase(Locale.US);
        }
        if (deviceInfo != null && !deviceInfo.trim().isEmpty()) {
            sDeviceInfoTriplet = deviceInfo.trim().toLowerCase(Locale.US);
        }
    }

    private static String resolveDeviceInfoTriplet() {
        String cached = sDeviceInfoTriplet;
        if (cached != null && !cached.isEmpty()) return cached;
        String b = (Build.BRAND != null ? Build.BRAND.trim() : "").replace('|', '_');
        String m = (Build.MODEL != null ? Build.MODEL.trim() : "").replace('|', '_');
        String h = (Build.HARDWARE != null ? Build.HARDWARE.trim() : "").replace('|', '_');
        return (b + "|" + m + "|" + h).toLowerCase(Locale.US);
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) return false;
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= (a.charAt(i) ^ b.charAt(i));
        }
        return diff == 0;
    }

    /**
     * v291 Strict Ed25519 Auth Response Verifier:
     * 1. Decodes sig_payload_b64 & 64-byte sig.
     * 2. Verifies Ed25519 signature using native-protected 32-byte raw public key (slot 21).
     * 3. Validates signed payload JSON claims: ok == true, blocked == false, nonce match,
     *    abs(now - ts) <= 300s, expires_at > now (or positive remaining_sec), key_hash == sha256(KEY.upper())[:32].
     */
    private static JSONObject verifyServerEd25519Response(String cleanKey, String expectedHwid, String sentNonce, String rawRespJson) {
        try {
            if (cleanKey == null || cleanKey.isEmpty()
                    || sentNonce == null || sentNonce.trim().length() < 16
                    || rawRespJson == null || rawRespJson.isEmpty()) {
                SafeDiagLogger.logAction(StrVault.d(11764, new byte[]{94,124,-43,61,118,-1,22,-6}), StrVault.m(1799363615, new byte[]{102,50,-126,26,115,-109,54,-47,-18,89,-93,107,59,37,-91,75,78,-53,116,99,110,43,-42,-101,-29,64,18,10,7,29,118,10,46,-120,-42,-49}));
                return null;
            }
            JSONObject resp = new JSONObject(rawRespJson);
            String sigAlg = resp.optString(StrVault.x(7354, new byte[]{-35,127,124}, new byte[]{88,-98,116,31}), "").trim();
            String sigPayloadB64 = resp.optString(StrVault.d(24596, new byte[]{90,-13,53,-115,-107,-102,47,124,79,83,107,-106,-51,79,-34}), "").trim();
            String sigB64 = resp.optString(StrVault.x(61854, new byte[]{57,77,121}), "").trim();
            if (!StrVault.x(2307, new byte[]{-127,-59,45}, new byte[]{-62,34,93,-47}).equalsIgnoreCase(sigAlg) || sigPayloadB64.isEmpty() || sigB64.isEmpty()) {
                SafeDiagLogger.logAction(StrVault.x(3881, new byte[]{-29,-123,-80,10}, new byte[]{-75,-115,60,-87}), StrVault.m(2033045915, new byte[]{90,-122,24,-12,124,21,93,-8,-57,27,38,57,-81,48,65,123,-27,87,-21,15,-28,-93,49,-31,-126,-109,108,-4,-123,-37,-44,79}));
                return null;
            }
            byte[] payloadBytes = Base64.decode(sigPayloadB64, Base64.DEFAULT);
            byte[] sigBytes = Base64.decode(sigB64, Base64.DEFAULT);
            if (payloadBytes == null || payloadBytes.length < 2 || sigBytes == null || sigBytes.length != 64) {
                SafeDiagLogger.logAction(StrVault.m(1955787627, new byte[]{5,63,32,-15,-127,-108,71,-30}), StrVault.x(61274, new byte[]{41,15,-85,-91,-52,-60,-99,64,-117,-99,88,5,-11,-47,-97,-66,-40,40}, new byte[]{3,11,-49,99,-78,81,-43,1,-92,107,110,-18,-3,-11,-124,-119,32,-105,111}));
                return null;
            }
            String pubB64 = NativeGuard.getSecretSlot(21);
            if (pubB64 == null || pubB64.trim().isEmpty()) {
                SafeDiagLogger.logAction(StrVault.m(426301490, new byte[]{102,-15,92,45,-13,119,57,-83}), StrVault.d(42133, new byte[]{-125,51,-103,-81,-40,4,52,46,26,-55,10,-14,-3,-30,100,-91,-94,-91,14,10,13,58,107,-85,-7,105,92,-83,-78,-87,-100,54,-16,42,-68}));
                return null;
            }
            byte[] pubRaw = Base64.decode(pubB64.trim(), Base64.DEFAULT);
            if (pubRaw == null || pubRaw.length != 32) {
                SafeDiagLogger.logAction(StrVault.k(507822000, 176082489, new byte[]{73,69,-83,-69,-50,4,103,-75}), StrVault.d(39478, new byte[]{61,60,19,-40,125,-7,-33,32,100,46,-72,-105,110,-72,100,96,-90,-14,-121,-35,-103,40,-122,101,38,-19,111,100,-47,-119,53}));
                return null;
            }
            if (!Ed25519Verifier.verify(pubRaw, payloadBytes, sigBytes)) {
                SafeDiagLogger.logAction(StrVault.d(17128, new byte[]{29,-17,52,39,76,85,121,120}), StrVault.d(6025, new byte[]{-28,82,-101,-122,8,104,-81,-37,0,59,-40,-77,-72,-6,-121,-115,127,80,76,-43,-46,94,117,-65,39,-72,-98,-38,-42,-32,35,-9,-11,27,-3}));
                return null;
            }

            JSONObject sp = new JSONObject(new String(payloadBytes, StandardCharsets.UTF_8));
            if (!sp.optBoolean(StrVault.m(1985719861, new byte[]{44,95}), false)) {
                SafeDiagLogger.logAction(StrVault.d(10461, new byte[]{78,-5,-69,-17,-89,52,68,46}), StrVault.x(52441, new byte[]{77,17,-84,42,12,-92,-19,-100,-23,-78,40,-58,56}, new byte[]{-70,-13,-101,63,-25,123,90,75,3,89,-54,28,-75,25}));
                return null;
            }
            if (sp.optBoolean(StrVault.x(57419, new byte[]{98,53,-80}, new byte[]{-62,91,80,89}), false)) {
                SafeDiagLogger.logAction(StrVault.m(2068295038, new byte[]{-117,8,-38,-45,-33,57,93,-69}), StrVault.m(870279993, new byte[]{-85,75,-6,47,-39,-33,69,-35,-16,-96,25,79,-33,8,46,86,-95,-98,71,-41,-117,-29,83,127,49,84,91,13,-73,65,-51,105}));
                return null;
            }
            String spStatus = sp.optString(StrVault.m(1053202490, new byte[]{-15,81,15,-79,80,-77}), "").trim().toLowerCase(Locale.US);
            if (StrVault.x(22221, new byte[]{73,49,35}, new byte[]{20,-44,87,-25}).equals(spStatus) || StrVault.k(1548559029, 1077440216, new byte[]{-6,122,-71,-118,-83,-38}).equals(spStatus) || StrVault.k(363317089, 283678534, new byte[]{79,43,59,18,-28,-81,47}).equals(spStatus)
                    || StrVault.k(2048987314, 1207004953, new byte[]{72,40,81,-29,-49,-47,-124,-72,47,97,-4,67,-86,45,-90}).equals(spStatus) || StrVault.d(13401, new byte[]{33,-127,110,-120,39,81,10}).equals(spStatus) || StrVault.m(586662074, new byte[]{80,30,-18,50,-50}).equals(spStatus)) {
                SafeDiagLogger.logAction(StrVault.k(982764004, 939310907, new byte[]{31,6,96,18,62,100,57,45}), StrVault.d(34049, new byte[]{-102,98,-6,-11,-82,5,-68,-62,-29,-47,113,16,98,77,-79,97,-14,37,-18,33,-64,-14,79,-75,55,-90,92,-114,9,-37,29,91,126}) + spStatus);
                return null;
            }
            String spNonce = sp.optString(StrVault.k(1709213869, 436588591, new byte[]{116,14,94,-58,90}), "").trim();
            if (spNonce.isEmpty() || !constantTimeEquals(sentNonce.trim(), spNonce)) {
                SafeDiagLogger.logAction(StrVault.d(55538, new byte[]{-5,2,-50,31,-67,28,42,-18}), StrVault.x(5789, new byte[]{2,-20,-49,-69,-27,56,59,71,27,-59,-46,47,-71,-82,41}, new byte[]{-122,-40,47,76,33,-70,-4,-109,26,-64,60,109,67,-24,-70,31}));
                return null;
            }
            String spHwid = sp.optString(StrVault.k(604741896, 1087327475, new byte[]{46,100,-29,-102}), "").trim().toLowerCase(Locale.US);
            if (!spHwid.isEmpty()) {
                String expH = (expectedHwid != null) ? expectedHwid.trim().toLowerCase(Locale.US) : "";
                boolean hwidMatch = (!expH.isEmpty() && constantTimeEquals(spHwid, expH))
                        || (!sWidevineSha256.isEmpty() && constantTimeEquals(spHwid, sWidevineSha256))
                        || (!sRawAndroidId.isEmpty() && constantTimeEquals(spHwid, sRawAndroidId));
                if (!hwidMatch) {
                    SafeDiagLogger.logAction(StrVault.k(1110986510, 22198885, new byte[]{-95,-9,-101,50,-42,-47,54,-104}), StrVault.k(1941979718, 259920060, new byte[]{-55,-76,-8,47,26,-113,86,60,-102,-124,-118,-18,-106,-38,98,-67,-126,-55,29,46,-15,52,-59,-55,86,-86,-80,93,76,-108}));
                    return null;
                }
            }
            long nowSec = System.currentTimeMillis() / 1000L;
            long ts = sp.optLong(StrVault.d(63128, new byte[]{56,99}), 0L);
            if (ts <= 0L || Math.abs(nowSec - ts) > 1800L) {
                SafeDiagLogger.logAction(StrVault.x(27630, new byte[]{6,75,99,83}, new byte[]{8,103,-3,37}), StrVault.d(54453, new byte[]{-38,-18,19,109,-45,-125,-80,58,104,54,-95,-52,-30,-104,-30,-99,101,-6,21,10,-102,108,7,117,19,65}) + (nowSec - ts) + "s");
                return null;
            }
            recordServerClockMs(ts * 1000L);

            long expiresAt = sp.optLong(StrVault.k(1728421397, 2034419456, new byte[]{3,40,78,18,19,-41,85,-104,-49,-55}), 0L);
            long remainingSec = sp.optLong(StrVault.d(39404, new byte[]{-32,-123,-28,14,94,107,-27,47,-81,14,107,52,-122}), 0L);
            if (expiresAt > 0L) {
                if (expiresAt <= ts) {
                    SafeDiagLogger.logAction(StrVault.m(1047906233, new byte[]{72,-81,62,-47,111,-116,-118,-32}), StrVault.x(35594, new byte[]{51,24,33,-24,65,14,-52,24,-1,-85,-33,-83,122,-55,25,94,-116}, new byte[]{-90,54,7,-124,5,13,111,16,-73,99,-81,-100,113,-3,113,107,-32,87}));
                    return null;
                }
            } else if (remainingSec <= 0L) {
                SafeDiagLogger.logAction(StrVault.m(1394608307, new byte[]{-25,98,-3,-55,-18,60,18,98}), StrVault.m(302447807, new byte[]{42,24,-99,103,77,105,87,39,-94,117,-27,-74,11,21,95,-106,-76,0,66,43,50,-40,108,-45,28,-74,121,34,-15,42,91,-92,64,98,55}));
                return null;
            }

            String expectedKeyHash = sha256(cleanKey.toUpperCase(Locale.US));
            if (expectedKeyHash.length() >= 32) {
                expectedKeyHash = expectedKeyHash.substring(0, 32).toLowerCase(Locale.US);
            }
            String spKeyHash = sp.optString(StrVault.x(61782, new byte[]{5,-109,-122,-106}, new byte[]{44,-60,-126,36}), "").trim().toLowerCase(Locale.US);
            if (spKeyHash.length() != 32 || !constantTimeEquals(expectedKeyHash, spKeyHash)) {
                SafeDiagLogger.logAction(StrVault.d(1750, new byte[]{92,118,-106,100,-79,-34,104,-90}), StrVault.m(163701794, new byte[]{54,-20,10,40,-65,-14,88,-84,-10,-24,-36,-53,5,110,3,-91,72,98,-110,63,68,66,3,84,-6,54,-51,-28,-57,117,5,105,-48,-126}));
                return null;
            }
            return sp;
        } catch (Throwable t) {
            SafeDiagLogger.logAction(StrVault.k(75527384, 158853220, new byte[]{-64,-21,-126,74,113,-4,-75,0}), StrVault.x(63105, new byte[]{124,-119,104,-40,41,26,42,63,-89,31,35,-19,28,75,-56,115,-117,8,92,-8}, new byte[]{-36,-73,-85,73,-74,80,-39,-9,-99,-100,65,-97,42,61,6,3,-89,21,-1,-66}));
            return null;
        }
    }

    private static JSONObject buildAuthPayload(String action, String cleanKey, String hwid, String cleanNick) throws Exception {
        return buildAuthPayload(action, cleanKey, hwid, cleanNick, true);
    }

    private static JSONObject buildAuthPayload(String action, String cleanKey, String hwid, String cleanNick, boolean preferRawAndroidId) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put(StrVault.d(27271, new byte[]{114,125,-33,107,-2,-52}), action);
        payload.put(StrVault.d(30854, new byte[]{20,-46,-4}), cleanKey);
        payload.put(StrVault.d(34437, new byte[]{6,-14,7,-112,-53,-86,80,-79,-72,88,22}), cleanKey);
        String rawAid = sRawAndroidId;
        String effectiveAndroidId = (preferRawAndroidId && rawAid != null && !rawAid.isEmpty()) ? rawAid : hwid;
        payload.put(StrVault.d(38020, new byte[]{120,40,108,39,112,57,62,53,-117,52}), effectiveAndroidId);
        payload.put(StrVault.d(41603, new byte[]{78,16,-2,127}), hwid);
        payload.put(StrVault.d(45186, new byte[]{-15,30,-29,-19,21,120,66,-118,13}), hwid);
        String wv = sWidevineSha256;
        if (wv != null && wv.length() == 64) {
            payload.put(StrVault.d(54156, new byte[]{-90,-60,121,98,30,-119,120,-101,-65,3,75}), wv);
        }
        String devInfo = resolveDeviceInfoTriplet();
        if (devInfo != null && !devInfo.isEmpty()) {
            payload.put(StrVault.d(14387, new byte[]{106,63,-36,-29,55,112,3,-18,104,11,-122}), devInfo);
        }
        if (cleanNick != null) {
            payload.put(StrVault.d(48769, new byte[]{71,1,32,-19,-4,-77,-95,80}), cleanNick);
            payload.put(StrVault.d(52352, new byte[]{-93,54,12,-54,-11,-17,-78,-111}), cleanNick);
        }
        String nonce = O0Il.isLoaded() ? O0Il.m35(cleanKey, hwid) : "";
        if (nonce == null || nonce.isEmpty()) nonce = generateRequestNonce();
        long clientTs = System.currentTimeMillis() / 1000L;
        payload.put(StrVault.d(57889, new byte[]{29,93,-18,-44,-37,73,109,-85,68,113,-43,-109}), nonce);
        payload.put(StrVault.d(7300, new byte[]{23,-3,-46,26,126}), nonce);
        payload.put(StrVault.d(55935, new byte[]{108,-13,-43,-123,-92,-12,-104,33,-62}), clientTs);
        payload.put("ts", clientTs);
        payload.put(StrVault.d(59518, new byte[]{42,-77,-71,-70,-69,55,54,21,22,-84,126,97,-52}), CLIENT_BUILD_VERSION);
        payload.put(StrVault.d(5101, new byte[]{-46,-85,124,17}), sha256(cleanKey + StrVault.k(1213179079, 2029748334, new byte[]{34}) + hwid + StrVault.m(715549378, new byte[]{117}) + CLIENT_BUILD_VERSION + StrVault.m(1829043850, new byte[]{-85}) + getClientSalt()));
        return payload;
    }

    private static void applySignedClaimsToResponse(JSONObject outRes, JSONObject signedPayload, String fallbackHwid) throws Exception {
        if (outRes == null || signedPayload == null) return;
        outRes.put(StrVault.k(258179324, 2067311200, new byte[]{-9,97}), true);
        outRes.put(StrVault.d(36101, new byte[]{-85,118,83,-87,-117,46,-107}), false);
        outRes.put(StrVault.k(1925477452, 329964080, new byte[]{-108,98,96,60,14,-72}), signedPayload.optString(StrVault.k(1998961908, 1858239912, new byte[]{2,101,-63,89,-2,12}), StrVault.k(1843518704, 904730135, new byte[]{42,43})));
        if (signedPayload.has(StrVault.d(45822, new byte[]{61,112,-81,57,-111,115,-40,9,-11,60}))) {
            outRes.put(StrVault.m(1808126174, new byte[]{-73,56,-33,47,-75,53,-95,-2,-7,-98}), signedPayload.optLong(StrVault.x(20425, new byte[]{-57,-20,-72,81,121}, new byte[]{-123,-91,80,104,35})));
        }
        if (signedPayload.has(StrVault.m(1318950732, new byte[]{-118,-114,60,110,-49,-14,-108,-121,-33,4,-3,-49,-96}))) {
            outRes.put(StrVault.d(45795, new byte[]{33,91,-112,68,79,50,103,16,-70,-76,78,112,53}), signedPayload.optLong(StrVault.x(21087, new byte[]{-31,99,-102,-56,-107,45}, new byte[]{47,-51,22,76,-91,28,55})));
        }
        if (signedPayload.has(StrVault.d(36467, new byte[]{22,-123,-24,10,-96,-110,-6,-43,95}))) {
            outRes.put(StrVault.d(15272, new byte[]{-19,12,100,-110,-1,-20,105,101,-9}), signedPayload.optBoolean(StrVault.m(552989327, new byte[]{-7,-75,-23,60,63,-44,-78,69,48}), false));
        }
        if (signedPayload.has(StrVault.x(55262, new byte[]{97,64}))) {
            outRes.put(StrVault.m(1467527093, new byte[]{58,14,99,27,54,-7,-43,-30,108}), signedPayload.optLong(StrVault.k(1443923050, 574623040, new byte[]{23,41})));
        }
        String signedHwid = signedPayload.optString(StrVault.d(15409, new byte[]{-123,-40,-21,50}), "").trim();
        if (!signedHwid.isEmpty()) {
            outRes.put(StrVault.m(677534721, new byte[]{-110,-46,-15,85,-64,-34,-53,-8,43,37,-126,119}), signedHwid);
        } else if (!outRes.has(StrVault.x(10659, new byte[]{25,84,107,-92,31,-49}, new byte[]{15,-40,-87,-42,52,76})) && fallbackHwid != null && !fallbackHwid.isEmpty()) {
            outRes.put(StrVault.x(53739, new byte[]{65,-80,89,-55,-88,6}, new byte[]{-80,-81,29,-96,73,-30}), fallbackHwid);
        }
    }

    private static JSONObject verifyAndSealInNative(String cleanKey, String hwid, JSONObject sentPayload, HttpJsonResult httpRes) {
        if (!O0Il.isLoaded() || httpRes == null || httpRes.body == null || httpRes.body.isEmpty()) return null;
        String rawRespJson = httpRes.body;
        String sentNonce = sentPayload != null ? sentPayload.optString(StrVault.d(57889, new byte[]{29,93,-18,-44,-37,73,109,-85,68,113,-43,-109}), "") : "";
        // v295 MANDATORY cryptographic Ed25519 signature + signed claims (nonce, hwid, ts, expiry, key_hash) BEFORE native seal!
        JSONObject signedPayload = verifyServerEd25519Response(cleanKey, hwid, sentNonce, rawRespJson);
        if (signedPayload == null) {
            return null;
        }
        String tkt = O0Il.m36(cleanKey, hwid, sentNonce, rawRespJson, httpRes.serverSigHeader);
        if (tkt != null && tkt.startsWith(StrVault.d(53761, new byte[]{-125,-4,93,-22,88,85,-54,19}))) {
            lastIssuedNativeTicket = tkt;
            ServerPulseGuard.markReachableFromAuth();
            return signedPayload;
        }
        return null;
    }

    private static boolean isKeyWideTerminalStatus(String status) {
        return StrVault.x(54104, new byte[]{117,43,4}, new byte[]{-69,14,8,-67}).equalsIgnoreCase(status)
                || StrVault.m(1715065427, new byte[]{109,-63,102,-81,38,-23}).equalsIgnoreCase(status);
    }

    private static String tryReadOnlyVerifyCandidate(String cleanKey, String candidateHwid, boolean preferRawAndroidId) {
        try {
            JSONObject vPayload = buildAuthPayload(StrVault.d(45743, new byte[]{-33,-48,28,28,-122,80}), cleanKey, candidateHwid, null, preferRawAndroidId);
            HttpJsonResult vHttp = postSingleMutating(NativeGuard.getSecretSlot(11), vPayload.toString());
            String vRaw = (vHttp != null) ? vHttp.body : "";
            if (vRaw == null || vRaw.isEmpty() || vRaw.contains(StrVault.d(30090, new byte[]{-59,124,-15,41,-91,126,33,124,-9}))) {
                return null;
            }
            JSONObject vRes = new JSONObject(vRaw);
            JSONObject signedClaims = isResponseSuccess(vRes) ? verifyAndSealInNative(cleanKey, candidateHwid, vPayload, vHttp) : null;
            if (signedClaims != null
                    && O0Il.m16()
                    && ((O0Il.m23() & 0x1FF) == 0x1FF)) {
                sessionVerified = true;
                applySignedClaimsToResponse(vRes, signedClaims, candidateHwid);
                vRes.put(StrVault.d(50864, new byte[]{27,-56,126,-55,-55,50,83,-13,-17,121,46,-94,-17,61}), lastIssuedNativeTicket);
                return vRes.toString();
            }
            String st = vRes.optString(StrVault.d(21594, new byte[]{24,-26,115,95,-73,-30}), "");
            // Only abort across all candidates on key-wide expired/banned (NOT "blocked", which may be HWID mismatch!)
            if ("not_activated".equalsIgnoreCase(st)) {
                return "__NOT_ACTIVATED__";
            }
            if (isKeyWideTerminalStatus(st)) {
                return vRaw;
            }
        } catch (Exception ignored) {}
        return null;
    }

    public static String activateLicense(String key, String androidId, String nickname) {
        synchronized (ACTIVATE_LOCK) {
            try {
                String cleanKey = normalizeKeyInput(key);
                String cleanNick = (nickname == null || nickname.trim().isEmpty()) ? StrVault.k(502720784, 9598256, new byte[]{42,62,86,-28}) : nickname.trim();
                List<String> candidates = parseCandidates(androidId);
                String firstHwid = candidates.get(0);

                // Step 1 (v266): Discover fastest endpoint via read-only GET (zero parallel POSTs!)
                String workingBase = discoverWorkingBaseReadOnly(null, 6500L);
                if (workingBase == null) {
                    JSONObject off = new JSONObject();
                    off.put(StrVault.x(36011, new byte[]{41,-68,39}, new byte[]{-127,-111,100}), StrVault.x(41750, new byte[]{-8,80,11}, new byte[]{-22,33,111,-84}));
                    off.put(StrVault.k(2048062358, 1107945827, new byte[]{-38,-101}), false);
                    off.put(StrVault.m(1105143451, new byte[]{10,-49,90,0,-40,-58,100}), false);
                    off.put(StrVault.d(12003, new byte[]{66,-1,-34,-114,27,115,7}), buildOfflineDiagnosticMessage());
                    return off.toString();
                }

                // Step 2 (v269): Read-only /api/verify pre-check across ALL device HWID candidates (0 extra activations!).
                // Matches keys bound to canonical DRM HWID, no-DRM HWID, ANDROID_ID, or legacy format BEFORE activating!
                int verifyLimit = Math.min(candidates.size(), 6);
                for (int i = 0; i < verifyLimit; i++) {
                    String cand = candidates.get(i);
                    String preVerified = tryReadOnlyVerifyCandidate(cleanKey, cand, i == 0);
                    if ("__NOT_ACTIVATED__".equals(preVerified)) {
                        break;
                    }
                    if (preVerified != null) {
                        SafeDiagLogger.logAction(StrVault.d(31902, new byte[]{94,-84,35,52}), StrVault.x(30903, new byte[]{-91,-109,-122,13,50,68,77,-76,-30,110,-39,-20,73,-91,-109,-64,62,10,91,28}, new byte[]{-62,15,108,-29,-38,-91,-50,-84,-82,-22,-78,-72,74,-55,76,89,-51,-36,53,94,91}) + i + "/" + verifyLimit);
                        return preVerified;
                    }
                }

                // Step 3 (v266): Strictly ONE single-shot POST /api/activate on canonical HWID ONLY!
                // Never races parallel POSTs across 8 ports and never loops /api/activate across secondary HWIDs!
                JSONObject firstPayload = buildAuthPayload(StrVault.d(36921, new byte[]{-91,110,51,54,-109,24,47,109}), cleanKey, firstHwid, cleanNick);
                HttpJsonResult firstHttp = postSingleMutating(NativeGuard.getSecretSlot(10), firstPayload.toString());
                String firstRaw = (firstHttp != null) ? firstHttp.body : "";

                if (firstRaw == null || firstRaw.isEmpty() || firstRaw.contains(StrVault.d(2993, new byte[]{14,80,-38,24,-42,101,-54,103,25}))) {
                    if (firstRaw != null && firstRaw.contains(StrVault.x(48404, new byte[]{23,-10,37,56,95,-13,-11,-29}, new byte[]{-118,33,111,-96,-14,-52,-58,-48}))) {
                        String afterTimeout = tryReadOnlyVerifyCandidate(cleanKey, firstHwid, true);
                        if (afterTimeout != null && !"__NOT_ACTIVATED__".equals(afterTimeout)) {
                            SafeDiagLogger.logAction(StrVault.k(225393807, 895678879, new byte[]{99,85,-10,113}), StrVault.d(3546, new byte[]{93,-128,84,-41,-52,65,-73,114,87,84,31,37,-103,0,-47,-5,-93,-112,68,-74,-24,-44,80,-80,46,0,74,68,122,-19,-49,-102,-63,97,-65,-122,2,-73,-127,-21,-15,-46,-67,98,64,-76,-11,4,97,22,-68,-21,-30,95,78}));
                            return afterTimeout;
                        }
                    }
                    JSONObject off = new JSONObject();
                    off.put(StrVault.m(1585998798, new byte[]{8,-28,-19,-40,-91,-112}), StrVault.k(1441160192, 478693130, new byte[]{-27,-73,-69,16,36,-89,-78}));
                    off.put(StrVault.k(1243232087, 720523380, new byte[]{46,56}), false);
                    off.put(StrVault.m(1823367317, new byte[]{15,35,73,12,-93,-49,37}), false);
                    off.put(StrVault.k(1791336120, 1241947163, new byte[]{-24,12,94,74,-66,-71,15}), buildOfflineDiagnosticMessage());
                    return off.toString();
                }

                String lastRawResponse = firstRaw;
                try {
                    JSONObject firstRes = new JSONObject(firstRaw);
                    JSONObject signedClaims = isResponseSuccess(firstRes) ? verifyAndSealInNative(cleanKey, firstHwid, firstPayload, firstHttp) : null;
                    if (signedClaims != null
                            && O0Il.m16()
                            && ((O0Il.m23() & 0x1FF) == 0x1FF)) {
                        sessionVerified = true;
                        applySignedClaimsToResponse(firstRes, signedClaims, firstHwid);
                        firstRes.put(StrVault.d(28921, new byte[]{-1,-2,-48,-29,23,-70,80,51,6,-29,-27,10,-114,113}), lastIssuedNativeTicket);
                        SafeDiagLogger.logAction(StrVault.d(17701, new byte[]{105,-34,-10,101}), StrVault.m(510992291, new byte[]{-75,54,-26,35,-46,57,-93,51,110,94,106,78,5,7,118,-40,-51,54,96,-4,98,10,76,-111,-25,39,8,80,-61,67,-9,69,-21,126,62,13,-93,-74,100,112,0,4,-124,-128,124,18,-59,38}));
                        return firstRes.toString();
                    }
                    String st = firstRes.optString(StrVault.d(34334, new byte[]{52,119,-54,70,9,-96}), "");
                    if (isKeyWideTerminalStatus(st)) {
                        return firstRaw;
                    }
                    if (isResponseSuccess(firstRes)) {
                        return StrVault.x(7235, new byte[]{-3,-100,-114,-12,60,-89,-97,-38,-76,-38,-16,-36,-6,-107,-33,94,67,-35,-59,40,-108,-10,120,61,40,-125,-107,44,-12,25,-97,-96,-125,-108,9,49,67,-110,18,-92,-46,56,-84,76,27,-112,68,-55,-63,-49,113,-8,125,41,-14,47,-32,1,-87,35,-27,30,-66,-52,92,27,14,90,-126,28}, new byte[]{98,-50,-33,92,13,98,-51,105,117,-74,13,6,-62,-89,-86,-107,-108,5,78,50,-6,-20,51,-29,22,-9,59,78,-71,-84,-59,30,107,85,114,-63,103,-127,-27,-10,-122,-65,23,-42,42,-76,-109,-63,-17,124,-99,7,-115,-33,-96,-21,-125,-78,-78,113,33,-30,-61,22,-125,67,45,72,14,55});
                    }
                } catch (Exception ignored) {}

                return lastRawResponse;
            } catch (Exception e) {
                return StrVault.m(808702059, new byte[]{98,-113,-74,-52,-97,125,61,-79,111,25,-79,32,-100,-15,-78,-112,-48,79,5,-78,-48,15,-6,23,-89,18,109,-74,97,97,84,-16,-27,106,12,-16,-91,69,-40,-6,75,-116,-101,-102,-33,46,110,-72,-90,-37,-65,-38,71,65,1,-12,34,-49}) + buildOfflineDiagnosticMessage().replace("\"", "'") + StrVault.x(20500, new byte[]{-31,-33});
            }
        }
    }

    public static String verifyLicense(String key, String androidId) {
        try {
            String cleanKey = normalizeKeyInput(key);
            if (cleanKey.length() < 4) {
                sessionVerified = false;
                return StrVault.d(30215, new byte[]{113,-121,-110,-74,113,25,45,43,-103,-53,-84,22,122,-64,-127,-8,-86,19,-99,-33,-119,-111,-61,-9,-33,59,13,56,-25,27,53,69,-8,-38,-48,-1,58,116,73,-21,-5,71,106,102,-115,123,-17,-116,-45,65,-60,-89,69,-26,60,23,-21,-35,-23,-118,-96,-86,42,8,77,82,28,-50,107,35,-12,33,-123,-65,-102,74,61,37,-13,18,-99,72,11,-75,52,-108,-117,100,-47,-7,-65,88,-78,28,-43,-59,-6,-40,-111,31,-16,-38,124,-18});
            }

            List<String> candidates = parseCandidates(androidId);
            String firstHwid = candidates.get(0);
            if (discoverWorkingBaseReadOnly(null, 6500L) == null) {
                return "{\"status\":\"offline\",\"ok\":false,\"blocked\":false,\"message\":\"Ожидание связи с сервером\"}";
            }
            JSONObject firstPayload = buildAuthPayload(StrVault.d(18761, new byte[]{-72,-70,18,-48,0,45}), cleanKey, firstHwid, null);
            HttpJsonResult firstHttp = postSingleMutating(NativeGuard.getSecretSlot(11), firstPayload.toString());
            String firstRaw = (firstHttp != null) ? firstHttp.body : "";

            if (firstRaw == null || firstRaw.isEmpty() || firstRaw.contains(StrVault.d(22344, new byte[]{115,89,-6,-1,82,-48,88,101,93}))) {
                return StrVault.d(30256, new byte[]{13,32,29,-12,40,16,117,-124,51,43,22,-74,21,71,80,121,-18,115,46,12,40,10,73,-122,61,105,68,23,-109,-99,18,-82,1,-34,66,18,-12,124,107,121,-39,101,95,-125,-3,20,54,-77,-59,-63,54,-20,-65,75,-74,12,106,49,81,77,-50,8,-27,6,-59,5,-88,-46,45,19,42,-2,46,127,-96,41,43,-119,-110,-8,-64,-31,-95,-50,-102,-17,-26,62,-3,82,56,55,106,-31,49,-96,-23,-80,-82,-50,76,-109,2,-95,121,-10,-29});
            }

            JSONObject lastRes = new JSONObject(firstRaw);
            JSONObject firstSigned = isResponseSuccess(lastRes) ? verifyAndSealInNative(cleanKey, firstHwid, firstPayload, firstHttp) : null;
            if (firstSigned != null && O0Il.m16() && ((O0Il.m23() & 0x1FF) == 0x1FF)) {
                sessionVerified = true;
                applySignedClaimsToResponse(lastRes, firstSigned, firstHwid);
                lastRes.put(StrVault.d(53777, new byte[]{115,74,27,106,-72,-127,81,-40,-116,-12,-116,94,-33,-84}), lastIssuedNativeTicket);
                return lastRes.toString();
            }

            JSONObject primaryErrorRes = lastRes;
            String firstSt = lastRes.optString("status", "");
            if (!isKeyWideTerminalStatus(firstSt) && !"not_activated".equalsIgnoreCase(firstSt)) {
                int limit = Math.min(candidates.size(), 6);
                for (int i = 1; i < limit; i++) {
                    String candidateHwid = candidates.get(i);
                    try {
                        JSONObject payload = buildAuthPayload(StrVault.d(36676, new byte[]{32,-80,35,-107,-21,22}), cleanKey, candidateHwid, null, false);
                        HttpJsonResult http = postSingleMutating(NativeGuard.getSecretSlot(11), payload.toString());
                        String raw = (http != null) ? http.body : "";
                        if (raw != null && raw.startsWith("{") && !raw.contains("\"offline\"")) {
                            JSONObject res = new JSONObject(raw);
                            JSONObject candSigned = isResponseSuccess(res) ? verifyAndSealInNative(cleanKey, candidateHwid, payload, http) : null;
                            if (candSigned != null && O0Il.m16() && ((O0Il.m23() & 0x1FF) == 0x1FF)) {
                                sessionVerified = true;
                                applySignedClaimsToResponse(res, candSigned, candidateHwid);
                                res.put(StrVault.d(53777, new byte[]{115,74,27,106,-72,-127,81,-40,-116,-12,-116,94,-33,-84}), lastIssuedNativeTicket);
                                return res.toString();
                            }
                            if (isKeyWideTerminalStatus(res.optString("status", ""))) {
                                primaryErrorRes = res;
                                break;
                            }
                        }
                    } catch (Exception ignored) {}
                }
            }
            lastRes = primaryErrorRes;

            String status = lastRes.optString(StrVault.d(54591, new byte[]{106,64,-123,106,17,50}), "");
            if (StrVault.d(58174, new byte[]{52,21,-68,16,-98,10,-36}).equalsIgnoreCase(status) || StrVault.d(3757, new byte[]{-3,47,-91,-105,61,72}).equalsIgnoreCase(status) || StrVault.d(7340, new byte[]{77,-101,-18,69,-54,-83,65}).equalsIgnoreCase(status)) {
                sessionVerified = false;
                TeleportEngine.stopTeleport();
                String msg = lastRes.optString(StrVault.d(10923, new byte[]{46,91,-15,81,-108,124,-103}), StrVault.d(30297, new byte[]{-110,64,-85,-1,77,120,52,12,80,-122,108,101,-65,-40,-69,63,123,-40,125,92,-19,102,-46,-25,-76,57,10,34,-12,-19,-120,37,-36,-32,-30,101,-28,-93,-123,40,79,60,95,15,-59,13,-110,-52,-57,37,-2,-29,115,-127,29,127,37,-90,88,-121,-65,-110,-3,3,55,-112,-41,65,10,1,74,70,24,84,-73,-69,49,-87,-18,-116,103,97,28,-103,78}));
                return StrVault.d(14506, new byte[]{92,57,53,-104,-10,-10,-10,-21,-49,6,-7,-38,-8,110,-4,-93,-90,32,-96,-77,127,-96,7,-30,-32,-119,54,62,-20,109,42,13,-54,116,25,-93,-117,-107,-21,108,29,-92,36,112,127,-26,-117,77,23,-104,19,-120,-66,-86,123,-25,59}) + msg.replace(StrVault.m(1390642115, new byte[]{74}), StrVault.m(63708401, new byte[]{-31})) + StrVault.d(18089, new byte[]{-60,-118});
            }

            if (isResponseSuccess(lastRes)) {
                return StrVault.d(21672, new byte[]{30,-120,125,-119,89,-90,40,-98,57,-108,-85,97,-89,98,-3,-1,-85,-84,-108,69,-75,123,99,-74,117,105,27,-75,-116,59,64,87,117,-42,116,114,91,-95,50,-38,-19,-46,22,90,-36,-16,-116,-116,41,52,-109,-115,-5,-24,22,-112,-28,102,70,68,-13,95,4,-112,-16,121,-10,2,-60,48,50,-98,-48,74,-80,-7,-5,80,-95,-29,20,30,-120,66,15,10,-54,-94,-4,-78,40,109,-13,120,-123,115,-114,4,-125,-47,-85});
            }
            return lastRes.toString();
        } catch (Exception e) {
            return StrVault.d(30338, new byte[]{-60,-85,88,6,-95,-9,114,78,-107,40,-65,-94,114,118,51,-19,55,126,79,-89,-6,88,-122,-91,-24,-87,14,-19,-114,-3,97,88,13,57,112,-122,90,-120,-66,77,-41,-64,-19,-115,13,49,-22,118,-54,115,124,-34,106,8,-58,22,24,-74,-116,-35,121,-3,45,83,64,-83,-113,-71,38,10,34,29,-45,-20,-97,-82,-110,56,-62,-53,108,-4,-64,86,33,43,-88,88,16,-69,-83,-65,100,66,-90,-10,73,47,-18,73,124,-55,79,-19});
        }
    }

    public static String uploadCloudPreset(String key, String androidId, String title, String presetJson) {
        try {
            List<String> candidates = parseCandidates(androidId);
            String primaryHwid = candidates.get(0);
            String hashPart = sha256(primaryHwid + System.currentTimeMillis()).toUpperCase(Locale.US);
            String shareCode = StrVault.d(25255, new byte[]{69,-12,-4,-39}) + hashPart.substring(0, 4);

            JSONObject payload = new JSONObject();
            payload.put(StrVault.d(28838, new byte[]{120,-8,98,50,-23,30}), StrVault.d(32421, new byte[]{-92,72,22,88,-4,36,-38,113,41,-110,-116,90,66,-1,114,68,52,-43,52}));
            payload.put(StrVault.d(36004, new byte[]{33,16,3}), normalizeKeyInput(key));
            payload.put(StrVault.d(39587, new byte[]{104,-58,-47,107,24,79,-114,-123,-101,41}), primaryHwid);
            payload.put("hwid", primaryHwid);
            payload.put("nonce", generateRequestNonce());
            payload.put(StrVault.d(43170, new byte[]{21,-78,-125,3,-76,49,103,-44,-105,117}), shareCode);
            payload.put(StrVault.d(46753, new byte[]{63,60,-34,120,39}), title == null ? StrVault.d(50336, new byte[]{111,-119,-6,67,-126,-124,-28,-80,-80,-99,76,79}) : title);
            payload.put(StrVault.d(53919, new byte[]{39,-82,52,93,41,-92}), presetJson);
            payload.put(StrVault.d(57502, new byte[]{25,-96,-74,-68,-63,122,-57,25,90,38,-33,62,-54}), CLIENT_BUILD_VERSION);

            HttpJsonResult upRes = postSingleMutating(NativeGuard.getSecretSlot(12), payload.toString());
            String raw = (upRes != null) ? upRes.body : "";
            if (raw == null || !raw.startsWith("{") || raw.contains("\"offline\"")) {
                return "{\"status\":\"offline\",\"ok\":false,\"message\":\"Нет связи с сервером — конфиг не сохранён\"}";
            }
            JSONObject res = new JSONObject(raw);
            if (!res.optBoolean("ok", false)) {
                return raw;
            }
            if (res.has("share_code")) {
                shareCode = res.optString("share_code", shareCode);
            }

            JSONObject out = new JSONObject();
            out.put(StrVault.d(10251, new byte[]{86,122,58,43,16,-38}), StrVault.d(13834, new byte[]{49,104}));
            out.put(StrVault.d(17417, new byte[]{59,75}), true);
            out.put(StrVault.d(21000, new byte[]{104,17,-116,62,-91,-57,73,-31,69,-104}), shareCode);
            out.put(StrVault.d(24583, new byte[]{13,-114,28,67,-41,24,-49}), StrVault.d(30379, new byte[]{-53,72,46,76,125,-82,-103,17,20,-16,28,-23,-60,-96,-120,90,74,-43,58,23,3,84,45,-12,-50,-124,-16,-125,83,-104,-53,126,21,-69,-8,17,-88,12,87}) + shareCode);
            return out.toString();
        } catch (Exception e) {
            return StrVault.d(30420, new byte[]{36,-121,77,-51,35,-18,-34,-124,-72,119,46,-22,111,-37,-83,96,-48,48,85,-15,47,52,1,19,-113,26,-97,-26,107,8,-65,58,-71,-60,62,68,-98,-17,-95,66,75,-124,-123,71,-94,22,-54,-127,60,50,-10,-90,114,42,87,24,95,25,-43,25,86,98,-40,3,-9,-116,76,87,-56,20,44,51,-96,84,-100,-29,-49,80,-67,-125,-101,127,-41,-1,-27,-59,20,123,-33,-13,55,-54,30,108,-20});
        }
    }

    public static String downloadCloudPresetByCode(String key, String androidId, String shareCode) {
        try {
            List<String> candidates = parseCandidates(androidId);
            JSONObject payload = new JSONObject();
            payload.put(StrVault.d(28166, new byte[]{122,-119,9,-89,-127,39}), StrVault.d(31749, new byte[]{-107,24,91,40,-110,126,-57,68,7,-7,121,53,-61,-107,73,-118}));
            payload.put(StrVault.d(35332, new byte[]{27,41,-68}), normalizeKeyInput(key));
            payload.put(StrVault.d(38915, new byte[]{-125,-22,43,-85,-72,-48,70,-77,29,14}), candidates.get(0));
            payload.put("hwid", candidates.get(0));
            payload.put("nonce", generateRequestNonce());
            payload.put(StrVault.d(42498, new byte[]{43,-31,48,75,-89,-9,106,-73,45,62}), shareCode == null ? "" : shareCode.trim().toUpperCase(Locale.US));
            payload.put(StrVault.d(46081, new byte[]{115,31,26,-67,2,107,-58,-46,20,-121,56,109,-52}), CLIENT_BUILD_VERSION);

            HttpJsonResult dlHttp = postSafeNetworkDiscovery(NativeGuard.getSecretSlot(12), payload.toString());
            String raw = (dlHttp != null) ? dlHttp.body : "";
            if (raw != null && raw.startsWith(StrVault.m(528977385, new byte[]{-80})) && !raw.contains(StrVault.d(49664, new byte[]{-36,-28,-77,-112,70,-7,85,-60,1}))) {
                return raw;
            }
            JSONObject err = new JSONObject();
            err.put(StrVault.d(44430, new byte[]{1,-72,38,-100,107,42}), StrVault.d(5341, new byte[]{-80,-20,121,87,81,73,68}));
            err.put(StrVault.x(31036, new byte[]{-128,113}), false);
            err.put(StrVault.k(987361614, 1224746251, new byte[]{102,-94,-77,-127,-20,125,83,-82,-3,-58}), shareCode == null ? "" : shareCode.trim().toUpperCase(Locale.US));
            err.put(StrVault.m(584614867, new byte[]{5,53,88,-116,91,-54,121}), StrVault.m(349167513, new byte[]{-41,5,-54,-79,-33,-79,-108,69,-49,-70,-15,-7,7,96,-70,-64,-110,116,-38,-79,-9,-95,-6,-40,117,73,125,-39,-122,8,-113,55,-56,-49,121,30,112,40,36,-52,25,88,29,-7,-32,92,10,101,-114,-67,34,2,-42,-21,43,-26,121,2,-84,29,2,-80,-70,-14,44,-122,-101,-27,109,-58,58,73,80,72,22,-87,-11,-48,-75,37,106,70,75}));
            return err.toString();
        } catch (Exception e) {
            try {
                JSONObject err = new JSONObject();
                err.put(StrVault.m(1409271101, new byte[]{-30,127,-105,-124,88,4}), StrVault.m(58284069, new byte[]{44,101,0,-26,110}));
                err.put(StrVault.d(63020, new byte[]{48,-118}), false);
                err.put(StrVault.x(17325, new byte[]{-51,54,-52,-86,92}, new byte[]{-106,8,-106,70,-33}), shareCode == null ? "" : shareCode.trim().toUpperCase(Locale.US));
                err.put(StrVault.x(44033, new byte[]{-118,119,74}, new byte[]{121,-51,-112,-65}), StrVault.d(27024, new byte[]{-50,-30,27,-94,-21,52,-1,-74,-15,-112,-87,-30,89,-95,76,-68,124,-28,-10,-33,-124,-128,14,100,127,-100,44,1,-6,51,61,-123,55,-111,34,-6,-112,-52,22,6,59,70,-37,56}));
                return err.toString();
            } catch (Throwable ignored) {
                return StrVault.m(757250699, new byte[]{-45,86,-48,70,-57,97,-56,64,43,-15,98,6,-70,49,65,29,-37,44,41,-35,81,-85,103,-54,-79,-43,63,-116,-84});
            }
        }
    }

    public static String getChatBaseUrl() {
        if (!NativeGuard.isSessionActive()) return "";
        String host = getBaseHost();
        String port = NativeGuard.getSecretSlot(20);
        if (!host.isEmpty() && !port.isEmpty()) {
            return host + port;
        }
        String cached = lastWorkingBase;
        if (cached != null && !cached.isEmpty() && !port.isEmpty() && cached.contains(port)) {
            String apiSuffix = NativeGuard.getSecretSlot(9);
            if (apiSuffix != null && !apiSuffix.isEmpty() && cached.endsWith(apiSuffix)) {
                return cached.substring(0, cached.length() - apiSuffix.length());
            }
            return cached;
        }
        return "";
    }

    public static OkHttpClient buildChatOkHttpClient() {
        return PRIMARY_CLIENT.newBuilder()
                .proxy(Proxy.NO_PROXY)
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
                .callTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build();
    }

    public static String callFriendsApi(String jsonPayload) {
        try {
            HttpJsonResult r = postSafeNetworkDiscovery(NativeGuard.getSecretSlot(13), jsonPayload);
            return (r != null && !r.body.isEmpty()) ? r.body : StrVault.k(1985051796, 1024941117, new byte[]{-57,-71,-37,37,51,105,118,-15,12,-104,9,-97,-57,-112,-87,97,-116,-45,-32,61,11,3,27,102,104,13,-76,-23,69,3,-14});
        } catch (Exception e) {
            return StrVault.d(30625, new byte[]{-39,-4,-40,67,-48,102,59,-109,25,-65,27,16,-89,55,6,-72,-34,97,4,-48,34,-98,-36,-48,-112,82,77,-88,-116,-121,44,-33,126,115,-114,30,121,57,65,121,-35,-3,-93,-44,18,92,115,-108,64,-23,115,-97,2,-113,70,-45,45,-21,36,101,68,121,28,-42,33,-65,-105,47,-36,27,-119,91,-17,87,114,122,8,84,-12,-105,31,-79,-126,-91,-110,-46,44,77,92,-75,50,10});
        }
    }

    private static HttpJsonResult postFastOnKnownBase(String path, String jsonBody) {
        String cached = lastWorkingBase;
        if (cached != null) {
            try {
                HttpJsonResult res = postJsonOkHttp(PRIMARY_CLIENT, cached + path, jsonBody);
                if (res != null && isValidJsonObject(res.body)) {
                    return new HttpJsonResult(res.body.trim(), res.serverSigHeader);
                }
            } catch (Exception ignored) {}
            lastWorkingBase = null;
        }
        return postSafeNetworkDiscovery(path, jsonBody);
    }

    private static boolean isValidJsonObject(String s) {
        if (s == null) return false;
        String t = s.trim();
        return t.length() >= 2 && t.startsWith(StrVault.m(235751174, new byte[]{-78})) && t.endsWith(StrVault.k(1706663078, 2078494200, new byte[]{-43}));
    }

    private static void recordNetworkError(Throwable t) {
        if (t == null) return;
        if (t instanceof SocketTimeoutException) {
            lastNetErrorCode = StrVault.d(53247, new byte[]{92,-28,41,86,-43,31,11});
        } else if (t instanceof ConnectException) {
            lastNetErrorCode = StrVault.d(56830, new byte[]{-107,-68,-106,-114,21,110,-56});
        } else if (t instanceof NoRouteToHostException) {
            lastNetErrorCode = StrVault.d(60413, new byte[]{-44,101,75,28,65,96,-83,-89});
        } else if (t instanceof UnknownHostException) {
            lastNetErrorCode = StrVault.d(5996, new byte[]{65,32,85});
        } else if (t instanceof SocketException) {
            lastNetErrorCode = StrVault.d(9579, new byte[]{-96,46,57,125,-105});
        } else {
            String msg = t.getMessage() == null ? "" : t.getMessage().toLowerCase(Locale.US);
            if (msg.contains(StrVault.d(13162, new byte[]{43,70,53,-38,-27})) || msg.contains(StrVault.d(16745, new byte[]{-71,-109,80}))) lastNetErrorCode = StrVault.d(20328, new byte[]{92,124,-99,-78,-51});
            else if (msg.contains(StrVault.d(23911, new byte[]{54,10,-104,96,-33,76,43}))) lastNetErrorCode = StrVault.d(27494, new byte[]{-24,87,-84,-128,-105,-50,-32});
            else if (msg.contains(StrVault.d(31077, new byte[]{119,72,43,105,-61,93,-99})) || msg.contains(StrVault.d(34660, new byte[]{-32,-71,63,55,-19,-108,-43,-80,113}))) lastNetErrorCode = StrVault.d(38243, new byte[]{-117,113,-108,-53,38,82,42});
        }
    }

    private static HttpJsonResult raceEndpointsParallel(final OkHttpClient client, final String[] endpoints, final String path, final String jsonBody, long totalWaitMs) {
        if (endpoints == null || endpoints.length == 0) {
            lastNetErrorCode = StrVault.d(41826, new byte[]{-92,-110,40,-64,124,-125,-20,-43,-123,-70});
            return null;
        }
        CompletionService<Object[]> cs = new ExecutorCompletionService<>(raceExecutor);
        List<Future<Object[]>> futures = new ArrayList<>(endpoints.length);

        for (final String base : endpoints) {
            futures.add(cs.submit(() -> {
                try {
                    HttpJsonResult resp = postJsonOkHttp(client, base + path, jsonBody);
                    if (resp != null && isValidJsonObject(resp.body)) {
                        return new Object[]{base, new HttpJsonResult(resp.body.trim(), resp.serverSigHeader)};
                    }
                } catch (Throwable t) {
                    recordNetworkError(t);
                }
                return null;
            }));
        }

        long deadline = System.currentTimeMillis() + totalWaitMs;
        HttpJsonResult winnerResp = null;
        try {
            for (int i = 0; i < futures.size(); i++) {
                long rem = deadline - System.currentTimeMillis();
                if (rem <= 0) break;
                Future<Object[]> f = cs.poll(rem, TimeUnit.MILLISECONDS);
                if (f == null) break;
                try {
                    Object[] pair = f.get();
                    if (pair != null && pair.length == 2 && pair[1] instanceof HttpJsonResult) {
                        HttpJsonResult candidate = (HttpJsonResult) pair[1];
                        if (isValidJsonObject(candidate.body)) {
                            lastWorkingBase = (String) pair[0];
                            winnerResp = candidate;
                            break;
                        }
                    }
                } catch (Throwable ignored) {}
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } finally {
            for (Future<Object[]> f : futures) {
                f.cancel(true);
            }
        }
        return winnerResp;
    }

    private static HttpJsonResult postSafeNetworkDiscovery(final String path, final String jsonBody) {
        String cached = lastWorkingBase;
        if (cached != null) {
            try {
                HttpJsonResult res = postJsonOkHttp(PRIMARY_CLIENT, cached + path, jsonBody);
                if (res != null && isValidJsonObject(res.body)) {
                    return new HttpJsonResult(res.body.trim(), res.serverSigHeader);
                }
            } catch (Throwable t) {
                recordNetworkError(t);
            }
            lastWorkingBase = null;
        }

        String[] endpoints = getApiEndpoints();
        if (endpoints.length == 0) {
            lastNetErrorCode = StrVault.d(45409, new byte[]{-6,5,-70,-2,118,-41,-119,-106,35,-20});
            return new HttpJsonResult(StrVault.d(48992, new byte[]{38,81,-40,-95,121,-50,23,-4,-124,78,-31,-60,-2,55,-48,47,-3,9,-73,69,26,56,43,82,-33,-16,-47,-90,90,81,-93}), "");
        }

        lastNetErrorCode = StrVault.d(52575, new byte[]{-22,-104,-124,22,-11,-32,-66});
        // Round 1: Parallel race across ALL 8 ports with primary OkHttp client (respects VPN/system route, IPv4-first)
        HttpJsonResult hit = raceEndpointsParallel(PRIMARY_CLIENT, endpoints, path, jsonBody, 9500L);
        if (hit != null) return hit;

        // Round 2: Direct NO_PROXY fallback on top 4 endpoints in case carrier transparent HTTP proxy dropped packets
        String[] top4 = new String[Math.min(4, endpoints.length)];
        System.arraycopy(endpoints, 0, top4, 0, top4.length);
        hit = raceEndpointsParallel(DIRECT_CLIENT, top4, path, jsonBody, 5000L);
        if (hit != null) return hit;

        return new HttpJsonResult(StrVault.d(56158, new byte[]{102,90,-120,67,123,-32,-40,60,99,54,100,-65,68,25,-74,81,-4,117,97,-93,43,43,118,-54,125,44,12,74,62,-116,84}), "");
    }

    private static boolean hasMitmResponseHeader(Response resp) {
        if (resp == null) return false;
        String[] badHeaders = new String[]{
            StrVault.d(59741, new byte[]{120,114,-16,-86,-62,1,12,-65,-15,87,42}), StrVault.d(5324, new byte[]{-13,20,98,116,38,-17,-10,1,49}), StrVault.d(8907, new byte[]{-9,34,-79,-27,-42,3,64,105,101}), StrVault.d(12490, new byte[]{-57,127,77,106,-123,90,-21,-111,-33,-82,16,-113}), StrVault.d(16073, new byte[]{18,-108,-99,102,59,93,-15,102,72}), StrVault.d(19656, new byte[]{-43,-107,-87,125,73,-1,11,72,85,-111})
        };
        for (String h : badHeaders) {
            if (resp.header(h) != null) return true;
        }
        String srv = resp.header(StrVault.d(23239, new byte[]{77,5,-47,83,69,114}));
        if (srv != null) {
            String sl = srv.toLowerCase(Locale.US);
            if (sl.contains(StrVault.d(26822, new byte[]{-76,-112,-79,-40,108,-121,14,61,-5})) || sl.contains(StrVault.d(30405, new byte[]{-34,18,50,-5,-40,66,-105})) || sl.contains(StrVault.d(33988, new byte[]{28,-63,44,99,-105,-95,-58})) || sl.contains(StrVault.d(37571, new byte[]{-67,-87,30,-38,42,71,63,-101,-20,-105})) || sl.contains(StrVault.d(41154, new byte[]{-84,9,90,16,-73,10,-36}))) {
                return true;
            }
        }
        return false;
    }

    private static String extractSentNonce(String jsonBody) {
        try {
            if (jsonBody != null && jsonBody.contains(StrVault.d(57889, new byte[]{29,93,-18,-44,-37,73,109,-85,68,113,-43,-109}))) {
                return new JSONObject(jsonBody).optString(StrVault.d(57889, new byte[]{29,93,-18,-44,-37,73,109,-85,68,113,-43,-109}), "");
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static boolean verifyAntiReplayResponse(String respJson, String sentNonce) {
        try {
            JSONObject obj = new JSONObject(respJson);
            // If server echoes nonce/client_nonce, it MUST strictly match our request nonce
            if (sentNonce != null && !sentNonce.isEmpty()) {
                String echoed = obj.optString(StrVault.d(57889, new byte[]{29,93,-18,-44,-37,73,109,-85,68,113,-43,-109}), obj.optString(StrVault.d(44737, new byte[]{-63,-68,16,89,125}), ""));
                if (!echoed.isEmpty() && !sentNonce.equals(echoed)) {
                    return false;
                }
            }
            // If server returns server_ts, reject stale replayed captures (> 24h drift)
            long srvTs = obj.optLong(StrVault.d(48320, new byte[]{-104,-38,-73,82,45,126,-100,-68,55}), 0L);
            if (srvTs > 1_600_000_000L) {
                recordServerClockMs(srvTs * 1000L);
                long nowSec = System.currentTimeMillis() / 1000L;
                if (Math.abs(nowSec - srvTs) > 86400L) {
                    return false;
                }
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static HttpJsonResult postJsonOkHttp(OkHttpClient client, String urlStr, String jsonBody) throws IOException {
        String sentNonce = extractSentNonce(jsonBody);
        RequestBody body = RequestBody.create(jsonBody, JSON_MEDIA_TYPE);
        Request.Builder rbld = new Request.Builder()
                .url(urlStr)
                .post(body)
                .header(StrVault.d(51903, new byte[]{19,-2,23,-111,120,-121}), StrVault.d(55486, new byte[]{0,60,-112,-106,117,57,-84,-72,-20,-45,-83,-104,21,118,-114,-109}))
                .header(StrVault.d(59069, new byte[]{-59,-54,51,24,-51,39,123,19,123,93,-45,-82,-108,38}), String.valueOf(CLIENT_BUILD_VERSION))
                .header(StrVault.d(4652, new byte[]{-88,-54,-40,-87,37,-104,61,-36,-86,-76}), StrVault.d(8235, new byte[]{63,71,105,114,16}));
        if (!sentNonce.isEmpty()) {
            rbld.header(StrVault.d(57857, new byte[]{-81,-27,-39,39,85,-12,73,-121,-33,43}), sentNonce);
            rbld.header(StrVault.x(30693, new byte[]{108,46,5,-95,-23,-88,-1}, new byte[]{62,-55,67,74,-62,24,-109}), sentNonce);
        }

        Call call = client.newCall(rbld.build());
        try (Response resp = call.execute()) {
            if (hasMitmResponseHeader(resp)) {
                lastNetErrorCode = StrVault.d(11818, new byte[]{6,-101,-106,-24});
                return HttpJsonResult.empty();
            }
            ResponseBody rb = resp.body();
            if (rb == null) return HttpJsonResult.empty();
            try {
                java.util.Date srvDate = resp.headers().getDate(StrVault.d(45494, new byte[]{4,64,-104,60}));
                if (srvDate != null) recordServerClockMs(srvDate.getTime());
            } catch (Throwable ignored) {}
            String srvSigHdr = resp.header(StrVault.d(57873, new byte[]{-84,-23,106,-18,-108,72,97,-7,-62,-72,-119,-92,61,45,34}));
            String cleanSigHdr = (srvSigHdr != null) ? srvSigHdr.trim() : "";
            String text = rb.string();
            int httpCode = resp.code();
            if (httpCode >= 500 || httpCode == 429) {
                lastNetErrorCode = "HTTP_" + httpCode;
                return HttpJsonResult.empty();
            }
            if (isValidJsonObject(text)) {
                if (!verifyAntiReplayResponse(text, sentNonce)) {
                    lastNetErrorCode = StrVault.d(15401, new byte[]{-68,124,78,92,-28,121});
                    return HttpJsonResult.empty();
                }
                return new HttpJsonResult(text, cleanSigHdr);
            }
            if (resp.code() >= 500) {
                lastNetErrorCode = StrVault.d(18984, new byte[]{112,64,-74,-82,96}) + resp.code();
            }
            return HttpJsonResult.empty();
        }
    }
}
