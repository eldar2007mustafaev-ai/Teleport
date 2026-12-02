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

    private static final MediaType JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8");
    private static final Pattern KEY_EXTRACT_PATTERN = Pattern.compile("((?:TP|TRIAL|UNLIM)[A-Z0-9]*-[A-Z0-9]+(?:-[A-Z0-9]+)?(?:_[A-Z0-9]+)?)");
    private static final Pattern KEY_NO_DASH_PATTERN = Pattern.compile("^(TP(?:1D|7D|21D|30D|50D|90D|999D|LIFE)?|TRIAL|UNLIM)([A-Z]{3})([0-9]{6})$");

    private static final ExecutorService raceExecutor = Executors.newCachedThreadPool();

    private static final SecureRandom SECURE_RNG = new SecureRandom();

    private static String generateRequestNonce() {
        byte[] b = new byte[12];
        SECURE_RNG.nextBytes(b);
        StringBuilder sb = new StringBuilder(24);
        for (byte x : b) sb.append(String.format(Locale.US, "%02x", x & 0xFF));
        return sb.toString();
    }

    private static boolean isLoopbackOrSpoofIp(InetAddress addr) {
        if (addr == null) return true;
        if (addr.isLoopbackAddress() || addr.isAnyLocalAddress() || addr.isLinkLocalAddress()) return true;
        String ip = addr.getHostAddress();
        return ip != null && (ip.startsWith("127.") || ip.equals("0.0.0.0") || ip.equals("10.0.2.2") || ip.equals("::1"));
    }

    private static final Dns IPV4_FIRST_DNS = hostname -> {
        List<InetAddress> all = Dns.SYSTEM.lookup(hostname);
        List<InetAddress> v4 = new ArrayList<>();
        List<InetAddress> other = new ArrayList<>();
        for (InetAddress addr : all) {
            if (isLoopbackOrSpoofIp(addr)) {
                throw new UnknownHostException("MITM_LOCAL_BLOCKED");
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
                    .header("Accept", "application/json")
                    .header("X-Client-Build", String.valueOf(CLIENT_BUILD_VERSION))
                    .header("Connection", "close")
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
    private static volatile String lastNetErrorCode = "TIMEOUT";
    private static volatile String lastServerSigHeader = "";
    private static volatile String lastIssuedNativeTicket = "";
    public static String getLastIssuedNativeTicket() { return lastIssuedNativeTicket; }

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
        String code = lastNetErrorCode == null ? "TIMEOUT" : lastNetErrorCode;
        if ("HOST_EMPTY".equals(code)) {
            return StrVault.d(29928, new byte[]{82,38,-17,33,57,112,-126,64,-124,-119,-82,-36,-114,-14,-89,-63,27,70,-18,38,-30,-125,14,-60,33,-125,106,109,-51,-85,-115,43,-48,-58,-96,82,127,101,-116,28,47,33,84,-106,4,67,-36,89,-29,58,57,-76,120,-105,-22,-109,-106,-2,-11,-13,90,119,-10,53,-17,-6,9,54,8,102,-41,-124,42,-112,-42,108,-35,119,-25,127,67,79,-79,-68,-5,29,-2,-102,126,88,-60,76,23,107,117,-13,-56,-33,31,70,57,118,47,-37,-128,6,-102,30,113,-126,-100,77,-28,82,82,87,92,27,-101,90,127,-38,-23,-123,-19,-84,-15,58,-31,-60,-23});
        }
        if ("REFUSED".equals(code)) {
            return StrVault.d(29969, new byte[]{-43,-16,-79,-69,-13,-77,63,120,20,33,-85,-121,119,-46,4,8,98,49,-55,15,33,-107,-128,-90,-71,57,91,-117,12,-49,44,-28,28,-52,-55,76,-36,-47,73,-54,55,-43,94,-56,-123,-37,-82,-74,120,-73,7,17,91,94,112,-103,13,-29,-31,99,-20,98,-104,-78,-109,-43,-42,40,-69,113,-59,-55,-103,26,69,91,-1,-80,12,48,17,-106,85,-127,-112,29,-30,-24,41,38,3,-24,-81,-45,11,-103,-110,26,38,74,44,-101,-46,-84,-70,-88,44});
        }
        if ("RESET".equals(code)) {
            return StrVault.d(30010, new byte[]{-79,121,90,-31,-92,73,-37,-126,37,8,-101,22,112,92,12,60,-88,109,-125,60,92,-96,-30,-25,-117,116,87,-75,-37,108,-20,-128,56,31,19,-43,50,54,70,-20,3,5,-72,93,-113,59,55,28,-17,76,-56,-101,115,-56,-32,118,72,-113,119,-105,-111,74,-37,-112,-74,110,92,45,4,51,-62,77,-120,91,97,41,-115,-59,105,110,95,-105,123,-115,55,-49,122,-70,72,74,117,47,119,-14,52,-46,-18,80,78,-12,-125,-80,121,81,88,121,3,-81,122,38,121,11,44,-125,61,-74,18,13,-56,-124,14,8,43,76});
        }
        if ("DNS".equals(code) || "NO_ROUTE".equals(code)) {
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
                .replaceAll("\\s+", "");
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
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "invalid_hash";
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
                        String[] sub = trimmed.split("\\|");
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
            set.add("hw7744aabb1122cc");
        }
        return new ArrayList<>(set);
    }

    private static boolean isResponseSuccess(JSONObject res) {
        if (res == null) return false;
        String status = res.optString("status", "");
        boolean blocked = res.optBoolean("blocked", false)
                || "expired".equalsIgnoreCase(status)
                || "blocked".equalsIgnoreCase(status)
                || "banned".equalsIgnoreCase(status)
                || "device_mismatch".equalsIgnoreCase(status);
        return (res.optBoolean("ok", false)
                || "ok".equalsIgnoreCase(status)
                || "active".equalsIgnoreCase(status)
                || "success".equalsIgnoreCase(status)) && !blocked;
    }

    private static JSONObject buildAuthPayload(String action, String cleanKey, String hwid, String cleanNick) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("action", action);
        payload.put("key", cleanKey);
        payload.put("license_key", cleanKey);
        payload.put("android_id", hwid);
        payload.put("hwid", hwid);
        payload.put("device_id", hwid);
        if (cleanNick != null) {
            payload.put("nickname", cleanNick);
            payload.put("username", cleanNick);
        }
        String nonce = GlMetricsBridge.isLoaded() ? GlMetricsBridge.m35(cleanKey, hwid) : "";
        if (nonce == null || nonce.isEmpty()) nonce = generateRequestNonce();
        long clientTs = System.currentTimeMillis() / 1000L;
        payload.put(StrVault.d(57889, new byte[]{29,93,-18,-44,-37,73,109,-85,68,113,-43,-109}), nonce);
        payload.put("client_ts", clientTs);
        payload.put("build_version", CLIENT_BUILD_VERSION);
        payload.put("sign", sha256(cleanKey + ":" + hwid + ":" + CLIENT_BUILD_VERSION + ":" + getClientSalt()));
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
            String cleanNick = (nickname == null || nickname.trim().isEmpty()) ? "dare" : nickname.trim();
            List<String> candidates = parseCandidates(androidId);

            String firstHwid = candidates.get(0);
            JSONObject firstPayload = buildAuthPayload("activate", cleanKey, firstHwid, cleanNick);
            String firstRaw = postSafeNetworkDiscovery(NativeGuard.getSecretSlot(10), firstPayload.toString());

            if (firstRaw == null || firstRaw.isEmpty() || firstRaw.contains("\"offline\"")) {
                JSONObject off = new JSONObject();
                off.put("status", "offline");
                off.put("ok", false);
                off.put("blocked", false);
                off.put("message", buildOfflineDiagnosticMessage());
                return off.toString();
            }

            String lastRawResponse = firstRaw;
            try {
                JSONObject firstRes = new JSONObject(firstRaw);
                if (isResponseSuccess(firstRes) && verifyAndSealInNative(cleanKey, firstHwid, firstPayload, firstRaw)) {
                    sessionVerified = true;
                    firstRes.put(StrVault.d(53777, new byte[]{115,74,27,106,-72,-127,81,-40,-116,-12,-116,94,-33,-84}), lastIssuedNativeTicket);
                    firstRes.put("status", "ok");
                    firstRes.put("ok", true);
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
                    JSONObject actPayload = buildAuthPayload("activate", cleanKey, candidateHwid, cleanNick);
                    String rawAct = postFastOnKnownBase(NativeGuard.getSecretSlot(10), actPayload.toString());
                    if (rawAct != null && rawAct.startsWith("{") && !rawAct.contains("\"offline\"")) {
                        lastRawResponse = rawAct;
                        JSONObject resAct = new JSONObject(rawAct);
                        if (isResponseSuccess(resAct) && verifyAndSealInNative(cleanKey, candidateHwid, actPayload, rawAct)) {
                            sessionVerified = true;
                            resAct.put(StrVault.d(53777, new byte[]{115,74,27,106,-72,-127,81,-40,-116,-12,-116,94,-33,-84}), lastIssuedNativeTicket);
                            resAct.put("status", "ok");
                            resAct.put("ok", true);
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
                    return "{\"status\":\"error\",\"ok\":false,\"message\":\"Ошибка проверки нативной сессии — попробуйте ещё раз\"}";
                }
            } catch (Exception ignored) {}
            return lastRawResponse;
        } catch (Exception e) {
            return "{\"status\":\"offline\",\"ok\":false,\"blocked\":false,\"message\":\"" + buildOfflineDiagnosticMessage().replace("\"", "'") + "\"}";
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
            JSONObject firstPayload = buildAuthPayload("verify", cleanKey, firstHwid, null);
            String firstRaw = postSafeNetworkDiscovery(NativeGuard.getSecretSlot(11), firstPayload.toString());

            if (firstRaw == null || firstRaw.isEmpty() || firstRaw.contains("\"offline\"")) {
                return StrVault.d(30256, new byte[]{13,32,29,-12,40,16,117,-124,51,43,22,-74,21,71,80,121,-18,115,46,12,40,10,73,-122,61,105,68,23,-109,-99,18,-82,1,-34,66,18,-12,124,107,121,-39,101,95,-125,-3,20,54,-77,-59,-63,54,-20,-65,75,-74,12,106,49,81,77,-50,8,-27,6,-59,5,-88,-46,45,19,42,-2,46,127,-96,41,43,-119,-110,-8,-64,-31,-95,-50,-102,-17,-26,62,-3,82,56,55,106,-31,49,-96,-23,-80,-82,-50,76,-109,2,-95,121,-10,-29});
            }

            JSONObject lastRes = new JSONObject(firstRaw);
            if (isResponseSuccess(lastRes) && verifyAndSealInNative(cleanKey, firstHwid, firstPayload, firstRaw)) {
                sessionVerified = true;
                lastRes.put(StrVault.d(53777, new byte[]{115,74,27,106,-72,-127,81,-40,-116,-12,-116,94,-33,-84}), lastIssuedNativeTicket);
                lastRes.put("status", "ok");
                lastRes.put("ok", true);
                if (!lastRes.has(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}))) {
                    lastRes.put(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}), firstHwid);
                }
                return lastRes.toString();
            }

            int limit = Math.min(candidates.size(), 4);
            for (int i = 1; i < limit; i++) {
                String candidateHwid = candidates.get(i);
                try {
                    JSONObject payload = buildAuthPayload("verify", cleanKey, candidateHwid, null);
                    String raw = postFastOnKnownBase(NativeGuard.getSecretSlot(11), payload.toString());
                    if (raw != null && raw.startsWith("{") && !raw.contains("\"offline\"")) {
                        JSONObject res = new JSONObject(raw);
                        lastRes = res;
                        if (isResponseSuccess(res) && verifyAndSealInNative(cleanKey, candidateHwid, payload, raw)) {
                            sessionVerified = true;
                            res.put(StrVault.d(53777, new byte[]{115,74,27,106,-72,-127,81,-40,-116,-12,-116,94,-33,-84}), lastIssuedNativeTicket);
                            res.put("status", "ok");
                            res.put("ok", true);
                            if (!res.has(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}))) {
                                res.put(StrVault.d(57905, new byte[]{78,64,0,-57,37,91,120,108,122,113,-84,83}), candidateHwid);
                            }
                            return res.toString();
                        }
                    }
                } catch (Exception ignored) {}
            }

            String status = lastRes.optString("status", "");
            if ("expired".equalsIgnoreCase(status) || "banned".equalsIgnoreCase(status) || "blocked".equalsIgnoreCase(status)) {
                sessionVerified = false;
                TeleportEngine.stopTeleport();
                String msg = lastRes.optString("message", StrVault.d(30297, new byte[]{-110,64,-85,-1,77,120,52,12,80,-122,108,101,-65,-40,-69,63,123,-40,125,92,-19,102,-46,-25,-76,57,10,34,-12,-19,-120,37,-36,-32,-30,101,-28,-93,-123,40,79,60,95,15,-59,13,-110,-52,-57,37,-2,-29,115,-127,29,127,37,-90,88,-121,-65,-110,-3,3,55,-112,-41,65,10,1,74,70,24,84,-73,-69,49,-87,-18,-116,103,97,28,-103,78}));
                return "{\"status\":\"blocked\",\"ok\":false,\"blocked\":true,\"message\":\"" + msg.replace("\"", "'") + "\"}";
            }

            if (isResponseSuccess(lastRes)) {
                return "{\"status\":\"error\",\"ok\":false,\"message\":\"Ошибка проверки нативной сессии\"}";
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
            String shareCode = "SO2-" + hashPart.substring(0, 4);

            JSONObject payload = new JSONObject();
            payload.put("action", "upload_cloud_config");
            payload.put("key", normalizeKeyInput(key));
            payload.put("android_id", primaryHwid);
            payload.put("share_code", shareCode);
            payload.put("title", title == null ? "TELEPORT PRO" : title);
            payload.put("preset", presetJson);
            payload.put("build_version", CLIENT_BUILD_VERSION);

            try {
                String raw = postSafeNetworkDiscovery(NativeGuard.getSecretSlot(12), payload.toString());
                if (raw != null && raw.startsWith("{")) {
                    JSONObject res = new JSONObject(raw);
                    if (res.has("share_code")) {
                        shareCode = res.optString("share_code", shareCode);
                    }
                }
            } catch (Exception ignored) {}

            JSONObject out = new JSONObject();
            out.put("status", "ok");
            out.put("ok", true);
            out.put("share_code", shareCode);
            out.put("message", StrVault.d(30379, new byte[]{-53,72,46,76,125,-82,-103,17,20,-16,28,-23,-60,-96,-120,90,74,-43,58,23,3,84,45,-12,-50,-124,-16,-125,83,-104,-53,126,21,-69,-8,17,-88,12,87}) + shareCode);
            return out.toString();
        } catch (Exception e) {
            return StrVault.d(30420, new byte[]{36,-121,77,-51,35,-18,-34,-124,-72,119,46,-22,111,-37,-83,96,-48,48,85,-15,47,52,1,19,-113,26,-97,-26,107,8,-65,58,-71,-60,62,68,-98,-17,-95,66,75,-124,-123,71,-94,22,-54,-127,60,50,-10,-90,114,42,87,24,95,25,-43,25,86,98,-40,3,-9,-116,76,87,-56,20,44,51,-96,84,-100,-29,-49,80,-67,-125,-101,127,-41,-1,-27,-59,20,123,-33,-13,55,-54,30,108,-20});
        }
    }

    public static String downloadCloudPresetByCode(String key, String androidId, String shareCode) {
        try {
            List<String> candidates = parseCandidates(androidId);
            JSONObject payload = new JSONObject();
            payload.put("action", "get_cloud_config");
            payload.put("key", normalizeKeyInput(key));
            payload.put("android_id", candidates.get(0));
            payload.put("share_code", shareCode == null ? "" : shareCode.trim().toUpperCase(Locale.US));
            payload.put("build_version", CLIENT_BUILD_VERSION);

            String raw = postSafeNetworkDiscovery(NativeGuard.getSecretSlot(12), payload.toString());
            if (raw != null && raw.startsWith("{") && !raw.contains("\"offline\"")) {
                return raw;
            }
            return StrVault.d(30461, new byte[]{-56,75,-64,87,78,60,61,84,-109,-45,75,-128,-80,-110,18,82,37,116,100,74,91,-117,-26,127,-49,-13,-127,12,108,72,31,34,-127,75,-125,-55,35,101,79,50,-79,-109,72,22,126,-21,30,-34,-91}) + shareCode + StrVault.d(30502, new byte[]{-15,-3,45,-84,34,97,76,120,122,-75,-100,67,110,-49,77,30,-12,73,-50,-8,-64,108,-107,35,-10,22,-19,-63,-112,-10,-96,-119,49,-96,-83});
        } catch (Exception e) {
            return StrVault.d(30543, new byte[]{1,17,-43,-10,-87,9,-20,113,-100,-94,-54,96,-115,-64,-52,38,-3,105,30,23,-67,125,-47,10,-127,15,-5,-55,-104,-87,86,-20,-119,-128,89,-7,121,85,-9,82,27,-123,-33,-9,91,8,2,-58,-39}) + shareCode + StrVault.d(30584, new byte[]{101,-92,90,-35,-32,-36,-112,-75,36,-97,-122,6,-51,4,80,-109,106,88,52,-58,-80,27,47,-87,-14,-93,29,-89,-110,20,37,8,46,-6,69});
        }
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
            lastNetErrorCode = "TIMEOUT";
        } else if (t instanceof ConnectException) {
            lastNetErrorCode = "REFUSED";
        } else if (t instanceof NoRouteToHostException) {
            lastNetErrorCode = "NO_ROUTE";
        } else if (t instanceof UnknownHostException) {
            lastNetErrorCode = "DNS";
        } else if (t instanceof SocketException) {
            lastNetErrorCode = "RESET";
        } else {
            String msg = t.getMessage() == null ? "" : t.getMessage().toLowerCase(Locale.US);
            if (msg.contains("reset") || msg.contains("eof")) lastNetErrorCode = "RESET";
            else if (msg.contains("refused")) lastNetErrorCode = "REFUSED";
            else if (msg.contains("timeout") || msg.contains("timed out")) lastNetErrorCode = "TIMEOUT";
        }
    }

    private static String raceEndpointsParallel(final OkHttpClient client, final String[] endpoints, final String path, final String jsonBody, long totalWaitMs) {
        if (endpoints == null || endpoints.length == 0) {
            lastNetErrorCode = "HOST_EMPTY";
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
        if (endpoints.length == 0) {
            lastNetErrorCode = "HOST_EMPTY";
            return "{\"status\":\"offline\",\"ok\":false}";
        }

        lastNetErrorCode = "TIMEOUT";
        // Round 1: Parallel race across ALL 8 ports with primary OkHttp client (respects VPN/system route, IPv4-first)
        String hit = raceEndpointsParallel(PRIMARY_CLIENT, endpoints, path, jsonBody, 9500L);
        if (hit != null) return hit;

        // Round 2: Direct NO_PROXY fallback on top 4 endpoints in case carrier transparent HTTP proxy dropped packets
        String[] top4 = new String[Math.min(4, endpoints.length)];
        System.arraycopy(endpoints, 0, top4, 0, top4.length);
        hit = raceEndpointsParallel(DIRECT_CLIENT, top4, path, jsonBody, 5000L);
        if (hit != null) return hit;

        return "{\"status\":\"offline\",\"ok\":false}";
    }

    private static boolean hasMitmResponseHeader(Response resp) {
        if (resp == null) return false;
        String[] badHeaders = new String[]{
            "X-Mitmproxy", "X-Charles", "X-Reqable", "X-HttpCanary", "X-Fiddler", "X-Proxy-By"
        };
        for (String h : badHeaders) {
            if (resp.header(h) != null) return true;
        }
        String srv = resp.header("Server");
        if (srv != null) {
            String sl = srv.toLowerCase(Locale.US);
            if (sl.contains("mitmproxy") || sl.contains("charles") || sl.contains("reqable") || sl.contains("httpcanary") || sl.contains("fiddler")) {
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
                String echoed = obj.optString(StrVault.d(57889, new byte[]{29,93,-18,-44,-37,73,109,-85,68,113,-43,-109}), obj.optString("nonce", ""));
                if (!echoed.isEmpty() && !sentNonce.equals(echoed)) {
                    return false;
                }
            }
            // If server returns server_ts, reject stale replayed captures (> 24h drift)
            long srvTs = obj.optLong("server_ts", 0L);
            if (srvTs > 1_600_000_000L) {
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
                .header("Accept", "application/json")
                .header("X-Client-Build", String.valueOf(CLIENT_BUILD_VERSION))
                .header("Connection", "close");
        if (!sentNonce.isEmpty()) {
            rbld.header(StrVault.d(57857, new byte[]{-81,-27,-39,39,85,-12,73,-121,-33,43}), sentNonce);
        }

        Call call = client.newCall(rbld.build());
        try (Response resp = call.execute()) {
            if (hasMitmResponseHeader(resp)) {
                lastNetErrorCode = "MITM";
                return "";
            }
            ResponseBody rb = resp.body();
            if (rb == null) return "";
            String srvSigHdr = resp.header(StrVault.d(57873, new byte[]{-84,-23,106,-18,-108,72,97,-7,-62,-72,-119,-92,61,45,34}));
            lastServerSigHeader = (srvSigHdr != null) ? srvSigHdr.trim() : "";
            String text = rb.string();
            if (isValidJsonObject(text)) {
                if (!verifyAntiReplayResponse(text, sentNonce)) {
                    lastNetErrorCode = "REPLAY";
                    return "";
                }
                return text;
            }
            if (resp.code() >= 500) {
                lastNetErrorCode = "HTTP_" + resp.code();
            }
            return "";
        }
    }
}
