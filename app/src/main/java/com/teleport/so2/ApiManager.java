package com.teleport.so2;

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
    private static final Pattern KEY_EXTRACT_PATTERN = Pattern.compile(StrVault.d(14283, new byte[]{-102,4,67,-7,18,127,87,48,25,-14,-124,-101,33,72,-5,-95,-62,-113,84,-16,-23,16,91,6,-114,86,126,-86,-118,34,-126,40,76,57,18,75,80,124,47,3,20,76,25,-127,117,0,30,-115,-128,-4,-108,105,-51,82,72,-22,-12,-8,-113,-31,53,12,-21,35,55,17,54,-121,52}));
    private static final Pattern KEY_NO_DASH_PATTERN = Pattern.compile(StrVault.d(17866, new byte[]{-26,-51,12,7,-118,-38,-19,-64,6,-114,-6,111,127,87,74,-106,-80,-7,117,-125,100,-78,48,-10,30,-19,121,-11,70,1,-106,-32,21,-43,-4,86,41,38,-2,48,-96,-7,22,-3,-32,117,-47,44,113,104,-22,100,106,-81,-22,119,111,-72,-105,-69,9,87,-78,-30,-15,-106,-19,6,-96,14,45,-89,96,37}));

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

    private static boolean probeEndpointOnce(String baseUrl) {
        if (baseUrl == null || baseUrl.isEmpty()) return false;
        try {
            Request req = new Request.Builder()
                    .url(baseUrl)
                    .get()
                    .header(StrVault.d(42947, new byte[]{-51,125,100,68,-20,87}), StrVault.d(46530, new byte[]{-18,-13,85,-39,121,25,-112,-112,-87,-42,-23,103,78,-103,-26,-82}))
                    .header(StrVault.d(50113, new byte[]{-106,-95,108,-67,-14,87,31,-5,14,-56,-121,23,75,112}), String.valueOf(CLIENT_BUILD_VERSION))
                    .header(StrVault.d(53696, new byte[]{119,45,-18,-5,-56,4,-126,-76,-82,124}), StrVault.d(57279, new byte[]{-30,-46,-2,-48,-50}))
                    .build();
            try (Response resp = PULSE_CLIENT.newCall(req).execute()) {
                if (hasMitmResponseHeader(resp)) return false;
                int code = resp.code();
                return code >= 200 && code < 500;
            }
        } catch (Throwable ignored) {
            return false;
        }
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
        if (endpoints == null || endpoints.length == 0) return false;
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
    private static volatile String lastServerSigHeader = "";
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
                .replaceAll(StrVault.d(27943, new byte[]{69,-82,53}), "");
        Matcher m = KEY_EXTRACT_PATTERN.matcher(s);
        if (m.find()) {
            return m.group(1);
        }
        Matcher noDash = KEY_NO_DASH_PATTERN.matcher(s);
        if (noDash.matches()) {
            return noDash.group(1) + "-" + noDash.group(2) + "-" + noDash.group(3);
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
            String[] parts = rawHwidInput.split(",");
            for (String p : parts) {
                String trimmed = p.trim().toLowerCase(Locale.US);
                if (!trimmed.isEmpty()) {
                    if (trimmed.contains("|")) {
                        String[] sub = trimmed.split(StrVault.d(42275, new byte[]{-4,74}));
                        for (String s : sub) {
                            if (s != null && s.trim().length() >= 6) {
                                set.add(s.trim().toLowerCase(Locale.US));
                            }
                        }
                    }
                    set.add(trimmed);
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

    private static JSONObject buildAuthPayload(String action, String cleanKey, String hwid, String cleanNick) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put(StrVault.d(27271, new byte[]{114,125,-33,107,-2,-52}), action);
        payload.put(StrVault.d(30854, new byte[]{20,-46,-4}), cleanKey);
        payload.put(StrVault.d(34437, new byte[]{6,-14,7,-112,-53,-86,80,-79,-72,88,22}), cleanKey);
        payload.put(StrVault.d(38020, new byte[]{120,40,108,39,112,57,62,53,-117,52}), hwid);
        payload.put(StrVault.d(41603, new byte[]{78,16,-2,127}), hwid);
        payload.put(StrVault.d(45186, new byte[]{-15,30,-29,-19,21,120,66,-118,13}), hwid);
        if (cleanNick != null) {
            payload.put(StrVault.d(48769, new byte[]{71,1,32,-19,-4,-77,-95,80}), cleanNick);
            payload.put(StrVault.d(52352, new byte[]{-93,54,12,-54,-11,-17,-78,-111}), cleanNick);
        }
        String nonce = GlMetricsBridge.isLoaded() ? GlMetricsBridge.m35(cleanKey, hwid) : "";
        if (nonce == null || nonce.isEmpty()) nonce = generateRequestNonce();
        long clientTs = System.currentTimeMillis() / 1000L;
        payload.put(StrVault.d(57889, new byte[]{29,93,-18,-44,-37,73,109,-85,68,113,-43,-109}), nonce);
        payload.put(StrVault.d(55935, new byte[]{108,-13,-43,-123,-92,-12,-104,33,-62}), clientTs);
        payload.put(StrVault.d(59518, new byte[]{42,-77,-71,-70,-69,55,54,21,22,-84,126,97,-52}), CLIENT_BUILD_VERSION);
        payload.put(StrVault.d(5101, new byte[]{-46,-85,124,17}), sha256(cleanKey + ":" + hwid + ":" + CLIENT_BUILD_VERSION + ":" + getClientSalt()));
        return payload;
    }

    private static boolean verifyAndSealInNative(String cleanKey, String hwid, JSONObject sentPayload, String rawRespJson) {
        if (!GlMetricsBridge.isLoaded() || rawRespJson == null || rawRespJson.isEmpty()) return false;
        String sentNonce = sentPayload != null ? sentPayload.optString(StrVault.d(57889, new byte[]{29,93,-18,-44,-37,73,109,-85,68,113,-43,-109}), "") : "";
        String tkt = GlMetricsBridge.m36(cleanKey, hwid, sentNonce, rawRespJson, lastServerSigHeader);
        if (tkt != null && tkt.startsWith(StrVault.d(53761, new byte[]{-125,-4,93,-22,88,85,-54,19}))) {
            lastIssuedNativeTicket = tkt;
            ServerPulseGuard.markReachableFromAuth();
            return true;
        }
        return false;
    }

    public static String activateLicense(String key, String androidId, String nickname) {
        try {
            String cleanKey = normalizeKeyInput(key);
            String cleanNick = (nickname == null || nickname.trim().isEmpty()) ? StrVault.d(8684, new byte[]{34,-63,-117,-118}) : nickname.trim();
            List<String> candidates = parseCandidates(androidId);

            String firstHwid = candidates.get(0);
            JSONObject firstPayload = buildAuthPayload(StrVault.d(12267, new byte[]{-108,-70,106,28,-47,-101,20,-79}), cleanKey, firstHwid, cleanNick);
            String firstRaw = postSafeNetworkDiscovery(NativeGuard.getSecretSlot(10), firstPayload.toString());

            if (firstRaw == null || firstRaw.isEmpty() || firstRaw.contains(StrVault.d(15850, new byte[]{-108,15,-112,27,-58,-81,45,112,9}))) {
                JSONObject off = new JSONObject();
                off.put(StrVault.d(19433, new byte[]{75,27,-77,121,-93,58}), StrVault.d(23016, new byte[]{64,-83,71,114,-21,77,112}));
                off.put(StrVault.d(26599, new byte[]{-65,-7}), false);
                off.put(StrVault.d(30182, new byte[]{125,59,-91,-121,-54,-128,-124}), false);
                off.put(StrVault.d(33765, new byte[]{119,-27,101,41,90,124,11}), buildOfflineDiagnosticMessage());
                return off.toString();
            }

            String lastRawResponse = firstRaw;
            try {
                JSONObject firstRes = new JSONObject(firstRaw);
                if (isResponseSuccess(firstRes) && verifyAndSealInNative(cleanKey, firstHwid, firstPayload, firstRaw) && GlMetricsBridge.m16() && ((GlMetricsBridge.m23() & 0x1FF) == 0x1FF)) {
                    sessionVerified = true;
                    firstRes.put(StrVault.d(53777, new byte[]{115,74,27,106,-72,-127,81,-40,-116,-12,-116,94,-33,-84}), lastIssuedNativeTicket);
                    firstRes.put(StrVault.d(37348, new byte[]{-81,-30,7,105,-32,126}), StrVault.d(40931, new byte[]{109,-128}));
                    firstRes.put(StrVault.d(44514, new byte[]{-5,-107}), true);
                    if (!firstRes.has(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}))) {
                        firstRes.put(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}), firstHwid);
                    }
                    return firstRes.toString();
                }
            } catch (Exception ignored) {}

            int limit = Math.min(candidates.size(), 4);
            for (int i = 1; i < limit; i++) {
                String candidateHwid = candidates.get(i);
                try {
                    JSONObject actPayload = buildAuthPayload(StrVault.d(48097, new byte[]{60,91,-62,-14,62,80,-67,45}), cleanKey, candidateHwid, cleanNick);
                    String rawAct = postFastOnKnownBase(NativeGuard.getSecretSlot(10), actPayload.toString());
                    if (rawAct != null && rawAct.startsWith("{") && !rawAct.contains(StrVault.d(51680, new byte[]{16,-2,-16,37,-112,5,-48,44,41}))) {
                        lastRawResponse = rawAct;
                        JSONObject resAct = new JSONObject(rawAct);
                        if (isResponseSuccess(resAct) && verifyAndSealInNative(cleanKey, candidateHwid, actPayload, rawAct) && GlMetricsBridge.m16() && ((GlMetricsBridge.m23() & 0x1FF) == 0x1FF)) {
                            sessionVerified = true;
                            resAct.put(StrVault.d(53777, new byte[]{115,74,27,106,-72,-127,81,-40,-116,-12,-116,94,-33,-84}), lastIssuedNativeTicket);
                            resAct.put(StrVault.d(55263, new byte[]{-86,96,20,81,96,60}), StrVault.d(58846, new byte[]{-11,102}));
                            resAct.put(StrVault.d(4429, new byte[]{-84,-47}), true);
                            if (!resAct.has(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}))) {
                                resAct.put(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}), candidateHwid);
                            }
                            return resAct.toString();
                        }
                    }
                } catch (Exception ignored) {}
            }
            try {
                JSONObject chk = new JSONObject(lastRawResponse);
                if (isResponseSuccess(chk)) {
                    return StrVault.d(8012, new byte[]{-33,105,83,103,-42,14,84,-67,-4,-86,113,-51,103,-128,-119,-1,23,-20,-127,61,-12,-126,90,-92,-43,15,54,-5,57,103,-127,-10,124,39,68,-34,26,-69,-76,9,-125,51,94,60,-98,48,9,22,-117,98,-66,102,89,-123,61,-77,-81,109,13,56,66,-71,108,53,47,-94,48,-108,-9,-36,74,48,124,-67,110,-82,31,-122,57,55,65,-70,-63,-111,-105,47,33,120,51,-44,116,-4,-78,80,42,-16,19,91,95,-121,-6,-9,39,122,80,58,-49,-110,12,-57,13,64,-114,120,48,29,84,-56,-16,117,53,-8,-57,-42,-98,-83,68,33,-66,-36,1,-46,-123,22,99,71,93,53,73,93});
                }
            } catch (Exception ignored) {}
            return lastRawResponse;
        } catch (Exception e) {
            return StrVault.d(11595, new byte[]{-124,76,40,-50,62,45,-42,89,-95,38,51,86,-116,57,97,54,-123,-115,-13,-31,-17,17,-105,-49,-119,35,-114,42,-64,106,114,-111,-47,83,104,3,-87,77,7,108,60,-28,84,-33,-49,126,21,76,-44,50,93,-43,15,-13,-17,-15,-106,39}) + buildOfflineDiagnosticMessage().replace("\"", "'") + StrVault.d(15178, new byte[]{106,21});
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
            JSONObject firstPayload = buildAuthPayload(StrVault.d(18761, new byte[]{-72,-70,18,-48,0,45}), cleanKey, firstHwid, null);
            String firstRaw = postSafeNetworkDiscovery(NativeGuard.getSecretSlot(11), firstPayload.toString());

            if (firstRaw == null || firstRaw.isEmpty() || firstRaw.contains(StrVault.d(22344, new byte[]{115,89,-6,-1,82,-48,88,101,93}))) {
                return StrVault.d(30256, new byte[]{13,32,29,-12,40,16,117,-124,51,43,22,-74,21,71,80,121,-18,115,46,12,40,10,73,-122,61,105,68,23,-109,-99,18,-82,1,-34,66,18,-12,124,107,121,-39,101,95,-125,-3,20,54,-77,-59,-63,54,-20,-65,75,-74,12,106,49,81,77,-50,8,-27,6,-59,5,-88,-46,45,19,42,-2,46,127,-96,41,43,-119,-110,-8,-64,-31,-95,-50,-102,-17,-26,62,-3,82,56,55,106,-31,49,-96,-23,-80,-82,-50,76,-109,2,-95,121,-10,-29});
            }

            JSONObject lastRes = new JSONObject(firstRaw);
            if (isResponseSuccess(lastRes) && verifyAndSealInNative(cleanKey, firstHwid, firstPayload, firstRaw) && GlMetricsBridge.m16() && ((GlMetricsBridge.m23() & 0x1FF) == 0x1FF)) {
                sessionVerified = true;
                lastRes.put(StrVault.d(53777, new byte[]{115,74,27,106,-72,-127,81,-40,-116,-12,-116,94,-33,-84}), lastIssuedNativeTicket);
                lastRes.put(StrVault.d(25927, new byte[]{-83,71,102,59,13,-63}), StrVault.d(29510, new byte[]{-102,-80}));
                lastRes.put(StrVault.d(33093, new byte[]{-81,-29}), true);
                if (!lastRes.has(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}))) {
                    lastRes.put(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}), firstHwid);
                }
                return lastRes.toString();
            }

            int limit = Math.min(candidates.size(), 4);
            for (int i = 1; i < limit; i++) {
                String candidateHwid = candidates.get(i);
                try {
                    JSONObject payload = buildAuthPayload(StrVault.d(36676, new byte[]{32,-80,35,-107,-21,22}), cleanKey, candidateHwid, null);
                    String raw = postFastOnKnownBase(NativeGuard.getSecretSlot(11), payload.toString());
                    if (raw != null && raw.startsWith("{") && !raw.contains(StrVault.d(40259, new byte[]{-34,-128,81,-62,32,-35,-56,-126,-52}))) {
                        JSONObject res = new JSONObject(raw);
                        lastRes = res;
                        if (isResponseSuccess(res) && verifyAndSealInNative(cleanKey, candidateHwid, payload, raw) && GlMetricsBridge.m16() && ((GlMetricsBridge.m23() & 0x1FF) == 0x1FF)) {
                            sessionVerified = true;
                            res.put(StrVault.d(53777, new byte[]{115,74,27,106,-72,-127,81,-40,-116,-12,-116,94,-33,-84}), lastIssuedNativeTicket);
                            res.put(StrVault.d(43842, new byte[]{-107,14,92,-18,53,115}), StrVault.d(47425, new byte[]{-76,74}));
                            res.put(StrVault.d(51008, new byte[]{-53,67}), true);
                            if (!res.has(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}))) {
                                res.put(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}), candidateHwid);
                            }
                            return res.toString();
                        }
                    }
                } catch (Exception ignored) {}
            }

            String status = lastRes.optString(StrVault.d(54591, new byte[]{106,64,-123,106,17,50}), "");
            if (StrVault.d(58174, new byte[]{52,21,-68,16,-98,10,-36}).equalsIgnoreCase(status) || StrVault.d(3757, new byte[]{-3,47,-91,-105,61,72}).equalsIgnoreCase(status) || StrVault.d(7340, new byte[]{77,-101,-18,69,-54,-83,65}).equalsIgnoreCase(status)) {
                sessionVerified = false;
                TeleportEngine.stopTeleport();
                String msg = lastRes.optString(StrVault.d(10923, new byte[]{46,91,-15,81,-108,124,-103}), StrVault.d(30297, new byte[]{-110,64,-85,-1,77,120,52,12,80,-122,108,101,-65,-40,-69,63,123,-40,125,92,-19,102,-46,-25,-76,57,10,34,-12,-19,-120,37,-36,-32,-30,101,-28,-93,-123,40,79,60,95,15,-59,13,-110,-52,-57,37,-2,-29,115,-127,29,127,37,-90,88,-121,-65,-110,-3,3,55,-112,-41,65,10,1,74,70,24,84,-73,-69,49,-87,-18,-116,103,97,28,-103,78}));
                return StrVault.d(14506, new byte[]{92,57,53,-104,-10,-10,-10,-21,-49,6,-7,-38,-8,110,-4,-93,-90,32,-96,-77,127,-96,7,-30,-32,-119,54,62,-20,109,42,13,-54,116,25,-93,-117,-107,-21,108,29,-92,36,112,127,-26,-117,77,23,-104,19,-120,-66,-86,123,-25,59}) + msg.replace("\"", "'") + StrVault.d(18089, new byte[]{-60,-118});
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
            payload.put(StrVault.d(43170, new byte[]{21,-78,-125,3,-76,49,103,-44,-105,117}), shareCode);
            payload.put(StrVault.d(46753, new byte[]{63,60,-34,120,39}), title == null ? StrVault.d(50336, new byte[]{111,-119,-6,67,-126,-124,-28,-80,-80,-99,76,79}) : title);
            payload.put(StrVault.d(53919, new byte[]{39,-82,52,93,41,-92}), presetJson);
            payload.put(StrVault.d(57502, new byte[]{25,-96,-74,-68,-63,122,-57,25,90,38,-33,62,-54}), CLIENT_BUILD_VERSION);

            try {
                String raw = postSafeNetworkDiscovery(NativeGuard.getSecretSlot(12), payload.toString());
                if (raw != null && raw.startsWith("{")) {
                    JSONObject res = new JSONObject(raw);
                    if (res.has(StrVault.d(61085, new byte[]{89,86,84,79,-118,-88,51,124,-52,-117}))) {
                        shareCode = res.optString(StrVault.d(6668, new byte[]{-111,-58,-111,51,48,-22,-18,42,116,-2}), shareCode);
                    }
                }
            } catch (Exception ignored) {}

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
            payload.put(StrVault.d(42498, new byte[]{43,-31,48,75,-89,-9,106,-73,45,62}), shareCode == null ? "" : shareCode.trim().toUpperCase(Locale.US));
            payload.put(StrVault.d(46081, new byte[]{115,31,26,-67,2,107,-58,-46,20,-121,56,109,-52}), CLIENT_BUILD_VERSION);

            String raw = postSafeNetworkDiscovery(NativeGuard.getSecretSlot(12), payload.toString());
            if (raw != null && raw.startsWith("{") && !raw.contains(StrVault.d(49664, new byte[]{-36,-28,-77,-112,70,-7,85,-60,1}))) {
                return raw;
            }
            return StrVault.d(30461, new byte[]{-56,75,-64,87,78,60,61,84,-109,-45,75,-128,-80,-110,18,82,37,116,100,74,91,-117,-26,127,-49,-13,-127,12,108,72,31,34,-127,75,-125,-55,35,101,79,50,-79,-109,72,22,126,-21,30,-34,-91}) + shareCode + StrVault.d(30502, new byte[]{-15,-3,45,-84,34,97,76,120,122,-75,-100,67,110,-49,77,30,-12,73,-50,-8,-64,108,-107,35,-10,22,-19,-63,-112,-10,-96,-119,49,-96,-83});
        } catch (Exception e) {
            return StrVault.d(30543, new byte[]{1,17,-43,-10,-87,9,-20,113,-100,-94,-54,96,-115,-64,-52,38,-3,105,30,23,-67,125,-47,10,-127,15,-5,-55,-104,-87,86,-20,-119,-128,89,-7,121,85,-9,82,27,-123,-33,-9,91,8,2,-58,-39}) + shareCode + StrVault.d(30584, new byte[]{101,-92,90,-35,-32,-36,-112,-75,36,-97,-122,6,-51,4,80,-109,106,88,52,-58,-80,27,47,-87,-14,-93,29,-89,-110,20,37,8,46,-6,69});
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
            return postSafeNetworkDiscovery(NativeGuard.getSecretSlot(13), jsonPayload);
        } catch (Exception e) {
            return StrVault.d(30625, new byte[]{-39,-4,-40,67,-48,102,59,-109,25,-65,27,16,-89,55,6,-72,-34,97,4,-48,34,-98,-36,-48,-112,82,77,-88,-116,-121,44,-33,126,115,-114,30,121,57,65,121,-35,-3,-93,-44,18,92,115,-108,64,-23,115,-97,2,-113,70,-45,45,-21,36,101,68,121,28,-42,33,-65,-105,47,-36,27,-119,91,-17,87,114,122,8,84,-12,-105,31,-79,-126,-91,-110,-46,44,77,92,-75,50,10});
        }
    }

    private static String postFastOnKnownBase(String path, String jsonBody) {
        String cached = lastWorkingBase;
        if (cached != null) {
            try {
                String res = postJsonOkHttp(PRIMARY_CLIENT, cached + path, jsonBody);
                if (isValidJsonObject(res)) {
                    return res.trim();
                }
            } catch (Exception ignored) {}
            lastWorkingBase = null;
        }
        return postSafeNetworkDiscovery(path, jsonBody);
    }

    private static boolean isValidJsonObject(String s) {
        if (s == null) return false;
        String t = s.trim();
        return t.length() >= 2 && t.startsWith("{") && t.endsWith("}");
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

    private static String raceEndpointsParallel(final OkHttpClient client, final String[] endpoints, final String path, final String jsonBody, long totalWaitMs) {
        if (endpoints == null || endpoints.length == 0) {
            lastNetErrorCode = StrVault.d(41826, new byte[]{-92,-110,40,-64,124,-125,-20,-43,-123,-70});
            return null;
        }
        CompletionService<String[]> cs = new ExecutorCompletionService<>(raceExecutor);
        List<Future<String[]>> futures = new ArrayList<>(endpoints.length);

        for (final String base : endpoints) {
            futures.add(cs.submit(() -> {
                try {
                    String resp = postJsonOkHttp(client, base + path, jsonBody);
                    if (isValidJsonObject(resp)) {
                        return new String[]{base, resp.trim()};
                    }
                } catch (Throwable t) {
                    recordNetworkError(t);
                }
                return null;
            }));
        }

        long deadline = System.currentTimeMillis() + totalWaitMs;
        String winnerResp = null;
        try {
            for (int i = 0; i < futures.size(); i++) {
                long rem = deadline - System.currentTimeMillis();
                if (rem <= 0) break;
                Future<String[]> f = cs.poll(rem, TimeUnit.MILLISECONDS);
                if (f == null) break;
                try {
                    String[] pair = f.get();
                    if (pair != null && pair.length == 2 && isValidJsonObject(pair[1])) {
                        lastWorkingBase = pair[0];
                        winnerResp = pair[1];
                        break;
                    }
                } catch (Throwable ignored) {}
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } finally {
            for (Future<String[]> f : futures) {
                f.cancel(true);
            }
        }
        return winnerResp;
    }

    private static String postSafeNetworkDiscovery(final String path, final String jsonBody) {
        String cached = lastWorkingBase;
        if (cached != null) {
            try {
                String res = postJsonOkHttp(PRIMARY_CLIENT, cached + path, jsonBody);
                if (isValidJsonObject(res)) {
                    return res.trim();
                }
            } catch (Throwable t) {
                recordNetworkError(t);
            }
            lastWorkingBase = null;
        }

        String[] endpoints = getApiEndpoints();
        if (endpoints == null || endpoints.length == 0) {
            lastNetErrorCode = StrVault.d(45409, new byte[]{-6,5,-70,-2,118,-41,-119,-106,35,-20});
            return StrVault.d(48992, new byte[]{38,81,-40,-95,121,-50,23,-4,-124,78,-31,-60,-2,55,-48,47,-3,9,-73,69,26,56,43,82,-33,-16,-47,-90,90,81,-93});
        }

        lastNetErrorCode = StrVault.d(52575, new byte[]{-22,-104,-124,22,-11,-32,-66});
        // Round 1: Parallel race across ALL 8 ports with primary OkHttp client (respects VPN/system route, IPv4-first)
        String hit = raceEndpointsParallel(PRIMARY_CLIENT, endpoints, path, jsonBody, 9500L);
        if (hit != null) return hit;

        // Round 2: Direct NO_PROXY fallback on top 4 endpoints in case carrier transparent HTTP proxy dropped packets
        String[] top4 = new String[Math.min(4, endpoints.length)];
        System.arraycopy(endpoints, 0, top4, 0, top4.length);
        hit = raceEndpointsParallel(DIRECT_CLIENT, top4, path, jsonBody, 5000L);
        if (hit != null) return hit;

        return StrVault.d(56158, new byte[]{102,90,-120,67,123,-32,-40,60,99,54,100,-65,68,25,-74,81,-4,117,97,-93,43,43,118,-54,125,44,12,74,62,-116,84});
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

    private static String postJsonOkHttp(OkHttpClient client, String urlStr, String jsonBody) throws IOException {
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
        }

        Call call = client.newCall(rbld.build());
        try (Response resp = call.execute()) {
            if (hasMitmResponseHeader(resp)) {
                lastNetErrorCode = StrVault.d(11818, new byte[]{6,-101,-106,-24});
                return "";
            }
            ResponseBody rb = resp.body();
            if (rb == null) return "";
            try {
                java.util.Date srvDate = resp.headers().getDate(StrVault.d(45494, new byte[]{4,64,-104,60}));
                if (srvDate != null) recordServerClockMs(srvDate.getTime());
            } catch (Throwable ignored) {}
            String srvSigHdr = resp.header(StrVault.d(57873, new byte[]{-84,-23,106,-18,-108,72,97,-7,-62,-72,-119,-92,61,45,34}));
            lastServerSigHeader = (srvSigHdr != null) ? srvSigHdr.trim() : "";
            String text = rb.string();
            if (isValidJsonObject(text)) {
                if (!verifyAntiReplayResponse(text, sentNonce)) {
                    lastNetErrorCode = StrVault.d(15401, new byte[]{-68,124,78,92,-28,121});
                    return "";
                }
                return text;
            }
            if (resp.code() >= 500) {
                lastNetErrorCode = StrVault.d(18984, new byte[]{112,64,-74,-82,96}) + resp.code();
            }
            return "";
        }
    }
}
