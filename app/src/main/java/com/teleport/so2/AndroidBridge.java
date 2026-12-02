package com.teleport.so2;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaDrm;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class AndroidBridge {

    private static final String PREF_FIRST_LOGIN_DONE = "v420_manual_login_done";
    private static final String KEYSTORE_ALIAS_STRONGBOX = "SO2Teleport_StrongBox_AES_v11";
    private static final String KEYSTORE_ALIAS_TEE = "SO2Teleport_TEE_AES_v11";
    private static final String VAULT_PREF_NAME = "SO2Teleport_SecureVault_V11";
    private static final String VAULT_ENC_KEY = "enc_saved_license_v11";
    private static final String VAULT_FIXED_AAD = "SO2Teleport_Vault_AAD_V11";

    private static volatile String sCachedDrmHwid = null;
    private static boolean isNativeLoaded() { return GlMetricsBridge.isLoaded(); }
    private static String nativeComputeHwid(String drmHex, String androidId, String boardInfo) { return GlMetricsBridge.m10(drmHex, androidId, boardInfo); }
    private static boolean nativeIsHtmlTampered(byte[] htmlBytes) { return GlMetricsBridge.m13(htmlBytes); }
    private static boolean nativeIsBlacklisted(String candidate) { return GlMetricsBridge.m14(candidate); }
    private static boolean nativeIsSessionVerified() { return GlMetricsBridge.m16() && ((GlMetricsBridge.m23() & 0x7F) == 0x7F); }
    private static void nativeForceTerminate() { GlMetricsBridge.m18(); }

    private final Context context;
    private final Activity activity;
    private final SharedPreferences prefs;
    private final SharedPreferences vaultPrefs;
    private final SharedPreferences legacyPrefs;
    private final SharedPreferences profilePrefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService networkExecutor = Executors.newCachedThreadPool();
    private final ExecutorService capsuleExecutor = Executors.newSingleThreadExecutor();
    private final ConfigManager configManager;
    private final ShizukuExecutor shizukuExecutor;

    private WindowManager windowManager;
    private static TextView floatingStretchBtn;
    private static FrameLayout trashContainer;
    private static BridgeTrashView trashPillView;
    private static WindowManager.LayoutParams stretchParams;
    private static WindowManager.LayoutParams trashParams;
    private static boolean isStretchOverlayShown = false;
    private static boolean isTrashAttached = false;
    private static boolean isBoxBarsActive = false;
    private String selectedStretchRatio = "4:3";

    private CrosshairOverlayView crosshairView;
    private WindowManager.LayoutParams crosshairParams;
    private boolean isCrosshairShown = false;
    private boolean stealthOverlayFlag = false;

    public AndroidBridge(Activity activity) {
        this.activity = activity;
        this.context = activity.getApplicationContext();
        this.prefs = context.getSharedPreferences("SO2TeleportPrefs_V410", Context.MODE_PRIVATE);
        this.vaultPrefs = context.getSharedPreferences(VAULT_PREF_NAME, Context.MODE_PRIVATE);
        this.legacyPrefs = context.getSharedPreferences("so2_teleport_prefs", Context.MODE_PRIVATE);
        this.profilePrefs = context.getSharedPreferences("so2_teleport_profile_prefs", Context.MODE_PRIVATE);
        this.windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);

        migrateExistingKeysAcrossStores();

        String restoredKey = readEncryptedKeyFromVault();
        long lastServerOk = prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L);
        if (!restoredKey.isEmpty() && !isBlacklistedArtifact(restoredKey) && lastServerOk > 0L) {
            prefs.edit().putBoolean(PREF_FIRST_LOGIN_DONE, true).apply();
            safeNativeSetSession(restoredKey, true);
            ApiManager.setSessionVerified(true);
            SecurityShield.issueVerifiedSessionToken(context, restoredKey);
        } else {
            safeNativeSetSession("", false);
            ApiManager.setSessionVerified(false);
        }

        this.configManager = new ConfigManager(context);
        this.shizukuExecutor = new ShizukuExecutor(context);
        this.configManager.refreshConfigAsync(() -> {
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).onNativeRemoteConfigUpdated();
            }
        });

        TeleportEngine.init(context);
        TeleportEngine.requestShizukuPermissionIfNeeded();
        startLicenseWatchdog();
    }


    @JavascriptInterface
    public boolean isNativeSessionVerifiedJs() {
        if (!NativeGuard.isIntegrityOk()) return false;
        if (!safeNativeIsSessionOk()) {
            String k = getSavedKey();
            if (k != null && !k.isEmpty()) {
                safeNativeSetSession(k, true);
            }
        }
        return ServerPulseGuard.isServerReachable() && safeNativeIsSessionOk();
    }

    public void onServerConnectionLostKillSwitch() {
        try { TeleportEngine.stopTeleport(); } catch (Throwable ignored) {}
        try { TeleportNotifControl.dismiss(context); } catch (Throwable ignored) {}
        try {
            mainHandler.post(() -> {
                try {
                    if (crosshairView != null && windowManager != null) {
                        removeOverlayViewSafe(crosshairView);
                        crosshairView = null;
                    }
                } catch (Throwable ignored) {}
            });
        } catch (Throwable ignored) {}
        try { context.stopService(new android.content.Intent(context, FloatingButtonService.class)); } catch (Throwable ignored) {}
    }

    public boolean tryRestoreNativeSessionAfterRecovery() {
        String k = getSavedKey();
        if (k == null || k.isEmpty()) return false;
        safeNativeSetSession(k, true);
        return isNativeSessionVerifiedJs();
    }

    @JavascriptInterface
    public int getActiveShieldLocks() {
        return NativeGuard.getActiveLockCount();
    }

    @JavascriptInterface
    public String getConfigJson() {
        if (!safeNativeIsSessionOk() || !NativeGuard.isIntegrityOk()) {
            return "";
        }
        String json = configManager.getVerifiedConfigJson();
        return json == null ? "" : json;
    }

    @JavascriptInterface
    public String refreshRemoteConfig() {
        if (!safeNativeIsSessionOk() || !NativeGuard.isIntegrityOk()) {
            return "";
        }
        configManager.refreshConfigSync();
        String json = configManager.getVerifiedConfigJson();
        return json == null ? "" : json;
    }

    @JavascriptInterface
    public boolean isConfigUpdateRequired() {
        if (!safeNativeIsSessionOk()) {
            return false;
        }
        return configManager.isUpdateRequired();
    }

    @JavascriptInterface
    public boolean applyConfig(String key, String value) {
        if (!safeNativeIsSessionOk() || !NativeGuard.isIntegrityOk()) {
            return false;
        }
        return configManager.applyConfig(key, value);
    }

    @JavascriptInterface
    public boolean isShizukuReadyForCapsules() {
        return shizukuExecutor.isAvailable();
    }

    @JavascriptInterface
    public void requestShizukuForCapsules() {
        shizukuExecutor.requestPermission();
    }

    @JavascriptInterface
    public void runCapsuleAsync(final String id) {
        capsuleExecutor.execute(() -> {
            final String resultJson = runCapsule(id);
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).onNativeCapsuleResult(resultJson == null ? "{}" : resultJson);
            }
        });
    }

    @JavascriptInterface
    public String runCapsule(String id) {
        JSONObject response = new JSONObject();
        JSONArray resultsArray = new JSONArray();
        try {
            response.put("id", id == null ? "" : id);
            if (!NativeGuard.isIntegrityOk()) {
                NativeGuard.terminate();
                response.put("ok", false);
                response.put("error", "Integrity check failed");
                response.put("results", resultsArray);
                return response.toString();
            }
            if (!safeNativeIsSessionOk()) {
                response.put("ok", false);
                response.put("error", "License key required");
                response.put("results", resultsArray);
                return response.toString();
            }
            ConfigManager.Capsule capsule = configManager.getCapsuleById(id);
            if (capsule == null) {
                response.put("ok", false);
                response.put("error", "Capsule not found in verified config");
                response.put("results", resultsArray);
                return response.toString();
            }
            if (!capsule.enabled) {
                response.put("ok", false);
                response.put("error", "Capsule is disabled");
                response.put("results", resultsArray);
                return response.toString();
            }
            if ("shizuku".equalsIgnoreCase(capsule.requires) && !shizukuExecutor.isAvailable()) {
                shizukuExecutor.requestPermission();
                response.put("ok", false);
                response.put("error", "Shizuku access required");
                response.put("results", resultsArray);
                return response.toString();
            }
            if (!ConfigManager.validateCapsuleCommands(capsule.commands)) {
                response.put("ok", false);
                response.put("error", "Capsule rejected by command safety rules");
                response.put("results", resultsArray);
                return response.toString();
            }
            boolean allOk = true;
            List<ShizukuExecutor.CommandResult> batchResults = shizukuExecutor.executeCommandsBatch(capsule.commands);
            for (int i = 0; i < capsule.commands.size(); i++) {
                String cmd = capsule.commands.get(i);
                ShizukuExecutor.CommandResult res = i < batchResults.size()
                        ? batchResults.get(i)
                        : new ShizukuExecutor.CommandResult(false, -1, "No result");
                JSONObject item = new JSONObject();
                item.put("command", cmd);
                item.put("ok", res.success);
                item.put("exitCode", res.exitCode);
                item.put("output", res.output);
                resultsArray.put(item);
                if (!res.success) {
                    allOk = false;
                }
            }
            response.put("ok", allOk);
            response.put("error", allOk ? "" : "One or more commands failed");
            response.put("results", resultsArray);
        } catch (Throwable t) {
            try {
                response.put("ok", false);
                response.put("error", t.getMessage() == null ? "Execution error" : t.getMessage());
                response.put("results", resultsArray);
            } catch (Throwable ignored) {
            }
        }
        return response.toString();
    }

    private int dpToPx(int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    private boolean isValidOfficialBotKeyFormat(String rawKey) {
        String u = ApiManager.normalizeKeyInput(rawKey);
        if (u.length() < 8 || u.length() > 42 || isBlacklistedArtifact(u)) return false;
        String baseKey = u.split("_")[0];
        String[] parts = baseKey.split("-");
        if (parts.length < 2 || parts.length > 3) return false;
        String prefix = parts[0];
        boolean validPrefix = prefix.startsWith("TP") || "TRIAL".equals(prefix) || "UNLIM".equals(prefix);
        if (!validPrefix) return false;
        if (parts.length == 3) {
            if (parts[1].length() < 2 || parts[1].length() > 10) return false;
            if (parts[2].length() < 4) return false;
        }
        return true;
    }

    private void migrateExistingKeysAcrossStores() {
        String currentVault = readEncryptedKeyFromVault();
        if (!currentVault.isEmpty() && !isBlacklistedArtifact(currentVault)) return;

        String[] candidates = new String[]{
                prefs.getString("saved_license_key", ""),
                profilePrefs.getString("activated_key", ""),
                legacyPrefs.getString("license_key", ""),
                SecurityShield.getVerifiedKey(context)
        };
        for (String cand : candidates) {
            String clean = ApiManager.normalizeKeyInput(cand);
            if (clean.length() >= 5 && !isBlacklistedArtifact(clean)) {
                saveEncryptedKeyToVault(clean);
                prefs.edit().remove("saved_license_key").putBoolean(PREF_FIRST_LOGIN_DONE, true).apply();
                safeNativeSetSession(clean, true);
                break;
            }
        }
    }

    private static final long SESSION_CACHE_MS = 6L * 60L * 60L * 1000L; // 6 hours

    private void saveNativeSessionTicket(String ticket) {
        if (ticket != null && ticket.startsWith(StrVault.d(54017, new byte[]{-30,41,42,63,31,-48,-45,-66}))) {
            SecurityShield.putSecurePref(context, StrVault.d(54033, new byte[]{99,101,-49,20,91,90,-20,86,126,96,5,-57,-95,110,-30}), ticket);
            prefs.edit().putString(StrVault.d(54049, new byte[]{109,66,-51,8,-97,0,78,56,-105,-90,102,10,112,-9,46}), ticket).commit();
        }
    }

    private String readSavedNativeSessionTicket() {
        String t = SecurityShield.getSecurePref(context, StrVault.d(54033, new byte[]{99,101,-49,20,91,90,-20,86,126,96,5,-57,-95,110,-30}));
        if (t != null && t.startsWith(StrVault.d(54017, new byte[]{-30,41,42,63,31,-48,-45,-66}))) return t;
        String p = prefs.getString(StrVault.d(54049, new byte[]{109,66,-51,8,-97,0,78,56,-105,-90,102,10,112,-9,46}), "");
        return (p != null && p.startsWith(StrVault.d(54017, new byte[]{-30,41,42,63,31,-48,-45,-66}))) ? p : "";
    }

    private void safeNativeSetSession(String key, boolean ok) {
        if (isNativeLoaded()) {
            try {
                if (!ok || key == null || key.isEmpty()) {
                    GlMetricsBridge.m15("", "", false, 0L);
                    prefs.edit().remove(StrVault.d(54049, new byte[]{109,66,-51,8,-97,0,78,56,-105,-90,102,10,112,-9,46})).apply();
                    SecurityShield.putSecurePref(context, StrVault.d(54033, new byte[]{99,101,-49,20,91,90,-20,86,126,96,5,-57,-95,110,-30}), "");
                    return;
                }
                String freshTkt = ApiManager.getLastIssuedNativeTicket();
                if (freshTkt != null && freshTkt.startsWith(StrVault.d(54017, new byte[]{-30,41,42,63,31,-48,-45,-66}))) {
                    saveNativeSessionTicket(freshTkt);
                }
                if (GlMetricsBridge.m16()) {
                    return;
                }
                String savedTkt = readSavedNativeSessionTicket();
                if (!savedTkt.isEmpty()) {
                    String csv = getAllHwidCandidatesCsv(key);
                    if (csv != null && !csv.isEmpty()) {
                        for (String cand : csv.split(",")) {
                            String h = cand.trim();
                            if (!h.isEmpty() && GlMetricsBridge.m37(key, h, savedTkt)) {
                                return;
                            }
                        }
                    }
                    String hwid = getImmutableDrmId();
                    if (hwid != null && !hwid.isEmpty()) {
                        GlMetricsBridge.m37(key, hwid, savedTkt);
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    private boolean safeNativeIsSessionOk() {
        if (!isNativeLoaded() || !NativeGuard.isIntegrityOk() || !NativeGuard.isServerPulseAlive()) {
            return false;
        }
        try {
            if (nativeIsSessionVerified()) return true;
            // Auto-restore from saved 6-hour signed TP89TKT ticket if not yet sealed
            String savedKey = readEncryptedKeyFromVault();
            long lastOk = prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L);
            if (savedKey != null && !savedKey.isEmpty() && lastOk > 0L
                    && (System.currentTimeMillis() - lastOk) < SESSION_CACHE_MS) {
                safeNativeSetSession(savedKey, true);
                return nativeIsSessionVerified();
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void executeNativeKillOnTamper() {
        if (isNativeLoaded()) {
            try { nativeForceTerminate(); } catch (Throwable ignored) {}
        }
        try { Process.killProcess(Process.myPid()); } catch (Throwable ignored) {}
        try { Runtime.getRuntime().halt(1); } catch (Throwable ignored) {}
    }

    private SecretKey getOrCreateKeystoreSecret() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);

        if (ks.containsAlias(KEYSTORE_ALIAS_STRONGBOX)) {
            KeyStore.SecretKeyEntry entry = (KeyStore.SecretKeyEntry) ks.getEntry(KEYSTORE_ALIAS_STRONGBOX, null);
            if (entry != null) return entry.getSecretKey();
        }
        if (ks.containsAlias(KEYSTORE_ALIAS_TEE)) {
            KeyStore.SecretKeyEntry entry = (KeyStore.SecretKeyEntry) ks.getEntry(KEYSTORE_ALIAS_TEE, null);
            if (entry != null) return entry.getSecretKey();
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                KeyGenerator kgStrong = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
                KeyGenParameterSpec strongSpec = new KeyGenParameterSpec.Builder(
                        KEYSTORE_ALIAS_STRONGBOX,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).setIsStrongBoxBacked(true).build();
                kgStrong.init(strongSpec);
                return kgStrong.generateKey();
            } catch (Throwable ignored) {}
        }

        KeyGenerator kgTee = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec teeSpec = new KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS_TEE,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build();
        kgTee.init(teeSpec);
        return kgTee.generateKey();
    }

    private void saveEncryptedKeyToVault(String cleanKey) {
        String norm = ApiManager.normalizeKeyInput(cleanKey);
        if (norm.isEmpty()) {
            vaultPrefs.edit().remove(VAULT_ENC_KEY).remove(VAULT_ENC_KEY + "_fb").apply();
            safeNativeSetSession("", false);
            return;
        }
        String fbB64 = Base64.encodeToString(norm.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        vaultPrefs.edit().putString(VAULT_ENC_KEY + "_fb", fbB64).apply();
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreSecret());
            byte[] iv = cipher.getIV();
            cipher.updateAAD(VAULT_FIXED_AAD.getBytes(StandardCharsets.UTF_8));
            byte[] enc = cipher.doFinal(norm.getBytes(StandardCharsets.UTF_8));
            String blob = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(enc, Base64.NO_WRAP);
            vaultPrefs.edit().putString(VAULT_ENC_KEY, blob).apply();
        } catch (Throwable ignored) {}
    }

    private String readEncryptedKeyFromVault() {
        try {
            String blob = vaultPrefs.getString(VAULT_ENC_KEY, "");
            if (blob != null && blob.contains(":")) {
                String[] parts = blob.split(":", 2);
                byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
                byte[] enc = Base64.decode(parts[1], Base64.NO_WRAP);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateKeystoreSecret(), new GCMParameterSpec(128, iv));
                cipher.updateAAD(VAULT_FIXED_AAD.getBytes(StandardCharsets.UTF_8));
                String dec = ApiManager.normalizeKeyInput(new String(cipher.doFinal(enc), StandardCharsets.UTF_8));
                if (!isBlacklistedArtifact(dec)) return dec;
            }
        } catch (Throwable ignored) {}

        try {
            String fb = vaultPrefs.getString(VAULT_ENC_KEY + "_fb", "");
            if (fb != null && !fb.isEmpty()) {
                String dec = ApiManager.normalizeKeyInput(new String(Base64.decode(fb, Base64.NO_WRAP), StandardCharsets.UTF_8));
                if (!isBlacklistedArtifact(dec)) return dec;
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private boolean isBlacklistedArtifact(String val) {
        if (val == null || val.trim().isEmpty()) return true;
        if (isNativeLoaded()) {
            try { if (nativeIsBlacklisted(val)) return true; } catch (Throwable ignored) {}
        }
        String u = val.trim().toUpperCase(Locale.US);
        return u.contains("BA465E1492CBB45A") || u.contains("HW9900AABB1122CC") || u.contains("SO2-HWID-V10") || u.contains("SO2TELEPORT-LOCAL-KEY") || u.contains("BOHDANIUK") || u.contains("CRACK") || u.contains("FREE_KEY") || u.contains("I6RUSOKAI") || u.contains("6RUSOK") || u.contains("TP99999") || u.contains("00000002029292992");
    }

    private boolean isFridaOrXposedActive() {
        try { Class.forName("de.robv.android.xposed.XposedBridge"); return true; } catch (Throwable ignored) {}
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/self/maps"))) {
            String line;
            while ((line = br.readLine()) != null) {
                String l = line.toLowerCase(Locale.US);
                if (l.contains("frida-agent") || l.contains("gum-js-loop") || l.contains("xposedbridge")) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private boolean isClientTampered() {
        if (isFridaOrXposedActive()) return true;
        if (!NativeGuard.isIntegrityOk()) return true;
        if (NativeGuard.hasInjectedIndexAsset(context)) return true;
        return false;
    }

    private String sha256Hex16(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) hex.append(String.format("%02x", digest[i]));
            return hex.toString();
        } catch (Exception e) { return "hw7744aabb1122cc"; }
    }

    private String getRawDrmHex() {
        String savedDrm = prefs.getString("cached_raw_drm_hex_v11", "");
        if (savedDrm != null && savedDrm.length() >= 8) return savedDrm;
        StringBuilder drmHex = new StringBuilder();
        try {
            UUID widevineUuid = new UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L);
            MediaDrm drm = new MediaDrm(widevineUuid);
            byte[] drmId = drm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID);
            if (drmId != null) {
                for (byte b : drmId) drmHex.append(String.format("%02x", b));
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) drm.close();
            else drm.release();
        } catch (Throwable ignored) {}

        String res = drmHex.toString();
        if (res.length() >= 8) prefs.edit().putString("cached_raw_drm_hex_v11", res).apply();
        return res;
    }

    private String getImmutableDrmId() {
        if (sCachedDrmHwid != null && sCachedDrmHwid.length() >= 16) return sCachedDrmHwid;
        String cachedPref = prefs.getString("cached_immutable_drm_v11", "");
        if (cachedPref != null && cachedPref.length() >= 16 && !isBlacklistedArtifact(cachedPref)) {
            sCachedDrmHwid = cachedPref;
            return cachedPref;
        }

        String drmHex = getRawDrmHex();
        String boardInfo = Build.BOARD + "|" + Build.BRAND + "|" + Build.DEVICE + "|" + Build.HARDWARE + "|" + Build.MODEL;
        String androidId = "";
        try {
            androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (androidId == null) androidId = "";
        } catch (Throwable ignored) {}

        if (isNativeLoaded()) {
            try {
                String natHwid = nativeComputeHwid(drmHex, androidId, boardInfo);
                if (natHwid != null && natHwid.length() >= 16 && !isBlacklistedArtifact(natHwid)) {
                    sCachedDrmHwid = natHwid;
                    if (!drmHex.isEmpty()) prefs.edit().putString("cached_immutable_drm_v11", natHwid).apply();
                    return natHwid;
                }
            } catch (Throwable ignored) {}
        }

        String fallbackHwid = sha256Hex16(drmHex + "|" + boardInfo);
        sCachedDrmHwid = fallbackHwid;
        if (!drmHex.isEmpty()) prefs.edit().putString("cached_immutable_drm_v11", fallbackHwid).apply();
        return fallbackHwid;
    }

    private String getAllHwidCandidatesCsv(String cleanKey) {
        Set<String> candidates = new LinkedHashSet<>();
        if (cleanKey != null && !cleanKey.isEmpty()) {
            String keySpecific = prefs.getString("bound_hwid_" + cleanKey, "");
            if (keySpecific != null && !keySpecific.isEmpty() && !isBlacklistedArtifact(keySpecific)) candidates.add(keySpecific.trim().toLowerCase(Locale.US));
        }
        String globalBound = prefs.getString(StrVault.d(58417, new byte[]{35,88,-65,-76,115,55,-43,-58,102,-21,-66,51,-122,-42,59,117,-78,78}), "");
        if (globalBound != null && !globalBound.isEmpty() && !isBlacklistedArtifact(globalBound)) candidates.add(globalBound.trim().toLowerCase(Locale.US));

        String drmHwid = getImmutableDrmId().toLowerCase(Locale.US);
        candidates.add(drmHwid);

        String androidId = "";
        try {
            androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (androidId != null) androidId = androidId.trim().toLowerCase(Locale.US);
            else androidId = "";
        } catch (Throwable ignored) {}

        if (!androidId.isEmpty()) {
            candidates.add(androidId);
            candidates.add(drmHwid + "|" + androidId);
        }

        StringBuilder sb = new StringBuilder();
        for (String c : candidates) {
            if (c != null && !c.isEmpty() && !isBlacklistedArtifact(c)) {
                if (sb.length() > 0) sb.append(",");
                sb.append(c);
            }
        }
        return sb.length() > 0 ? sb.toString() : drmHwid;
    }

    private void recordWorkingHwid(String cleanKey, JSONObject res) {
        String matched = (res != null) ? res.optString("matched_hwid", "") : "";
        if (matched == null || matched.isEmpty()) matched = getImmutableDrmId();
        prefs.edit().putString(StrVault.d(58417, new byte[]{35,88,-65,-76,115,55,-43,-58,102,-21,-66,51,-122,-42,59,117,-78,78}), matched).putString("bound_hwid_" + cleanKey, matched).apply();
        SecurityShield.setVerifiedHwid(context, matched);
    }

    @JavascriptInterface
    public String getDeviceHwid() { return getImmutableDrmId(); }

    @JavascriptInterface
    public String getDisplayHwid() { return getImmutableDrmId(); }

    @JavascriptInterface
    public String getHardwareId() { return getImmutableDrmId(); }

    private long getDefaultDurationMsForKey(String cleanKey) {
        if (cleanKey == null || isBlacklistedArtifact(cleanKey)) return 0L;
        String u = cleanKey.toUpperCase(Locale.US);
        if (u.startsWith("TPLIFE") || u.contains("LIFE") || u.startsWith("TP999D")) return 3650L * 24L * 3600L * 1000L;
        if (u.startsWith("TP-1HR") || u.contains("1HR") || u.contains("-1H-")) return 3600L * 1000L;
        if (u.startsWith("UNLIM")) return 3L * 3600L * 1000L;
        if (u.startsWith("TP-6HR") || u.contains("6HR") || u.startsWith("TRIAL") || u.startsWith("TP-")) return 6L * 3600L * 1000L;
        if (u.startsWith("TP1D") || u.contains("-1D-") || u.contains("24H")) return 24L * 3600L * 1000L;
        if (u.startsWith("TP7D") || u.contains("-7D-")) return 7L * 24L * 3600L * 1000L;
        return 30L * 24L * 3600L * 1000L;
    }

    private long getOrInitKeyDeadlineMs(String cleanKey, JSONObject serverRes) {
        if (cleanKey == null || cleanKey.isEmpty() || isBlacklistedArtifact(cleanKey)) return 0L;
        String deadlinePrefKey = StrVault.d(58401, new byte[]{111,-94,-104,96,63,74,-107,-37,21,-104,-62,-107,-96,-84,-20,-31}) + cleanKey;
        long now = System.currentTimeMillis();

        if (serverRes != null) {
            long remSec = serverRes.optLong("remaining_sec", serverRes.optLong("seconds_left", -1L));
            if (remSec > 0) {
                long newDeadline = now + (remSec * 1000L);
                prefs.edit().putLong(deadlinePrefKey, newDeadline).apply();
                return newDeadline;
            }
            long expUnix = serverRes.optLong("expires_at", -1L);
            if (expUnix > 1700000000L) {
                long newDeadline = (expUnix < 100000000000L) ? (expUnix * 1000L) : expUnix;
                prefs.edit().putLong(deadlinePrefKey, newDeadline).apply();
                return newDeadline;
            }
        }

        long savedDeadline = prefs.getLong(deadlinePrefKey, 0L);
        if (savedDeadline > 0L) return savedDeadline;

        long computedDeadline = now + getDefaultDurationMsForKey(cleanKey);
        prefs.edit().putLong(deadlinePrefKey, computedDeadline).apply();
        return computedDeadline;
    }

    private String buildLiveSubscriptionLabel(JSONObject serverRes, String cleanKey) {
        if (cleanKey == null || cleanKey.isEmpty() || isBlacklistedArtifact(cleanKey)) return "EXPIRED";
        long deadlineMs = getOrInitKeyDeadlineMs(cleanKey, serverRes);
        long diffMs = deadlineMs - System.currentTimeMillis();
        if (diffMs <= 0L) return "EXPIRED";

        long totalMinutes = diffMs / (60L * 1000L);
        long days = totalMinutes / (60L * 24L);
        long hours = (totalMinutes % (60L * 24L)) / 60L;
        if (days >= 1800) return StrVault.d(30428, new byte[]{-124,-81,-15,-71,80,-89,121,96,77,40,-42,-110,-88,107,60,120,-99,-51,-4,-126,120,-103,44,-47,74,-112,-123,123,56,-2,106,-113,-83});
        if (days > 0) return StrVault.d(30469, new byte[]{-21,-84,70,66,98,35,15,-2,-24,19,-75,-10,-94,-6,43,70}) + days + StrVault.d(30510, new byte[]{-121,-30,1,56,60,103,-50}) + hours + StrVault.d(30551, new byte[]{-63,-48,-15,-34,-77});
        return StrVault.d(30592, new byte[]{117,-10,6,-115,110,-127,96,11,-10,-55,-66,-65,-110,-114,-46,-70}) + hours + StrVault.d(30633, new byte[]{37,9,-52,127,-90});
    }

    public void cleanup() {
        try { mainHandler.removeCallbacksAndMessages(null); } catch (Throwable ignored) {}
        try {
            detachTrashOverlaySafe();
            if (floatingStretchBtn != null) {
                removeOverlayViewSafe(floatingStretchBtn);
                floatingStretchBtn = null;
            }
            isStretchOverlayShown = false;
            if (crosshairView != null) {
                removeOverlayViewSafe(crosshairView);
                crosshairView = null;
            }
            isCrosshairShown = false;
        } catch (Throwable ignored) {}
    }

    private void startLicenseWatchdog() {
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isClientTampered()) {
                    forceKickExpiredUser(StrVault.d(30674, new byte[]{-88,11,13,25,-6,-85,120,-100,-93,-51,43,26,92,35,-89,-21,-123,-107,48,-87,-10,26,-41,-85,-121,-127,32,9,93,3,24,11,-52,-127,-113,-124,55,93,110,66,44,97,-26,10,2,112,81,-6,0,74,-82,26,-15,51,-99,9,-40,70,108}));
                    executeNativeKillOnTamper();
                    return;
                }
                final String savedKey = getSavedKey();
                long sinceLastOk = System.currentTimeMillis() - prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L);
                boolean needServerRefresh = !safeNativeIsSessionOk() || sinceLastOk >= (SESSION_CACHE_MS - 30L * 60L * 1000L);
                if (!savedKey.isEmpty() && prefs.getBoolean(PREF_FIRST_LOGIN_DONE, false) && needServerRefresh) {
                    networkExecutor.execute(() -> {
                        try {
                            String hwidCsv = getAllHwidCandidatesCsv(savedKey);
                            String raw = ApiManager.verifyLicense(savedKey, hwidCsv);
                            JSONObject res = new JSONObject(raw);
                            if ("banned".equalsIgnoreCase(res.optString("status", ""))) {
                                forceKickExpiredUser(res.optString("message", StrVault.d(30715, new byte[]{50,11,64,35,98,-66,-45,-111,-79,38,-116,22,-40,-64,-125,105,8,88,107,16,31,-7,91,-31,-83,94,47,11,-100,-77,24,1,-37,34})));
                            } else {
                                recordWorkingHwid(savedKey, res);
                                getOrInitKeyDeadlineMs(savedKey, res);
                                saveNativeSessionTicket(res.optString(StrVault.d(54065, new byte[]{-23,4,48,123,-95,-51,84,-15,49,-2,-91,-63,-17,-100}), ""));
                                prefs.edit().putLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), System.currentTimeMillis()).apply();
                                safeNativeSetSession(savedKey, true);
                                ApiManager.setSessionVerified(true);
                            }
                        } catch (Exception ignored) {}
                    });
                }
                mainHandler.postDelayed(this, 30000);
            }
        }, 30000);
    }

    private void removeOverlayViewSafe(View v) {
        if (v == null) return;
        try { v.clearAnimation(); v.setVisibility(View.GONE); } catch (Throwable ignored) {}
        if (windowManager == null) return;
        try { windowManager.removeViewImmediate(v); return; } catch (Throwable ignored) {}
        try { windowManager.removeView(v); } catch (Throwable ignored) {}
    }

    private void detachTrashOverlaySafe() {
        if (trashContainer != null) removeOverlayViewSafe(trashContainer);
        isTrashAttached = false;
    }

    private void forceKickExpiredUser(String reasonToast) {
        saveEncryptedKeyToVault("");
        safeNativeSetSession("", false);
        SecurityShield.clearSessionToken(context);
        prefs.edit().remove("saved_license_key").putBoolean(PREF_FIRST_LOGIN_DONE, false).apply();
        legacyPrefs.edit().remove("license_key").apply();
        profilePrefs.edit().remove("activated_key").apply();
        ApiManager.invalidateSession();
        TeleportEngine.stopTeleport();

        mainHandler.post(() -> {
            detachTrashOverlaySafe();
            if (floatingStretchBtn != null) {
                removeOverlayViewSafe(floatingStretchBtn);
                floatingStretchBtn = null;
            }
            isStretchOverlayShown = false;
            if (isCrosshairShown && crosshairView != null) {
                removeOverlayViewSafe(crosshairView);
                crosshairView = null;
                isCrosshairShown = false;
            }
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).toggleFloatingButton(false);
                ((MainActivity) activity).updateCrosshair("off");
            }
            if (reasonToast != null && !reasonToast.isEmpty()) Toast.makeText(context, reasonToast, Toast.LENGTH_LONG).show();
            if (activity instanceof MainActivity) {
                String safeMsg = (reasonToast == null ? StrVault.d(30756, new byte[]{24,-17,29,-75,-68,84,-124,94,-111,84,77,58,-63,119,62,27,-28,21,86,81,68,-71,60,24,64,-68,42,-21,107,83,-116,28,14,-65,107,-101,43,20,-84,-25,34,86,-128,-4,47,14,-88,-87}) : reasonToast);
                ((MainActivity) activity).onNativeForceKick(safeMsg);
            }
        });
    }

    @JavascriptInterface
    public boolean hasOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return Settings.canDrawOverlays(context);
        }
        return true;
    }

    @JavascriptInterface
    public void requestOverlayPermission() {
        mainHandler.post(() -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                try {
                    Toast.makeText(context, StrVault.d(30797, new byte[]{112,-73,74,-122,-34,45,81,-9,-13,-14,66,52,49,46,-11,54,127,127,-22,125,-28,87,-32,119,-9,-71,-114,12,-32,50,124,-45,-119,113,64,68,-107,-33,-100,98,-121,-13,39,123,76,-14,-112,127,-21,-92,-78,7,93,-102,101,111,71,-77,63,-35,18,-67,-13,-87,-102,-81,-40,-78,127,76,-13,-69,97,113,-74,60,-121,-114,98,-54,-113,55,-10,78,-29,-70,-74,119,-91,93,125,28,-121,117,32,18,5,-86,-4,35,-6}), Toast.LENGTH_LONG).show();
                    Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.getPackageName()));
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(intent);
                } catch (Exception e) {
                    Intent fallback = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(fallback);
                }
            } else {
                Toast.makeText(context, StrVault.d(30838, new byte[]{-90,48,-100,39,-95,110,44,55,-75,47,89,51,-25,-80,-37,-62,-123,10,-82,-77,-66,121,65,-42,-34,41,43,84,-73,-111,90,52,-47,-18,51,89,-8,61,126,-37,32,40,81,-11,115,-56,-106,13,106,-74,84,-2,-103,113,-64,-11,-9,-30,103,-23,35,-78,-58,-82,109,27,-36,-25,-57,83,44,-70,17,3,-85}), Toast.LENGTH_SHORT).show();
            }
        });
    }

    @JavascriptInterface
    public String activateStretchFloatingButton(String ratio) {
        if (getSavedKey().isEmpty() || isClientTampered()) return "NEED_AUTH";
        if (!NetGate.requireOnline(context)) return "NO_INTERNET";
        if (ratio != null && !ratio.trim().isEmpty()) this.selectedStretchRatio = ratio.trim().toUpperCase(Locale.US);
        prefs.edit().putString("saved_stretch_ratio", this.selectedStretchRatio).apply();
        legacyPrefs.edit().putString("stretch_ratio", this.selectedStretchRatio).putBoolean("float_btn_enabled", true).apply();
        TeleportEngine.startTeleport("SET_RATIO:" + this.selectedStretchRatio);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            requestOverlayPermission();
            return "NEED_PERMISSION";
        }

        TeleportEngine.requestShizukuPermissionIfNeeded();
        TeleportEngine.execShizukuCommand("settings put global block_untrusted_touches 0; settings put secure block_untrusted_touches 0; device_config put input_native_boot maximum_obscuring_opacity_for_touch 1.0;");

        mainHandler.post(() -> {
            try {
                if (activity instanceof MainActivity) ((MainActivity) activity).toggleFloatingButton(false);
                detachTrashOverlaySafe();
                if (floatingStretchBtn != null) {
                    removeOverlayViewSafe(floatingStretchBtn);
                    floatingStretchBtn = null;
                }
                isStretchOverlayShown = false;

                int overlayType = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
                trashContainer = new FrameLayout(context);
                trashPillView = new BridgeTrashView(context);
                FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(dpToPx(276), dpToPx(58), Gravity.CENTER);
                trashContainer.addView(trashPillView, pillLp);

                int trashFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                if (stealthOverlayFlag) trashFlags |= WindowManager.LayoutParams.FLAG_SECURE;

                trashParams = new WindowManager.LayoutParams(dpToPx(300), dpToPx(84), overlayType, trashFlags, PixelFormat.TRANSLUCENT);
                trashParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                trashParams.y = dpToPx(22);
                trashParams.alpha = 0.95f;

                floatingStretchBtn = new TextView(context);
                floatingStretchBtn.setText("T\n" + selectedStretchRatio.replace("SHRINK-", ""));
                floatingStretchBtn.setTextColor(Color.WHITE);
                floatingStretchBtn.setTextSize(11.5f);
                floatingStretchBtn.setGravity(Gravity.CENTER);
                floatingStretchBtn.setIncludeFontPadding(false);

                int sizePx = dpToPx(54);
                int btnFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                if (stealthOverlayFlag) btnFlags |= WindowManager.LayoutParams.FLAG_SECURE;

                stretchParams = new WindowManager.LayoutParams(sizePx, sizePx, overlayType, btnFlags, PixelFormat.TRANSLUCENT);
                stretchParams.gravity = Gravity.TOP | Gravity.START;
                stretchParams.x = dpToPx(20);
                stretchParams.y = dpToPx(140);
                isBoxBarsActive = DisplayStretchGuard.isStretchMarkedActive(context);
                updateFloatingBtnAppearance();

                floatingStretchBtn.setOnTouchListener(new View.OnTouchListener() {
                    private int initialX, initialY;
                    private float initialTouchX, initialTouchY;
                    private boolean isDragging = false;
                    private boolean wasInTrashZone = false;
                    private final int touchSlop = dpToPx(8);

                    @Override
                    public boolean onTouch(View v, MotionEvent event) {
                        switch (event.getActionMasked()) {
                            case MotionEvent.ACTION_DOWN:
                                initialX = stretchParams.x; initialY = stretchParams.y;
                                initialTouchX = event.getRawX(); initialTouchY = event.getRawY();
                                isDragging = false; wasInTrashZone = false;
                                v.setScaleX(0.92f); v.setScaleY(0.92f);
                                return true;
                            case MotionEvent.ACTION_MOVE:
                                int dx = Math.round(event.getRawX() - initialTouchX);
                                int dy = Math.round(event.getRawY() - initialTouchY);
                                if (!isDragging && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                                    isDragging = true;
                                    if (!isTrashAttached && trashContainer != null && trashParams != null && windowManager != null) {
                                        if (trashPillView != null) trashPillView.setHovered(false);
                                        trashContainer.setVisibility(View.VISIBLE);
                                        trashContainer.setAlpha(0f);
                                        windowManager.addView(trashContainer, trashParams);
                                        trashContainer.animate().alpha(0.95f).setDuration(110).start();
                                        isTrashAttached = true;
                                    }
                                }
                                if (isDragging && windowManager != null && floatingStretchBtn != null) {
                                    stretchParams.x = initialX + dx; stretchParams.y = initialY + dy;
                                    try { windowManager.updateViewLayout(floatingStretchBtn, stretchParams); } catch (Exception ignored) {}
                                    boolean inTrash = isTouchOverTrashZone(event.getRawX(), event.getRawY());
                                    if (trashPillView != null) trashPillView.setHovered(inTrash);
                                    floatingStretchBtn.setAlpha(inTrash ? 0.62f : 1.0f);
                                    if (inTrash && !wasInTrashZone) try { floatingStretchBtn.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); } catch (Throwable ignored) {}
                                    wasInTrashZone = inTrash;
                                }
                                return true;
                            case MotionEvent.ACTION_UP:
                            case MotionEvent.ACTION_CANCEL:
                                v.setScaleX(1.0f); v.setScaleY(1.0f); v.setAlpha(1.0f);
                                if (isDragging) {
                                    boolean droppedInTrash = wasInTrashZone || isTouchOverTrashZone(event.getRawX(), event.getRawY());
                                    if (trashPillView != null) trashPillView.setHovered(false);
                                    detachTrashOverlaySafe();
                                    isDragging = false; wasInTrashZone = false;
                                    if (droppedInTrash) removeFloatingTpButtonOnly();
                                    return true;
                                }
                                detachTrashOverlaySafe();
                                toggleTwoStepStretchAction();
                                return true;
                        }
                        return false;
                    }
                });

                windowManager.addView(floatingStretchBtn, stretchParams);
                isStretchOverlayShown = true;
                Toast.makeText(context, StrVault.d(30879, new byte[]{5,84,-1,33,-86,-44,52,40,75,-17,79,127,-2,58,-97,-33,-25,-35,-27,-21}) + selectedStretchRatio + StrVault.d(30920, new byte[]{-84,-128,93,-80,-78,-117,-62,42,-14,115,85,-61,43,32,51,-36,17,-105,-36}), Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(context, StrVault.d(30961, new byte[]{-87,-8,45,-79,55,71,124,-112,-124,-116,-11,-92,89,-85,-117,-115,-6,92,90,-120,-8,33,118,115,102,-88,61,-53,-47}) + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
        return "OK";
    }

    private boolean isTouchOverTrashZone(float rawX, float rawY) {
        try {
            DisplayMetrics dm = new DisplayMetrics();
            try {
                if (windowManager != null && windowManager.getDefaultDisplay() != null) windowManager.getDefaultDisplay().getRealMetrics(dm);
                else dm = context.getResources().getDisplayMetrics();
            } catch (Throwable ignored) {
                dm = context.getResources().getDisplayMetrics();
            }

            int sw = dm.widthPixels;
            int sh = dm.heightPixels;
            int btnSize = dpToPx(54);

            if (trashPillView != null && isTrashAttached && trashPillView.getWidth() > 0) {
                int[] tLoc = new int[2];
                trashPillView.getLocationOnScreen(tLoc);
                int padX = dpToPx(55); int padY = dpToPx(55);
                if (rawX >= tLoc[0] - padX && rawX <= tLoc[0] + trashPillView.getWidth() + padX && rawY >= tLoc[1] - padY && rawY <= tLoc[1] + trashPillView.getHeight() + padY) return true;
                if (floatingStretchBtn != null) {
                    int[] bLoc = new int[2];
                    floatingStretchBtn.getLocationOnScreen(bLoc);
                    float bCx = bLoc[0] + floatingStretchBtn.getWidth() / 2f;
                    float bCy = bLoc[1] + floatingStretchBtn.getHeight() / 2f;
                    if (bCx >= tLoc[0] - padX && bCx <= tLoc[0] + trashPillView.getWidth() + padX && bCy >= tLoc[1] - padY && bCy <= tLoc[1] + trashPillView.getHeight() + padY) return true;
                }
            }
            boolean yNearBottom = rawY >= (sh - dpToPx(140)) || (stretchParams != null && (stretchParams.y + btnSize) >= (sh - dpToPx(140))) || (stretchParams != null && stretchParams.y >= (sh * 0.68f));
            boolean xNearCenter = Math.abs(rawX - (sw / 2f)) <= (sw * 0.38f) || (stretchParams != null && Math.abs((stretchParams.x + btnSize / 2f) - (sw / 2f)) <= (sw * 0.38f));
            return yNearBottom && xNearCenter;
        } catch (Throwable t) { return false; }
    }

    private void toggleTwoStepStretchAction() {
        boolean currentlyStretched = isBoxBarsActive || DisplayStretchGuard.isStretchMarkedActive(context);
        if (currentlyStretched) {
            // Turning stretch OFF must ALWAYS work unconditionally (even offline!)
            TeleportEngine.resetResolutionToNative();
            isBoxBarsActive = false;
            Toast.makeText(context, StrVault.d(31166, new byte[]{-58,31,-101,-89,-103,66,64,-57,100,31,54,-84,64,24,-11,95,34,81,-46,-32,-60,82,23,-45,20,-112,69,87,72,-70,-65,-122,-31,-127,60,-120,-55,37,40,116,-26,21,56,70,25,18,-15,91,26,-22,13,66,-26,-113,-25,81,-71,-12,-44,101,-42,82,26,100,-13,-77,-29,-103,74,-114,-101,64,114,94,-2,90,-87,70,-105,17,-39,-101,115,-29,-63,1,-122,5,83,-113,-107,0,49,3,36,-92,-46,-122,12}), Toast.LENGTH_SHORT).show();
            updateFloatingBtnAppearance();
            return;
        }
        if (getSavedKey().isEmpty()) { forceKickExpiredUser(StrVault.d(31002, new byte[]{-73,17,-23,-80,11,-23,30,-43,-33,-70,-51,-82,28,-100,-16,-79,19,-90,-128,-23,112,-112,-41,-47,83,-56,116,82,13})); return; }
        if (!NetGate.requireOnline(context)) return;
        if (!TeleportEngine.isShizukuReady() && !ShizukuManager.isPermissionGranted()) {
            Toast.makeText(context, StrVault.d(31043, new byte[]{116,-11,-17,-14,-96,15,-93,77,123,-70,39,125,-96,-121,78,-88,-61,-16,-62,123,31,-74,-118,49,-114,103,115,-1,-60,-15,-66,-29,56,-45,39,-74,45,68,-48,27,-104,-61,-71,-30,102,112,127,-29,-100,-66,-110,30}), Toast.LENGTH_LONG).show();
            TeleportEngine.requestShizukuPermissionIfNeeded();
            return;
        }
        if (TeleportEngine.applyAspectRatioStretch(selectedStretchRatio)) {
            isBoxBarsActive = true;
            Toast.makeText(context, StrVault.d(31084, new byte[]{63,-104,8,91,-92,-50,63,-115,-38,-67}) + selectedStretchRatio + StrVault.d(31125, new byte[]{61,91,-80,-69,-122,-17,42,-18,-2,60,-40,-31,-4,-95,91,86,-108,-102,96,100,33,-20,-29,-57,-33,-68,-14,-74,122,101,-5,-46,-19,103,86,-82,119,24,12,-39,-125,27,-124,-96,91,97,79,-80,76,-2,1,109,-21,-11,68,16,82,79,58,-27,-57,-102,46,-28,-117,-49,95,-100,-55,78,-28}), Toast.LENGTH_SHORT).show();
        }
        updateFloatingBtnAppearance();
    }

    private void removeFloatingTpButtonOnly() {
        mainHandler.post(() -> {
            if (isBoxBarsActive || DisplayStretchGuard.isStretchMarkedActive(context)) { TeleportEngine.resetResolutionToNative(); isBoxBarsActive = false; }
            detachTrashOverlaySafe();
            if (floatingStretchBtn != null) { removeOverlayViewSafe(floatingStretchBtn); floatingStretchBtn = null; }
            trashContainer = null; trashPillView = null; isStretchOverlayShown = false;
            legacyPrefs.edit().putBoolean("float_btn_enabled", false).apply();
            Toast.makeText(context, StrVault.d(31207, new byte[]{-6,126,-28,-15,-94,36,37,59,-13,22,113,-74,-83,-5,-11,96,-95,82,-100,-128,30,14,127,-23,-117,115,58,-95,101,-60,-53,41,-38,22,113,-76,122,111,29,126,-109,-76,-77,-114,-101,-100,-47,-7,55,-50,-17,-95,-100,78,22,-47,49,76,16,86,-85,29,10,0,-96,98,-49,-84,-20,117,-72,63,44,-94,126,114,-121}), Toast.LENGTH_SHORT).show();
        });
    }

    private void updateFloatingBtnAppearance() {
        if (floatingStretchBtn == null) return;
        String shortLabel = selectedStretchRatio.replace("SHRINK-", "");
        GradientDrawable glassLens = new GradientDrawable();
        glassLens.setShape(GradientDrawable.OVAL);
        glassLens.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        glassLens.setOrientation(GradientDrawable.Orientation.TL_BR);

        if (isBoxBarsActive) {
            glassLens.setColors(new int[]{Color.parseColor("#CC30D158"), Color.parseColor("#99248A3D"), Color.parseColor("#CC1C1C1E")});
            glassLens.setStroke(dpToPx(2), Color.parseColor("#EEFFFFFF"));
            floatingStretchBtn.setText("2\n" + shortLabel);
        } else {
            glassLens.setColors(new int[]{Color.parseColor("#CC2C2C2E"), Color.parseColor("#CC1C1C1E"), Color.parseColor("#EE000000")});
            glassLens.setStroke(dpToPx(2), Color.parseColor("#EE0A84FF"));
            floatingStretchBtn.setText("T\n" + shortLabel);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) floatingStretchBtn.setElevation(dpToPx(10));
        floatingStretchBtn.setShadowLayer(8f, 0f, 2f, Color.parseColor("#CC000000"));
        floatingStretchBtn.setBackground(glassLens);
    }

    @JavascriptInterface
    public void applyStretchDirectlyNow(String ratio) { activateStretchFloatingButton(ratio); }

    @JavascriptInterface
    public void applyDirectStretchRatio(String ratio) {
        if (getSavedKey().isEmpty() || isClientTampered()) return;
        if (!safeNativeIsSessionOk()) tryRestoreNativeSessionAfterRecovery();
        if (!safeNativeIsSessionOk()) return;
        if (!NetGate.requireOnline(context)) return;
        TeleportEngine.applyAspectRatioStretch(ratio);
    }

    @JavascriptInterface
    public void resetResolution() {
        legacyPrefs.edit().putBoolean("float_btn_enabled", false).apply();
        mainHandler.post(() -> {
            if (activity instanceof MainActivity) ((MainActivity) activity).toggleFloatingButton(false);
            TeleportEngine.resetResolutionToNative();
            isBoxBarsActive = false;
            detachTrashOverlaySafe();
            if (floatingStretchBtn != null) { removeOverlayViewSafe(floatingStretchBtn); floatingStretchBtn = null; }
            trashContainer = null; trashPillView = null; isStretchOverlayShown = false;
            Toast.makeText(context, StrVault.d(31248, new byte[]{-88,-127,68,-110,-18,-35,105,-32,-37,104,-14,-69,-124,90,30,4,-27,80,22,-82,-31,-32,74,-40,-70,-93,120,117,4,-13,2,32,82,-93,99,119,58,0,43,-113,-49,-32,-98,97,-10,-108,43,-40,46,-73,46,-43,78,47,127,-61,119,-128,30,73,68,-36,-57,-121,37,-13,-104,104,-74,-91,-69,-74,-45,-61,-116,51,13,-40,-23,121,19}), Toast.LENGTH_SHORT).show();
        });
    }

    @JavascriptInterface
    public boolean saveFullConfigJson(String jsonConfig) {
        if (jsonConfig == null || jsonConfig.trim().isEmpty()) return false;
        prefs.edit().putString("full_user_config_v410", jsonConfig).commit();
        return true;
    }

    @JavascriptInterface
    public boolean saveUiStateNative(String key, String value) {
        if (key == null || key.trim().isEmpty()) return false;
        prefs.edit().putString("ui_state_" + key.trim(), value == null ? "" : value).commit();
        return true;
    }

    @JavascriptInterface
    public String loadUiStateNative(String key, String fallback) {
        if (key == null || key.trim().isEmpty()) return fallback == null ? "" : fallback;
        String v = prefs.getString("ui_state_" + key.trim(), null);
        return v != null ? v : (fallback == null ? "" : fallback);
    }

    @JavascriptInterface
    public String loadFullConfigJson() { return prefs.getString("full_user_config_v410", ""); }

    @JavascriptInterface
    public String setWideHitboxMode(boolean enabled, String ratio) {
        if (getSavedKey().isEmpty() || isClientTampered()) return "NEED_AUTH";
        String targetRatio = (ratio != null && !ratio.isEmpty()) ? ratio : "4:3";
        prefs.edit().putBoolean("wide_hitbox_mode", enabled).apply();
        if (enabled) {
            if (!NetGate.requireOnline(context)) return "NO_INTERNET";
            TeleportEngine.setTouchSamplingBoost(true, 360);
            TeleportEngine.setEnhancedRecoilFix(true, 100);
            TeleportEngine.enableWideHitboxQuantization(true);
            activateStretchFloatingButton(targetRatio);
            return "OK|" + targetRatio;
        } else {
            TeleportEngine.enableWideHitboxQuantization(false);
            resetResolution();
            return "OFF";
        }
    }

    @JavascriptInterface
    public boolean isInternetAvailable() { return NetGate.isOnline(context); }

    @JavascriptInterface
    public boolean isShizukuReady() { return TeleportEngine.isShizukuReady() || ShizukuManager.isPermissionGranted(); }

    @JavascriptInterface
    public boolean isShizukuActive() { return TeleportEngine.isShizukuReady() || ShizukuManager.isPermissionGranted(); }

    @JavascriptInterface
    public void requestShizukuPermission() { TeleportEngine.requestShizukuPermissionIfNeeded(); }

    @JavascriptInterface
    public void healTouch() {
        TeleportEngine.requestShizukuPermissionIfNeeded();
        TeleportEngine.healTouchAndRestart();
    }

    @JavascriptInterface
    public void startTeleport(String presetId) {
        if ("STRETCH_RESET".equalsIgnoreCase(presetId) || "STRETCH_FULL_RELEASE".equalsIgnoreCase(presetId)) {
            TeleportEngine.resetResolutionToNative();
            isBoxBarsActive = false;
            return;
        }
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        if (!NetGate.requireOnline(context)) return;
        TeleportEngine.startTeleport(presetId);
    }

    @JavascriptInterface
    public void stopTeleport() { TeleportEngine.stopTeleport(); }

    @JavascriptInterface
    public boolean isTeleportRunningJs() { return TeleportEngine.isEngineRunning(); }

    @JavascriptInterface
    public String configureHyperDirectLab(int curveMode, float impulseScale, int chunks, boolean highRateSensors, boolean instantSnap) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return "{\"ok\":false}";
        if (!NetGate.requireOnline(context)) return "{\"ok\":false,\"error\":\"NO_INTERNET\"}";
        return TeleportEngine.configureHyperDirectLab(curveMode, impulseScale, chunks, highRateSensors, instantSnap);
    }

    @JavascriptInterface
    public String runHyperDirectDiagnostics() {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return "{\"ok\":false}";
        if (!NetGate.requireOnline(context)) return "{\"ok\":false,\"error\":\"NO_INTERNET\"}";
        return TeleportEngine.runHyperDirectDiagnostics();
    }

    @JavascriptInterface
    public String getLiveFrameTelemetryJson() {
        return FramePacerMonitor.getTelemetryJson();
    }

    @JavascriptInterface
    public void updateParameters(double sharp, double sx, double sy, int chunks, int chunkFast, double straight, int stick, int grid, int pause, double accel) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.updateParameters(sharp, sx, sy, chunks, chunkFast, straight, stick, grid, pause, accel);
    }

    @JavascriptInterface
    public void updateCustomInjectConfig(int jerkPct, int axisLockPct, int dzCentiPx, int chunkDiv, int reboundMs, int kalmanPct, int antiDriftPct, int tapLockMs, int maxHoldMs, boolean gameAware, boolean recoilGrip, boolean adaptiveDz, boolean medianFilter) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        if (!NetGate.requireOnline(context)) return;
        TeleportEngine.updateCustomInjectConfig(jerkPct, axisLockPct, dzCentiPx, chunkDiv, reboundMs, kalmanPct, antiDriftPct, tapLockMs, maxHoldMs, gameAware, recoilGrip, adaptiveDz, medianFilter);
    }

    @JavascriptInterface
    public void setRawInputNoSmoothing(boolean enabled) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setRawInputNoSmoothing(enabled);
    }

    @JavascriptInterface
    public void setVulkanGpuTurbo(boolean enabled) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setVulkanGpuTurbo(enabled);
    }

    @JavascriptInterface
    public void setNetPingStabilizer(boolean enabled) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setNetPingStabilizer(enabled);
    }

    @JavascriptInterface
    public void setTouchSamplingBoost(boolean enabled, int hz) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setTouchSamplingBoost(enabled, hz);
    }

    @JavascriptInterface
    public String performRamBoost() { return TeleportEngine.performRamBoost(context); }

    @JavascriptInterface
    public void setHzThermalGuard(boolean enabled) { TeleportEngine.setHzThermalGuard(enabled); }

    @JavascriptInterface
    public void applyShooterOptimizer(int fpsLock, int gpuBoost, int frameTime, int edgeSens, int multiTouch, int netBuffer, int thermalLim) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.applyShooterOptimizer(fpsLock, gpuBoost, frameTime, edgeSens, multiTouch, netBuffer, thermalLim);
    }

    @JavascriptInterface
    public void applyGyroTuner(boolean enabled, int sensPct, int pollHz, int smoothPct, int deadzone) {
        if (enabled && (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered())) return;
        TeleportEngine.applyGyroTuner(enabled, sensPct, pollHz, smoothPct, deadzone);
    }

    @JavascriptInterface
    public void setEnhancedRecoilFix(boolean enabled, int power) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setEnhancedRecoilFix(enabled, power);
    }

    @JavascriptInterface
    public void setAutoGameDpi(boolean enabled, int dpi) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setAutoGameDpi(enabled, dpi);
    }

    @JavascriptInterface
    public void setPixelDownscaleFactor(int pct) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setPixelDownscaleFactor(pct);
    }

    @JavascriptInterface
    public String runSmartDeviceScan() { return TeleportEngine.runSmartDeviceScan(context); }

    @JavascriptInterface
    public void applyUltraProTouchMatrix(int modeLevel) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        ProfileManager.addTeleportCountToTotal(context, 1);
        TeleportEngine.startTeleport("extreme");
    }

    @JavascriptInterface
    public String uploadCloudConfig(String title, String presetJson) {
        String key = getSavedKey();
        if (key.isEmpty() || isClientTampered()) return StrVault.d(31289, new byte[]{109,-95,2,-7,-34,15,104,9,-106,-81,65,5,-82,94,-40,-48,-84,76,49,64,90,-23,-111,-16,-90,4,122,-25,-99,-27,-9,-83,-66,-38,24,-4,-77,10,20,-8,122,93,12,5,-14,2,-72,87,-122,96,17,-115,49,-123,58,-112,127,-111,90,76,-33,10,-74,120,125,-25,-106,-48,-80,-47,68,93,18,66,84,-107,42,-101,31,80,83,7,-14,124,-121,-13,-65,88});
        try {
            Callable<String> task = () -> ApiManager.uploadCloudPreset(key, getAllHwidCandidatesCsv(key), title, presetJson);
            Future<String> future = networkExecutor.submit(task);
            return future.get(5500, TimeUnit.MILLISECONDS);
        } catch (Exception e) { return StrVault.d(31330, new byte[]{80,-12,59,-21,-17,115,111,-69,94,106,-4,-25,12,-91,-111,-110,-57,37,-56,10,-63,-64,30,65,75,-32,55,-109,-29,50,-59,-104,92,-111,-31,-48,-90,38,-77,-19,-63,25,32,-17,40,-32,-35,-34,-9,-71,-20,106,-67,-93,23,-113,60,38,-82,61,-113,111,-28,10,117,43,36,86,102,34,-99,-101,99,-63,80,-112,-14,-115,13,118}); }
    }

    @JavascriptInterface
    public String downloadCloudConfig(String shareCode) {
        String key = getSavedKey();
        if (key.isEmpty() || isClientTampered()) return StrVault.d(31371, new byte[]{94,-85,-85,-20,97,44,66,94,67,37,91,73,-6,-124,-50,48,67,-29,-45,-101,-127,-57,91,-82,80,112,-104,88,37,52,-50,115,-85,-87,-78,-60,-39,-82,33,-101,-32,36,78,59,26,-117,75,-118,-93,86,-90,-94,-8,95,31,106,54,-52,39,0,68,116,-62,-17,-78,-61,-9,35,-9,62,116,33,-78,102,88,47,-91,-125,-101,-98,77,-110,29,-41,36,-21,-90,37});
        try {
            Callable<String> task = () -> ApiManager.downloadCloudPresetByCode(key, getAllHwidCandidatesCsv(key), shareCode);
            Future<String> future = networkExecutor.submit(task);
            return future.get(5500, TimeUnit.MILLISECONDS);
        } catch (Exception e) { return StrVault.d(31412, new byte[]{72,-103,108,78,-19,37,-40,-55,-88,-75,102,12,49,-66,-78,52,44,-42,-46,84,5,-81,52,6,-121,-13,10,45,97,-41,96,-21,-115,-53,-111,-90,-56,14,124,34,11,37,-88,89,8,30,-104,53,56,-41,39,92,-60,-50,102,-128,77,118,-20,-77,0,0,80,-49,117,9,91,-48,-15,51,99,-125,16,50,89,-96,71,116,-52,114,-119,-58,-122,-11,120,110}); }
    }

    @JavascriptInterface
    public void updateCrosshair(String type) {
        final String cleanType = (type == null) ? "off" : type.trim();
        if (getSavedKey().isEmpty() && !"off".equalsIgnoreCase(cleanType)) return;

        mainHandler.post(() -> {
            if (activity instanceof MainActivity) ((MainActivity) activity).updateCrosshair("off");
            if ("off".equalsIgnoreCase(cleanType) || "none".equalsIgnoreCase(cleanType) || cleanType.isEmpty()) {
                if (crosshairView != null) { crosshairView.setCrosshairType("off"); removeOverlayViewSafe(crosshairView); }
                crosshairView = null; isCrosshairShown = false;
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                requestOverlayPermission();
                return;
            }
            if (!isCrosshairShown || crosshairView == null) {
                crosshairView = new CrosshairOverlayView(context);
                int overlayType = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
                int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                if (stealthOverlayFlag) flags |= WindowManager.LayoutParams.FLAG_SECURE;
                crosshairParams = new WindowManager.LayoutParams(dpToPx(48), dpToPx(48), overlayType, flags, PixelFormat.TRANSLUCENT);
                crosshairParams.gravity = Gravity.CENTER; crosshairParams.x = 0; crosshairParams.y = 0; crosshairParams.alpha = 0.78f;
                try { windowManager.addView(crosshairView, crosshairParams); isCrosshairShown = true; } catch (Exception ignored) {}
            }
            if (crosshairView != null) { crosshairView.setVisibility(View.VISIBLE); crosshairView.setCrosshairType(cleanType); }
        });
    }

    @JavascriptInterface
    public void setCrosshairOffset(int offsetXDp, int offsetYDp) {
        mainHandler.post(() -> {
            if (isCrosshairShown && crosshairView != null && crosshairParams != null && windowManager != null) {
                crosshairParams.x = 0; crosshairParams.y = 0;
                try { windowManager.updateViewLayout(crosshairView, crosshairParams); } catch (Exception ignored) {}
            }
        });
    }

    @JavascriptInterface
    public void updateCrosshairStyle(int scalePct, int opacityPct, String hexColor) {
        mainHandler.post(() -> { if (crosshairView != null) crosshairView.setStyle(scalePct, opacityPct, hexColor); });
    }

    @JavascriptInterface
    public void updateCrosshairAdvanced(String type, String hexColor, int opacityPct, int lengthDp, int thicknessDp, int gapDp, int dotSizeDp, boolean showOutline) {
        if ("off".equalsIgnoreCase(type) || type == null || type.trim().isEmpty() || opacityPct <= 0) { updateCrosshair("off"); return; }
        if (getSavedKey().isEmpty()) return;
        final String cleanType = type.trim();
        mainHandler.post(() -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                requestOverlayPermission();
                return;
            }
            if (!isCrosshairShown || crosshairView == null) {
                if (activity instanceof MainActivity) ((MainActivity) activity).updateCrosshair("off");
                crosshairView = new CrosshairOverlayView(context);
                int overlayType = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
                int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
                if (stealthOverlayFlag || legacyPrefs.getBoolean("stealth_overlays", false)) flags |= WindowManager.LayoutParams.FLAG_SECURE;
                int sizePx = dpToPx(120);
                crosshairParams = new WindowManager.LayoutParams(sizePx, sizePx, overlayType, flags, PixelFormat.TRANSLUCENT);
                crosshairParams.gravity = Gravity.CENTER;
                try {
                    if (windowManager != null) {
                        windowManager.addView(crosshairView, crosshairParams);
                        isCrosshairShown = true;
                    }
                } catch (Exception ignored) {}
            }
            if (crosshairView != null && isCrosshairShown) {
                crosshairView.setVisibility(View.VISIBLE);
                crosshairView.setAdvancedConfig(cleanType, hexColor, opacityPct, lengthDp, thicknessDp, gapDp, dotSizeDp, showOutline);
            }
        });
    }

    @JavascriptInterface
    public void updateOverlayStealthFlag(boolean stealth) {
        this.stealthOverlayFlag = stealth;
        legacyPrefs.edit().putBoolean("stealth_overlays", stealth).apply();
        mainHandler.post(() -> {
            try {
                if (isStretchOverlayShown && floatingStretchBtn != null && stretchParams != null) {
                    if (stealth) stretchParams.flags |= WindowManager.LayoutParams.FLAG_SECURE;
                    else stretchParams.flags &= ~WindowManager.LayoutParams.FLAG_SECURE;
                    windowManager.updateViewLayout(floatingStretchBtn, stretchParams);
                }
                if (isCrosshairShown && crosshairView != null && crosshairParams != null) {
                    if (stealth) crosshairParams.flags |= WindowManager.LayoutParams.FLAG_SECURE;
                    else crosshairParams.flags &= ~WindowManager.LayoutParams.FLAG_SECURE;
                    windowManager.updateViewLayout(crosshairView, crosshairParams);
                }
            } catch (Exception ignored) {}
        });
    }

    @JavascriptInterface
    public void setStealthOverlayMode(boolean stealth) { updateOverlayStealthFlag(stealth); }

    @JavascriptInterface
    public int getDeviceMaxRefreshRate() {
        return TeleportEngine.getDeviceMaxRefreshRate();
    }

    @JavascriptInterface
    public String getDeviceHardwareInfo() {
        return Build.MODEL + "|" + TeleportEngine.getNativeShortSide() + "x" + TeleportEngine.getNativeLongSide() + " (" + TeleportEngine.getDeviceMaxRefreshRate() + StrVault.d(31453, new byte[]{-39,-124,-54,-12,120,-104});
    }

    @JavascriptInterface
    public String getSavedKey() {
        String vaultKey = readEncryptedKeyFromVault();
        if (vaultKey.isEmpty() || isBlacklistedArtifact(vaultKey)) {
            migrateExistingKeysAcrossStores();
            vaultKey = readEncryptedKeyFromVault();
        }
        if (vaultKey.isEmpty() || isBlacklistedArtifact(vaultKey)) return "";
        if (prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L) > 0L) {
            safeNativeSetSession(vaultKey, true);
        }
        return vaultKey;
    }

    @JavascriptInterface
    public String getSavedNickname() {
        String nick = prefs.getString("saved_player_nick", "");
        if (nick == null || nick.trim().isEmpty()) nick = profilePrefs.getString("nickname", "");
        if (nick == null || nick.trim().isEmpty()) nick = legacyPrefs.getString("nickname", "");
        return nick == null ? "" : nick.trim();
    }

    @JavascriptInterface
    public void savePlayerNickname(String nick) {
        if (nick != null && !nick.trim().isEmpty()) {
            prefs.edit().putString("saved_player_nick", nick.trim()).apply();
            legacyPrefs.edit().putString("nickname", nick.trim()).apply();
            profilePrefs.edit().putString("nickname", nick.trim()).apply();
        }
    }

    private void markKeyActivated(String nick, String cleanKey, JSONObject serverRes) {
        if (serverRes != null) {
            saveNativeSessionTicket(serverRes.optString(StrVault.d(54065, new byte[]{-23,4,48,123,-95,-51,84,-15,49,-2,-91,-63,-17,-100}), ""));
        }
        ApiManager.setSessionVerified(true);
        safeNativeSetSession(cleanKey, true);
        ServerPulseGuard.markReachableFromAuth();
        saveEncryptedKeyToVault(cleanKey);
        recordWorkingHwid(cleanKey, serverRes);
        getOrInitKeyDeadlineMs(cleanKey, serverRes);
        prefs.edit().remove("saved_license_key").putString("owned_token_" + cleanKey, StrVault.d(58369, new byte[]{98,89,-27,-128,114,-5}) + cleanKey).putBoolean(PREF_FIRST_LOGIN_DONE, true).putLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), System.currentTimeMillis()).commit();
        legacyPrefs.edit().putString("license_key", cleanKey).apply();
        ProfileManager.saveActivatedProfile(context, nick, cleanKey);
        configManager.refreshConfigAsync(() -> {
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).onNativeRemoteConfigUpdated();
            }
        });
    }

    @JavascriptInterface
    public String activateLicenseKey(String key) {
        if (isClientTampered()) {
            forceKickExpiredUser(StrVault.d(31494, new byte[]{-116,43,120,118,19,37,-40,120,48,-96,-97,2,112,92,-112,59,-113,-58,38,-86,41,-101,49,-73,42,-68,-57,22,-51,23,-104,-100,-57,55,88,-35,63,-7,95,-124,-11,-113,-40,-44,-103,-115,-48,-89,-97,-98,-18,-115,-74,55,-43,-92,98,-41,-47,110,104,-97,-65,103,-110,6,-54,-101,120,40,18,-76,24,19,-116,54,11,97}));
            executeNativeKillOnTamper();
            return StrVault.d(31535, new byte[]{111,107,-5,46,-120,62,83,32,106,-117,-49,-113,-100,-66,-12,81,-44,83,7,46,3,-103,85,17,21,-128,50,-18,69,31,90,-4,-40,36,-114,-60,71,111,45,-120,37,30,-59,-60,3,77,-116,35,82,38,98,-22,118,-108,-115,-127,12,17,58,54,51,38,-19,103,-23,-103,-104,-106,-80,49,53,98,34,-22,-42,49,-36,51,118,111,37,-10,65,20});
        }
        final String cleanKey = ApiManager.normalizeKeyInput(key);
        if (cleanKey.length() < 5 || isBlacklistedArtifact(cleanKey)) return StrVault.d(31576, new byte[]{57,-72,17,97,-16,75,119,-125,-52,-10,120,126,57,-14,22,92,4,-51,-6,55,124,51,7,45,99,-41,31,-27,-82,-91,-3,-91,-115,-111,34,81,97,49,79,95,10,-3,78,-18,-60,-121});
        final String hwidCsv = getAllHwidCandidatesCsv(cleanKey);
        final String nick = getSavedNickname().isEmpty() ? "dare" : getSavedNickname();

        try {
            Callable<String> task = () -> ApiManager.activateLicense(cleanKey, hwidCsv, nick);
            Future<String> future = networkExecutor.submit(task);
            String raw = future.get(16500, TimeUnit.MILLISECONDS);
            JSONObject res = new JSONObject(raw);
            String status = res.optString("status", "");

            if ("offline".equalsIgnoreCase(status)) {
                long lastOk = prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L);
                if (cleanKey.equalsIgnoreCase(getSavedKey()) && lastOk > 0L && (System.currentTimeMillis() - lastOk) < SESSION_CACHE_MS) {
                    safeNativeSetSession(cleanKey, true);
                    SecurityShield.issueVerifiedSessionToken(context, cleanKey);
                    String lbl = buildLiveSubscriptionLabel(null, cleanKey);
                    return "OK|" + ("EXPIRED".equals(lbl) ? StrVault.d(31617, new byte[]{-32,-99,-20,91,105,-55,101,112,33,50,-97,-25,105,98}) : lbl);
                }
                safeNativeSetSession("", false);
                return "ERROR|" + res.optString("message", ApiManager.buildOfflineDiagnosticMessage());
            }

            boolean explicitlyBanned = "banned".equalsIgnoreCase(status) || "blocked".equalsIgnoreCase(status) || "expired".equalsIgnoreCase(status) || "device_mismatch".equalsIgnoreCase(status) || res.optBoolean("blocked", false);
            boolean ok = (res.optBoolean("ok", false) || "ok".equalsIgnoreCase(status) || "active".equalsIgnoreCase(status) || "success".equalsIgnoreCase(status)) && !explicitlyBanned;

            if (ok) {
                markKeyActivated(nick, cleanKey, res);
                SecurityShield.issueVerifiedSessionToken(context, cleanKey);
                String liveLabel = buildLiveSubscriptionLabel(res, cleanKey);
                if ("EXPIRED".equals(liveLabel)) liveLabel = StrVault.d(31658, new byte[]{-66,-60,39,-95,-126,-63,-128,-25,120,75,-124,-26,-41,114});
                return "OK|" + liveLabel;
            }
            return "ERROR|" + res.optString("message", StrVault.d(31699, new byte[]{61,-64,77,110,-55,-102,-115,-88,88,26,-98,99,-81,99,43,-122,-93,106,4,123,124,123,-40,-10,94,-111,-121,-46,78,-119,28,89,17,71,-48,23,-55,113,85,45,-30,-111,-49,103,64}));
        } catch (Exception e) {
            return "ERROR|" + ApiManager.buildOfflineDiagnosticMessage();
        }
    }

    @JavascriptInterface
    public String verifyLicenseKey(String key) {
        if (isClientTampered()) {
            forceKickExpiredUser(StrVault.d(31740, new byte[]{-10,-1,-22,-25,37,-32,-80,48,-50,-80,126,-111,100,93,-93,-88,112,-53,-11,-103,0,-73,-21,-111,7,91,49,67,36,-13,5,-40,122,63,-11,61,-91,73,-85,-42,8,96,-40,-118,49,-50,87,35,1,70,-92,117,2,-94,85,-66,15,-100,79,-72,-56,14,-33,-101,39}));
            executeNativeKillOnTamper();
            return StrVault.d(31781, new byte[]{59,79,39,0,-17,77,5,81,26,95,-101,84,-23,18,52,24,-70,73,50,92,51,-48,-98,95,-84,69,82,117,-109,123,-105,96,-122,-18,108,-88,2,-101,-16,-52,-83,38,104,-45,102,64,72,37,77,-53,0,-14,77,-103,-123,-59,73,-28,114,5,97,-48,-25});
        }

        final String cleanKey = (key != null && !key.trim().isEmpty()) ? ApiManager.normalizeKeyInput(key) : getSavedKey();
        if (cleanKey.length() < 5 || isBlacklistedArtifact(cleanKey)) return StrVault.d(31822, new byte[]{106,-57,-61,122,54,-7,66,74,54,44,61,-66,-119,76,-31,108,-91,48,91,-54,46,55,-37,65,-10,-16,51,-3,59,27,67,-84,32,-29,90,-11,-49,112,60,4,-16,54,84,46,-68,-77,-70,41,121,72});

        long lastOkTs = prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L);
        if (safeNativeIsSessionOk()
                && (System.currentTimeMillis() - lastOkTs) < SESSION_CACHE_MS
                && cleanKey.equalsIgnoreCase(getSavedKey())) {
            String cachedLabel = buildLiveSubscriptionLabel(null, cleanKey);
            if (!"EXPIRED".equals(cachedLabel)) return "OK|" + cachedLabel;
        }

        try {
            final String hwidCsv = getAllHwidCandidatesCsv(cleanKey);
            Callable<String> task = () -> ApiManager.verifyLicense(cleanKey, hwidCsv);
            Future<String> future = networkExecutor.submit(task);
            String raw = future.get(12000, TimeUnit.MILLISECONDS);
            JSONObject res = new JSONObject(raw);
            String status = res.optString("status", "");

            if ("offline".equalsIgnoreCase(status)) {
                safeNativeSetSession(cleanKey, true);
                if (!safeNativeIsSessionOk()) {
                    return "ERROR|" + ApiManager.buildOfflineDiagnosticMessage();
                }
                String fallbackLabel = buildLiveSubscriptionLabel(null, cleanKey);
                return "OK|" + ("EXPIRED".equals(fallbackLabel) ? StrVault.d(31863, new byte[]{90,-9,118,-45,33,-24,-36,80,-63,39,13,-84,-113,-93}) : fallbackLabel);
            }

            if ("banned".equalsIgnoreCase(status) || "blocked".equalsIgnoreCase(status)) {
                String msg = res.optString("message", StrVault.d(31904, new byte[]{99,102,-50,41,103,-127,39,-53,-120,53,5,-80,106,-58,21,-121,101,-104,-26,-90,-28,56,20,-12,-121,-97,-58,-69,-95,17,13,2,36,89}));
                forceKickExpiredUser(msg);
                return "BANNED|" + msg;
            }

            boolean ok = res.optBoolean("ok", false) || "ok".equalsIgnoreCase(status) || "active".equalsIgnoreCase(status);
            if (ok) {
                String nick = getSavedNickname().isEmpty() ? "dare" : getSavedNickname();
                markKeyActivated(nick, cleanKey, res);
                SecurityShield.issueVerifiedSessionToken(context, cleanKey);
                String label = buildLiveSubscriptionLabel(res, cleanKey);
                if ("EXPIRED".equals(label)) label = StrVault.d(31945, new byte[]{-60,19,-115,-25,45,-27,87,81,48,120,-127,15,16,39});
                return "OK|" + label;
            }

            String rejectMsg = res.optString("message", StrVault.d(31986, new byte[]{-54,41,54,-96,19,41,-58,-46,-7,-49,115,60,109,-127,45,-70,-19,114,-104,-91,7,35,-121,55,37,59,8,-7,19,-42,74,-4,-24,111,-5,-26,61,-87,-33,-69,74,-83,-75,21,-6,-2,-72,-9,42,109,-19,111,-109,62,-27,113}));
            forceKickExpiredUser(rejectMsg);
            return "EXPIRED|" + rejectMsg;
        } catch (Exception e) {
            long lastOk = prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L);
            if (lastOk > 0L && (System.currentTimeMillis() - lastOk) < 86400000L && cleanKey.equalsIgnoreCase(getSavedKey())) {
                String fallbackLabel = buildLiveSubscriptionLabel(null, cleanKey);
                if (!"EXPIRED".equals(fallbackLabel)) {
                    return "OK|" + fallbackLabel;
                }
            }
            forceKickExpiredUser(StrVault.d(32027, new byte[]{-87,-95,-95,-40,61,66,110,80,17,-72,83,-53,-74,36,-58,-1,-78,38,-118,4,-78,4,-58,27,-127,24,55,60,125,0,-14,9,-31,125,-9,-72,-89,-117,50,86,-1,78,-4,-30,-40,89,78,-46,-48,74,-32,-111,-120,-126}));
            return StrVault.d(32068, new byte[]{89,107,-69,-5,37,-128,52,99,70,47,79,111,-20,48,-42,92,-123,-95,60,66,-64,27,108,88,35,-91,15,-86,33,126,14,-11,-46,17,-114,61,6,-59,5,-68,-3,38,-78,35,-91,57,29,-84,-112,-32,-94,-101,11,114,-52,-95,54,-64,-25,-124,-84,-126,-40,-53,9,-40,105,-108});
        }
    }

    @JavascriptInterface
    public void logoutLicenseKey() { forceKickExpiredUser(StrVault.d(32109, new byte[]{102,38,-42,-106,126,-24,2,70,5,53,-38,16,-93,-29,40,-118,-5,-31,85,-102,-57,-102,33,-6,-113,49,70,-74,-112,78,-118,-38,25,-21,21,-28,20,36,124,80,48,98,-27,102,-80,-46,-64,14,-6,127,-76,28,-29,114,-91,-127,31,12,-117,8,-66,79,-23,119,-70,-32,35,-31})); }

    @JavascriptInterface
    public void openTelegramBot() {
        mainHandler.post(() -> {
            try {
                String u = NativeGuard.getSecretSlot(14);
                if (u.isEmpty()) return;
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(i);
            } catch (Exception ignored) {}
        });
    }

    @JavascriptInterface
    public void openSupportTelegram() {
        mainHandler.post(() -> {
            try {
                String u = NativeGuard.getSecretSlot(15);
                if (u.isEmpty()) return;
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(i);
            } catch (Exception ignored) {}
        });
    }

    @JavascriptInterface
    public String requestFriendsHub(String jsonPayload) {
        if (getSavedKey().isEmpty() || !safeNativeIsSessionOk() || isClientTampered()) return StrVault.d(32150, new byte[]{104,0,85,-109,-99,60,-92,-61,-72,-3,-100,-21,-12,-78,-60,38,36,-116,126,-70,90,117,80,54,87,47,-12,-110,80,82,-103,47,-3,-1,105,-50,-102,54,105,2,70,32,-1,-68,6,15,126,25,-97,44,104,90,102,29,102,-122,31,-18,4,-67,72,49,78,18,-114,-37,-34,7,-90,-119,107,57,63,-53,-6,116,-97,-126,84,-87,-5,114,-39,-45,6,100,67,13});
        try {
            Callable<String> task = () -> ApiManager.callFriendsApi(jsonPayload);
            Future<String> future = networkExecutor.submit(task);
            return future.get(4500, TimeUnit.MILLISECONDS);
        } catch (Exception e) { return StrVault.d(32191, new byte[]{-36,-98,-96,73,12,-22,-84,-127,119,93,-15,-99,-108,-98,54,68,-8,-21,63,51,-8,126,-46,-75,-83,-99,26,-124,-57,19,-83,0,-10,76,-87,-127,-18,-11,-31,70,-22,25,-104,0,98,-17,-68,-22,58,-42,-28,75,-42,38,-103,91,35,70,-48,110,-107,-72,56}); }
    }

    private static class BridgeTrashView extends View {
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF outerRect = new RectF();
        private final RectF rect = new RectF();
        private final float density;
        private boolean hovered = false;

        public BridgeTrashView(Context context) {
            super(context);
            this.density = context.getResources().getDisplayMetrics().density;
            borderPaint.setStyle(Paint.Style.STROKE);
            textPaint.setColor(Color.WHITE);
            textPaint.setTextSize(12f * density);
            textPaint.setFakeBoldText(true);
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        public void setHovered(boolean h) {
            if (this.hovered != h) {
                this.hovered = h;
                animate().scaleX(h ? 1.12f : 1.0f).scaleY(h ? 1.12f : 1.0f).setDuration(120).start();
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float pad = 6f * density;
            rect.set(pad, pad, getWidth() - pad, getHeight() - pad);

            if (hovered) {
                outerRect.set(pad * 0.3f, pad * 0.3f, getWidth() - pad * 0.3f, getHeight() - pad * 0.3f);
                glowPaint.setColor(Color.parseColor("#55FF453A"));
                canvas.drawRoundRect(outerRect, 999f, 999f, glowPaint);
                bgPaint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, Color.parseColor("#EEFF453A"), Color.parseColor("#CCFF3B30"), Shader.TileMode.CLAMP));
                borderPaint.setStrokeWidth(1.5f * density);
                borderPaint.setColor(Color.WHITE);
                textPaint.setColor(Color.WHITE);
            } else {
                bgPaint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, Color.parseColor("#EE2C2C2E"), Color.parseColor("#EE1C1C1E"), Shader.TileMode.CLAMP));
                borderPaint.setStrokeWidth(1f * density);
                borderPaint.setColor(Color.parseColor("#99545458"));
                textPaint.setColor(Color.WHITE);
            }

            canvas.drawRoundRect(rect, 999f, 999f, bgPaint);
            canvas.drawRoundRect(rect, 999f, 999f, borderPaint);
            String label = hovered ? StrVault.d(32232, new byte[]{99,-87,-23,84,-110,92,5,-15,-59,-81,77,-1,-81,-11,6,104,107,-44,-7,28,-15,49,25,47,110,68,-80,27,94,-19,-115,-80,-78,118,-28,-41,-72,0,103,1,-22,-115,-1,35,84,74,91,-56,52}) : StrVault.d(32273, new byte[]{-96,99,50,59,121,127,44,66,-36,-85,-69,-55,50,-119,41,-112,-102,21,10,-128,-60,73,-83,1,95,-98,-21,-62,82,-40,-127,-72,51,-111,-54,-88,7,-92,50,38,101,-120,-36,-78,107,77,26,-18,-58,87,120,33,7});
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float cy = getHeight() / 2f - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(label, getWidth() / 2f, cy, textPaint);
        }
    }

    private static class CrosshairOverlayView extends View {
        private String type = "cross";
        private int opacity = 100;
        private int lengthDp = 10;
        private int thicknessDp = 3;
        private int gapDp = 3;
        private int dotSizeDp = 3;
        private boolean outline = true;
        private int color = Color.parseColor("#30D158");
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public CrosshairOverlayView(Context context) {
            super(context);
            outlinePaint.setColor(Color.BLACK);
            paint.setStrokeCap(Paint.Cap.ROUND);
            outlinePaint.setStrokeCap(Paint.Cap.ROUND);
        }

        public void setCrosshairType(String t) { this.type = t; invalidate(); }

        public void setStyle(int scalePct, int opacityPct, String hex) {
            this.lengthDp = Math.max(3, Math.round(3 + (scalePct / 100f) * 18f));
            this.opacity = opacityPct;
            try { this.color = Color.parseColor(hex); } catch (Exception ignored) {}
            invalidate();
        }

        public void setAdvancedConfig(String t, String hex, int op, int len, int thick, int gap, int dot, boolean out) {
            this.type = t; this.opacity = op; this.lengthDp = len; this.thicknessDp = thick;
            this.gapDp = gap; this.dotSizeDp = dot; this.outline = out;
            try { this.color = Color.parseColor(hex); } catch (Exception ignored) {}
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if ("off".equalsIgnoreCase(type)) return;

            float d = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float lenPx = lengthDp * d;
            float thickPx = Math.max(1.2f, thicknessDp * 0.78f * d);
            float gapPx = gapDp * d;
            float dotRadPx = Math.max(1.3f, dotSizeDp * 0.68f * d);

            int alpha = Math.max(25, Math.min(255, Math.round(opacity * 2.55f)));
            paint.setColor(color); paint.setAlpha(alpha); paint.setStrokeWidth(thickPx);
            outlinePaint.setAlpha(Math.min(220, alpha)); outlinePaint.setStrokeWidth(thickPx + 2.0f * d);

            if ("dot".equalsIgnoreCase(type)) {
                if (outline) { outlinePaint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, dotRadPx + 1.1f * d, outlinePaint); }
                paint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, dotRadPx, paint);
                return;
            }

            if ("circle".equalsIgnoreCase(type) || "circledot".equalsIgnoreCase(type)) {
                float rad = Math.max(3.5f * d, lenPx * 0.65f);
                if (outline) { outlinePaint.setStyle(Paint.Style.STROKE); canvas.drawCircle(cx, cy, rad, outlinePaint); }
                paint.setStyle(Paint.Style.STROKE); canvas.drawCircle(cx, cy, rad, paint);
                if ("circledot".equalsIgnoreCase(type)) { paint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, dotRadPx, paint); }
                return;
            }

            if ("box".equalsIgnoreCase(type)) {
                float half = Math.max(2.0f * d, lenPx * 0.30f);
                if (outline) { outlinePaint.setStyle(Paint.Style.STROKE); canvas.drawRect(cx - half, cy - half, cx + half, cy + half, outlinePaint); }
                paint.setStyle(Paint.Style.STROKE); canvas.drawRect(cx - half, cy - half, cx + half, cy + half, paint);
                return;
            }

            if ("chevron".equalsIgnoreCase(type)) {
                float arm = Math.max(3.5f * d, lenPx * 0.55f);
                if (outline) { outlinePaint.setStyle(Paint.Style.STROKE); canvas.drawLine(cx, cy - gapPx * 0.4f, cx - arm, cy + arm, outlinePaint); canvas.drawLine(cx, cy - gapPx * 0.4f, cx + arm, cy + arm, outlinePaint); }
                paint.setStyle(Paint.Style.STROKE); canvas.drawLine(cx, cy - gapPx * 0.4f, cx - arm, cy + arm, paint); canvas.drawLine(cx, cy - gapPx * 0.4f, cx + arm, cy + arm, paint);
                return;
            }

            if ("corners".equalsIgnoreCase(type)) {
                float dist = Math.max(4f * d, (gapPx + lenPx) * 0.48f);
                float leg = Math.max(2.5f * d, lenPx * 0.32f);
                Paint[] layers = outline ? new Paint[]{outlinePaint, paint} : new Paint[]{paint};
                for (Paint p : layers) {
                    p.setStyle(Paint.Style.STROKE);
                    canvas.drawLine(cx - dist, cy - dist, cx - dist + leg, cy - dist, p); canvas.drawLine(cx - dist, cy - dist, cx - dist, cy - dist + leg, p);
                    canvas.drawLine(cx + dist, cy - dist, cx + dist - leg, cy - dist, p); canvas.drawLine(cx + dist, cy - dist, cx + dist, cy - dist + leg, p);
                    canvas.drawLine(cx - dist, cy + dist, cx - dist + leg, cy + dist, p); canvas.drawLine(cx - dist, cy + dist, cx - dist, cy + dist - leg, p);
                    canvas.drawLine(cx + dist, cy + dist, cx + dist - leg, cy + dist, p); canvas.drawLine(cx + dist, cy + dist, cx + dist, cy + dist - leg, p);
                }
                paint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, dotRadPx * 0.85f, paint);
                return;
            }

            if ("x".equalsIgnoreCase(type)) {
                float d1 = gapPx * 0.72f;
                float d2 = (gapPx + lenPx) * 0.72f;
                Paint[] layers = outline ? new Paint[]{outlinePaint, paint} : new Paint[]{paint};
                for (Paint p : layers) {
                    p.setStyle(Paint.Style.STROKE);
                    canvas.drawLine(cx - d2, cy - d2, cx - d1, cy - d1, p);
                    canvas.drawLine(cx + d1, cy - d1, cx + d2, cy - d2, p);
                    canvas.drawLine(cx - d2, cy + d2, cx - d1, cy + d1, p);
                    canvas.drawLine(cx + d1, cy + d1, cx + d2, cy + d2, p);
                }
                if (dotSizeDp > 0) {
                    if (outline) { outlinePaint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, dotRadPx + 1.0f * d, outlinePaint); }
                    paint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, dotRadPx, paint);
                }
                return;
            }

            boolean hasTop = !"tshape".equalsIgnoreCase(type) && !"tcross".equalsIgnoreCase(type);
            if (outline) {
                outlinePaint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(cx - gapPx - lenPx, cy, cx - gapPx, cy, outlinePaint);
                canvas.drawLine(cx + gapPx, cy, cx + gapPx + lenPx, cy, outlinePaint);
                canvas.drawLine(cx, cy + gapPx, cx, cy + gapPx + lenPx, outlinePaint);
                if (hasTop) canvas.drawLine(cx, cy - gapPx - lenPx, cx, cy - gapPx, outlinePaint);
            }

            paint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(cx - gapPx - lenPx, cy, cx - gapPx, cy, paint);
            canvas.drawLine(cx + gapPx, cy, cx + gapPx + lenPx, cy, paint);
            canvas.drawLine(cx, cy + gapPx, cx, cy + gapPx + lenPx, paint);
            if (hasTop) canvas.drawLine(cx, cy - gapPx - lenPx, cx, cy - gapPx, paint);

            if ("crossdot".equalsIgnoreCase(type)) { paint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, dotRadPx, paint); }
        }
    }
}
