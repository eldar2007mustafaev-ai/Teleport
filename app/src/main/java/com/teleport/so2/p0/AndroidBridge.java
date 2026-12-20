package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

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
import java.util.concurrent.atomic.AtomicBoolean;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class AndroidBridge {

    private final AtomicBoolean activateInFlight = new AtomicBoolean(false);
    private static final String PREF_FIRST_LOGIN_DONE = StrVault.d(22567, new byte[]{60,8,-9,90,29,55,-25,-28,-114,-7,-94,47,-118,-95,-73,20,90,-62,-91,-56,-108,-41});
    private static final String KEYSTORE_ALIAS_STRONGBOX = StrVault.d(26150, new byte[]{-117,34,-7,-16,-89,14,125,127,5,-77,-55,121,-91,-44,94,-118,41,-60,94,-4,43,-50,-93,27,-18,51,64,-58,-31});
    private static final String KEYSTORE_ALIAS_TEE = StrVault.d(29733, new byte[]{14,-3,-13,54,-121,109,-48,-71,33,-47,37,11,17,75,-43,-126,67,-48,17,-125,15,13,27});
    private static final String VAULT_PREF_NAME = StrVault.d(33316, new byte[]{-87,64,41,-15,115,-5,59,-16,-28,-28,-50,33,116,-127,23,-40,87,-30,-38,-101,-99,119,103,-87,-79,127,-78});
    private static final String VAULT_ENC_KEY = StrVault.d(36899, new byte[]{-68,-113,114,-72,84,-71,-28,116,-38,81,-71,-99,-81,12,-59,-83,-83,34,-90,36,-50});
    private static final String VAULT_FIXED_AAD = StrVault.d(40482, new byte[]{-59,-69,73,-125,76,45,12,68,-31,-104,-99,-103,-97,104,-116,124,-69,-124,-48,101,-63,95,-35,-30,-100});

    private static volatile String sCachedDrmHwid = null;
    private static boolean isNativeLoaded() { return O0Il.isLoaded(); }
    private static String nativeComputeHwid(String drmHex, String androidId, String boardInfo) { return O0Il.m10(drmHex, androidId, boardInfo); }
    private static boolean nativeIsBlacklisted(String candidate) { return O0Il.m14(candidate); }
    private static boolean nativeIsSessionVerified() { return O0Il.m16() && ((O0Il.m23() & 0x1FF) == 0x1FF); }
    private static void nativeForceTerminate() { O0Il.m18(); }

    private final Context context;
    private final Activity activity;
    private final SharedPreferences prefs;
    private final SharedPreferences vaultPrefs;
    private final SharedPreferences legacyPrefs;
    private final SharedPreferences profilePrefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService networkExecutor = Executors.newCachedThreadPool();
    private final ExecutorService capsuleExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService memoryExecutor = Executors.newSingleThreadExecutor();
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
    private static android.widget.LinearLayout stretchConfirmBanner;
    private static Runnable stretchConfirmTick;
    private String selectedStretchRatio = StrVault.d(44065, new byte[]{32,-35,-82});

    private CrosshairOverlayView crosshairView;
    private WindowManager.LayoutParams crosshairParams;
    private boolean isCrosshairShown = false;
    private int crosshairOffsetXDp = 0;
    private int crosshairOffsetYDp = 0;
    private boolean stealthOverlayFlag = false;

    public AndroidBridge(Activity activity) {
        this.activity = activity;
        this.context = activity.getApplicationContext();
        this.prefs = context.getSharedPreferences(StrVault.d(47648, new byte[]{-80,-28,73,-28,4,-2,18,57,-105,117,15,-74,44,4,83,95,-78,113,113,-90,-110}), Context.MODE_PRIVATE);
        this.vaultPrefs = context.getSharedPreferences(VAULT_PREF_NAME, Context.MODE_PRIVATE);
        this.legacyPrefs = context.getSharedPreferences(StrVault.d(51231, new byte[]{-33,105,-121,90,76,88,-99,86,18,122,23,-84,54,16,-57,-70,49,126}), Context.MODE_PRIVATE);
        this.profilePrefs = context.getSharedPreferences(StrVault.d(54814, new byte[]{-28,-68,25,-91,28,2,-99,-81,55,-45,-96,122,16,102,-28,-72,-126,14,-1,-53,-64,-124,91,6,-113,-122}), Context.MODE_PRIVATE);
        this.windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);

        migrateExistingKeysAcrossStores();

        String restoredKey = readEncryptedKeyFromVault();
        long lastServerOk = prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L);
        long nowBoot = System.currentTimeMillis();
        if (!restoredKey.isEmpty() && !isBlacklistedArtifact(restoredKey)
                && lastServerOk > 0L && nowBoot >= lastServerOk && (nowBoot - lastServerOk) < SESSION_CACHE_MS) {
            safeNativeSetSession(restoredKey, true);
            if (safeNativeIsSessionOk()) {
                prefs.edit().putBoolean(PREF_FIRST_LOGIN_DONE, true).apply();
                ApiManager.setSessionVerified(true);
                SecurityShield.issueVerifiedSessionToken(context, restoredKey);
                RemotePayloadVault.syncAsync(context, restoredKey, getAllHwidCandidatesCsv(restoredKey));
            } else {
                ApiManager.setSessionVerified(false);
            }
        } else {
            safeNativeSetSession("", false);
            ApiManager.setSessionVerified(false);
        }

        this.configManager = new ConfigManager(context);
        this.shizukuExecutor = ShizukuManager.getSharedExecutor(context);
        this.configManager.refreshConfigAsync(() -> {
            if (activity instanceof Il0O) {
                ((Il0O) activity).onNativeRemoteConfigUpdated();
            }
        });

        TeleportEngine.init(context);
        startLicenseWatchdog();
    }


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
        try { O0lI.requestStop(context); } catch (Throwable ignored) {}
        try { TeleportNotifControl.dismissAll(context); } catch (Throwable ignored) {}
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
        try { context.stopService(new android.content.Intent(context, IlO0.class)); } catch (Throwable ignored) {}
    }

    public boolean tryRestoreNativeSessionAfterRecovery() {
        if (isClientTampered()) return false;
        String k = getSavedKey();
        if (k == null || k.isEmpty()) return false;
        safeNativeSetSession(k, true);
        return isSessionHardVerified();
    }

    public boolean isSessionHardVerified() {
        if (isClientTampered()) return false;
        String k = getSavedKey();
        if (k == null || k.isEmpty() || isBlacklistedArtifact(k)) return false;
        return NativeGuard.isIntegrityOk()
                && NativeGuard.isSessionActive()
                && safeNativeIsSessionOk()
                && ServerPulseGuard.isServerReachable();
    }

    public String getActiveChatHwid() {
        String k = getSavedKey();
        if (k != null && !k.isEmpty()) {
            String bound = prefs.getString(StrVault.d(58397, new byte[]{76,-121,-52,14,52,-57,28,-103,-107,32,100}) + k, "");
            if (bound != null && !bound.isEmpty() && !isBlacklistedArtifact(bound)) {
                return bound.trim().toLowerCase(Locale.US);
            }
        }
        String globalBound = prefs.getString(StrVault.d(58417, new byte[]{35,88,-65,-76,115,55,-43,-58,102,-21,-66,51,-122,-42,59,117,-78,78}), "");
        if (globalBound != null && !globalBound.isEmpty() && !isBlacklistedArtifact(globalBound)) {
            return globalBound.trim().toLowerCase(Locale.US);
        }
        return getImmutableDrmId().toLowerCase(Locale.US);
    }


    public String getConfigJson() {
        if (!safeNativeIsSessionOk() || !NativeGuard.isIntegrityOk()) {
            return "";
        }
        String json = configManager.getVerifiedConfigJson();
        return json == null ? "" : json;
    }



    public boolean applyConfig(String key, String value) {
        if (!safeNativeIsSessionOk() || !NativeGuard.isIntegrityOk()) {
            return false;
        }
        return configManager.applyConfig(key, value);
    }




    public String runCapsule(String id) {
        JSONObject response = new JSONObject();
        JSONArray resultsArray = new JSONArray();
        try {
            response.put(StrVault.d(7563, new byte[]{51,4}), id == null ? "" : id);
            if (!NativeGuard.isIntegrityOk()) {
                NativeGuard.terminate();
                response.put(StrVault.d(11146, new byte[]{-70,-54}), false);
                response.put(StrVault.d(14729, new byte[]{65,59,-23,70,-101}), StrVault.d(18312, new byte[]{-57,6,93,-117,100,112,-65,-96,-91,-77,-105,-43,72,-1,-16,-76,93,19,0,8,-5,5}));
                response.put(StrVault.d(21895, new byte[]{-98,80,121,50,-30,-55,37}), resultsArray);
                return response.toString();
            }
            if (!safeNativeIsSessionOk()) {
                response.put(StrVault.d(25478, new byte[]{57,-61}), false);
                response.put(StrVault.d(29061, new byte[]{-118,-124,89,9,-12}), StrVault.d(32644, new byte[]{80,106,82,37,-68,10,-86,45,-102,52,24,13,41,-96,41,54,-122,112,51,-107}));
                response.put(StrVault.d(36227, new byte[]{-47,-117,25,-107,95,-94,-118}), resultsArray);
                return response.toString();
            }
            ConfigManager.Capsule capsule = configManager.getCapsuleById(id);
            if (capsule == null) {
                response.put(StrVault.d(39810, new byte[]{-29,63}), false);
                response.put(StrVault.d(43393, new byte[]{-125,-3,4,36,-63}), StrVault.d(46976, new byte[]{-106,-117,38,-56,39,-117,-31,51,76,-80,42,-2,-120,-7,-109,48,-61,-114,57,85,-82,-90,40,46,-120,-106,62,-75,-125,17,-116,125,109,99,-96,31}));
                response.put(StrVault.d(50559, new byte[]{-2,67,108,-32,51,99,-67}), resultsArray);
                return response.toString();
            }
            if (!capsule.enabled) {
                response.put(StrVault.d(54142, new byte[]{20,-12}), false);
                response.put(StrVault.d(57725, new byte[]{-118,-78,33,-102,-48}), StrVault.d(61308, new byte[]{-25,107,116,62,43,-102,-62,4,105,-2,-107,73,91,100,108,54,57,-66,-72}));
                response.put(StrVault.d(6891, new byte[]{0,49,114,31,88,101,-44}), resultsArray);
                return response.toString();
            }
            if (StrVault.d(10474, new byte[]{54,113,122,-90,16,-96,85}).equalsIgnoreCase(capsule.requires) && !shizukuExecutor.isAvailable()) {
                shizukuExecutor.requestPermission();
                response.put(StrVault.d(14057, new byte[]{34,-91}), false);
                response.put(StrVault.d(17640, new byte[]{-117,82,76,46,95}), StrVault.d(21223, new byte[]{-106,73,60,101,-40,-60,-97,83,11,-102,-83,-120,-85,113,-53,77,-93,-9,96,9,-74,14,-85}));
                response.put(StrVault.d(24806, new byte[]{-32,-87,44,10,-48,-54,-42}), resultsArray);
                return response.toString();
            }
            if (!ConfigManager.validateCapsuleCommands(capsule.commands)) {
                response.put(StrVault.d(28389, new byte[]{4,100}), false);
                response.put(StrVault.d(31972, new byte[]{18,-79,-95,-21,114}), StrVault.d(35555, new byte[]{116,127,-103,42,-37,36,99,-70,-45,58,-93,72,-19,-107,103,-92,22,100,-79,78,109,-69,76,63,74,-72,117,-95,-70,78,-60,127,-105,-74,-76,13,104,56,-29,29}));
                response.put(StrVault.d(39138, new byte[]{65,-34,116,-33,-25,-68,-110}), resultsArray);
                return response.toString();
            }
            boolean allOk = true;
            List<ShizukuExecutor.CommandResult> batchResults = shizukuExecutor.executeCommandsBatch(capsule.commands);
            for (int i = 0; i < capsule.commands.size(); i++) {
                String cmd = capsule.commands.get(i);
                ShizukuExecutor.CommandResult res = i < batchResults.size()
                        ? batchResults.get(i)
                        : new ShizukuExecutor.CommandResult(false, -1, StrVault.d(42721, new byte[]{-24,28,-51,126,104,15,-19,17,35}));
                JSONObject item = new JSONObject();
                item.put(StrVault.d(46304, new byte[]{-74,97,6,-89,114,35,67}), cmd);
                item.put(StrVault.d(49887, new byte[]{-23,64}), res.success);
                item.put(StrVault.d(53470, new byte[]{-92,38,-102,-128,93,109,-26,81}), res.exitCode);
                item.put(StrVault.d(57053, new byte[]{18,97,9,-59,103,45}), res.output);
                resultsArray.put(item);
                if (!res.success) {
                    allOk = false;
                }
            }
            response.put(StrVault.d(60636, new byte[]{-3,-46}), allOk);
            response.put(StrVault.d(6219, new byte[]{13,31,24,-68,-102}), allOk ? "" : StrVault.d(9802, new byte[]{40,-25,104,-24,-58,51,-95,-56,-70,108,-18,60,117,-69,-39,119,-78,-97,22,48,-49,44,-4,51,33,105,-49}));
            response.put(StrVault.d(13385, new byte[]{97,-21,-40,47,-29,107,-65}), resultsArray);
        } catch (Throwable t) {
            try {
                response.put(StrVault.d(16968, new byte[]{-25,-68}), false);
                response.put(StrVault.d(20551, new byte[]{90,36,-120,123,-121}), t.getMessage() == null ? StrVault.d(24134, new byte[]{-79,-20,43,80,-19,-29,-41,-36,3,99,53,90,-34,-26,-53}) : t.getMessage());
                response.put(StrVault.d(27717, new byte[]{-37,98,69,-6,72,117,-21}), resultsArray);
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
        String baseKey = u.split(StrVault.m(1663324843, new byte[]{-23}))[0];
        String[] parts = baseKey.split(StrVault.m(1997873174, new byte[]{23}));
        if (parts.length < 2 || parts.length > 3) return false;
        String prefix = parts[0];
        boolean validPrefix = prefix.startsWith(StrVault.d(31300, new byte[]{-51,-42})) || StrVault.d(34883, new byte[]{-39,-72,19,-84,-99}).equals(prefix) || StrVault.d(38466, new byte[]{24,9,-34,-20,-102}).equals(prefix);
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
                prefs.getString(StrVault.d(51700, new byte[]{-76,84,-49,120,41,-49,-85,-124,-68,-73,-44,27,54,-128,-24,-72,19}), ""),
                profilePrefs.getString(StrVault.d(55273, new byte[]{57,-64,22,-28,-100,-24,-82,50,80,-83,25,124,-8}), ""),
                legacyPrefs.getString(StrVault.d(58846, new byte[]{-114,104,81,-124,81,-122,44,-122,-111,-81,-56}), ""),
                SecurityShield.getVerifiedKey(context)
        };
        for (String cand : candidates) {
            String clean = ApiManager.normalizeKeyInput(cand);
            if (clean.length() >= 5 && !isBlacklistedArtifact(clean)) {
                saveEncryptedKeyToVault(clean);
                prefs.edit().putBoolean(PREF_FIRST_LOGIN_DONE, true).apply();
                safeNativeSetSession(clean, true);
                break;
            }
        }
        prefs.edit().remove(StrVault.d(4419, new byte[]{79,-122,101,-83,-100,99,-70,90,-115,-84,-19,-50,-100,-42,61,-64,46})).apply();
        profilePrefs.edit().remove(StrVault.d(7992, new byte[]{-63,-40,-100,-7,90,19,6,84,8,22,46,-80,-126})).apply();
        legacyPrefs.edit().remove(StrVault.d(11565, new byte[]{-29,92,68,-73,25,-4,-50,-112,33,2,110})).apply();
    }

    private static final long SESSION_CACHE_MS = 6L * 60L * 60L * 1000L; // 6 hours
    private static final long SHORT_REMAINING_THRESHOLD_MS = 15L * 60L * 1000L;
    private static final long SHORT_REMAINING_CACHE_MS = 25L * 1000L;
    private static final String PREF_SERVER_CLOCK_OFFSET = StrVault.d(57302, new byte[]{81,43,91,-53,-106,78,107,1,6,-24,-110,90,-34,27,8,85,-38,-50,11,-16,29,-80});
    private volatile String cachedVaultKey = null;

    private void saveNativeSessionTicket(String ticket) {
        if (ticket != null && ticket.startsWith(StrVault.d(54017, new byte[]{-30,41,42,63,31,-48,-45,-66}))) {
            SecurityShield.putSecurePref(context, StrVault.d(54033, new byte[]{99,101,-49,20,91,90,-20,86,126,96,5,-57,-95,110,-30}), ticket);
            String sealedTkt = sealFallbackRawHwidBound(ticket);
            if (!sealedTkt.isEmpty()) {
                vaultPrefs.edit().putString(StrVault.d(15138, new byte[]{39,-72,78,-49,-99,54,95,-10,31,2,-112}), sealedTkt).apply();
            }
            prefs.edit().remove(StrVault.d(54049, new byte[]{109,66,-51,8,-97,0,78,56,-105,-90,102,10,112,-9,46})).apply();
        }
    }

    private String readSavedNativeSessionTicket() {
        String t = SecurityShield.getSecurePref(context, StrVault.d(54033, new byte[]{99,101,-49,20,91,90,-20,86,126,96,5,-57,-95,110,-30}));
        if (t != null && t.startsWith(StrVault.d(54017, new byte[]{-30,41,42,63,31,-48,-45,-66}))) return t;
        String s2 = vaultPrefs.getString(StrVault.d(18711, new byte[]{32,-58,-79,-71,-38,0,106,-120,51,124,-20}), "");
        String dec = unsealFallbackRawHwidBound(s2);
        if (dec != null && dec.startsWith(StrVault.d(54017, new byte[]{-30,41,42,63,31,-48,-45,-66}))) return dec;
        return "";
    }

    private void safeNativeSetSession(String key, boolean ok) {
        if (isNativeLoaded()) {
            try {
                if (!ok || key == null || key.isEmpty()) {
                    O0Il.m15("", "", false, 0L);
                    prefs.edit().remove(StrVault.d(54049, new byte[]{109,66,-51,8,-97,0,78,56,-105,-90,102,10,112,-9,46})).apply();
                    vaultPrefs.edit().remove(StrVault.d(22284, new byte[]{-61,-54,-125,-83,-91,-22,-89,13,73,-87,-126})).apply();
                    SecurityShield.putSecurePref(context, StrVault.d(54033, new byte[]{99,101,-49,20,91,90,-20,86,126,96,5,-57,-95,110,-30}), "");
                    return;
                }
                String freshTkt = ApiManager.getLastIssuedNativeTicket();
                if (freshTkt != null && freshTkt.startsWith(StrVault.d(54017, new byte[]{-30,41,42,63,31,-48,-45,-66}))) {
                    saveNativeSessionTicket(freshTkt);
                }
                if (O0Il.m16()) {
                    return;
                }
                String savedTkt = readSavedNativeSessionTicket();
                if (!savedTkt.isEmpty()) {
                    String csv = getAllHwidCandidatesCsv(key);
                    if (csv != null && !csv.isEmpty()) {
                        for (String cand : csv.split(StrVault.k(1513226078, 734988985, new byte[]{5}))) {
                            String h = cand.trim();
                            if (!h.isEmpty() && O0Il.m37(key, h, savedTkt)) {
                                return;
                            }
                        }
                    }
                    String hwid = getImmutableDrmId();
                    if (hwid != null && !hwid.isEmpty()) {
                        O0Il.m37(key, hwid, savedTkt);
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
        KeyStore ks = KeyStore.getInstance(StrVault.d(42049, new byte[]{-71,18,50,-66,110,-117,-101,-120,-20,-34,-22,-86,-122,-46,91}));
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
                KeyGenerator kgStrong = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, StrVault.d(45632, new byte[]{-106,-21,-42,-88,-48,-97,12,-127,77,-85,113,-60,20,-81,-93}));
                KeyGenParameterSpec strongSpec = new KeyGenParameterSpec.Builder(
                        KEYSTORE_ALIAS_STRONGBOX,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).setIsStrongBoxBacked(true).build();
                kgStrong.init(strongSpec);
                return kgStrong.generateKey();
            } catch (Throwable ignored) {}
        }

        KeyGenerator kgTee = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, StrVault.d(49215, new byte[]{43,9,15,-71,98,53,-70,-16,-95,91,-76,-62,-39,65,-77}));
        KeyGenParameterSpec teeSpec = new KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS_TEE,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build();
        kgTee.init(teeSpec);
        return kgTee.generateKey();
    }

    private String sealFallbackKeyHwidBound(String norm) {
        try {
            String salt = getImmutableDrmId() + StrVault.m(1642392656, new byte[]{84}) + VAULT_FIXED_AAD;
            MessageDigest md = MessageDigest.getInstance(StrVault.d(4042, new byte[]{-15,87,-29,92,114,-70,71}));
            byte[] pad = md.digest(salt.getBytes(StandardCharsets.UTF_8));
            byte[] plain = norm.getBytes(StandardCharsets.UTF_8);
            byte[] xored = new byte[plain.length];
            for (int i = 0; i < plain.length; i++) {
                xored[i] = (byte) (plain[i] ^ pad[i % pad.length]);
            }
            String mac = sha256Hex16(norm + StrVault.m(1241345774, new byte[]{103}) + salt);
            return mac + StrVault.k(273797542, 388729982, new byte[]{-68}) + Base64.encodeToString(xored, Base64.NO_WRAP);
        } catch (Throwable t) {
            return "";
        }
    }

    private String unsealFallbackKeyHwidBound(String sealed) {
        try {
            if (sealed == null || !sealed.contains(StrVault.m(779019531, new byte[]{72}))) return "";
            String[] p = sealed.split(StrVault.d(52798, new byte[]{116,-36}), 2);
            if (p.length != 2 || p[0].length() != 16) return "";
            String salt = getImmutableDrmId() + StrVault.m(1667427598, new byte[]{90}) + VAULT_FIXED_AAD;
            MessageDigest md = MessageDigest.getInstance(StrVault.d(7083, new byte[]{-27,87,46,-120,-106,85,83}));
            byte[] pad = md.digest(salt.getBytes(StandardCharsets.UTF_8));
            byte[] xored = Base64.decode(p[1], Base64.NO_WRAP);
            if (pad == null || pad.length == 0 || xored == null) return "";
            byte[] plain = new byte[xored.length];
            for (int i = 0; i < xored.length; i++) {
                plain[i] = (byte) (xored[i] ^ pad[i % pad.length]);
            }
            String dec = ApiManager.normalizeKeyInput(new String(plain, StandardCharsets.UTF_8));
            String expectedMac = sha256Hex16(dec + StrVault.k(225200361, 920623551, new byte[]{-76}) + salt);
            if (expectedMac.equals(p[0]) && !isBlacklistedArtifact(dec)) {
                return dec;
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private String sealFallbackRawHwidBound(String rawVal) {
        try {
            if (rawVal == null || rawVal.isEmpty()) return "";
            String salt = getImmutableDrmId() + StrVault.m(845064210, new byte[]{-118}) + VAULT_FIXED_AAD;
            MessageDigest md = MessageDigest.getInstance(StrVault.d(25857, new byte[]{-73,43,49,125,-61,-88,127}));
            byte[] pad = md.digest(salt.getBytes(StandardCharsets.UTF_8));
            byte[] plain = rawVal.getBytes(StandardCharsets.UTF_8);
            byte[] xored = new byte[plain.length];
            for (int i = 0; i < plain.length; i++) xored[i] = (byte) (plain[i] ^ pad[i % pad.length]);
            String mac = sha256Hex16(rawVal + StrVault.m(714300834, new byte[]{7}) + salt);
            return mac + StrVault.k(904704952, 799240976, new byte[]{93}) + Base64.encodeToString(xored, Base64.NO_WRAP);
        } catch (Throwable t) {
            return "";
        }
    }

    private String unsealFallbackRawHwidBound(String sealed) {
        try {
            if (sealed == null || !sealed.contains(StrVault.m(1490624471, new byte[]{-107}))) return "";
            String[] p = sealed.split(StrVault.d(56381, new byte[]{49,42}), 2);
            if (p.length != 2 || p[0].length() != 16) return "";
            String salt = getImmutableDrmId() + StrVault.m(1660973003, new byte[]{22}) + VAULT_FIXED_AAD;
            MessageDigest md = MessageDigest.getInstance(StrVault.d(29430, new byte[]{-80,54,-67,-109,-49,111,-102}));
            byte[] pad = md.digest(salt.getBytes(StandardCharsets.UTF_8));
            byte[] xored = Base64.decode(p[1], Base64.NO_WRAP);
            if (pad == null || pad.length == 0 || xored == null) return "";
            byte[] plain = new byte[xored.length];
            for (int i = 0; i < xored.length; i++) plain[i] = (byte) (xored[i] ^ pad[i % pad.length]);
            String dec = new String(plain, StandardCharsets.UTF_8);
            String expectedMac = sha256Hex16(dec + StrVault.k(91068064, 1509942721, new byte[]{11}) + salt);
            return expectedMac.equals(p[0]) ? dec : "";
        } catch (Throwable ignored) {}
        return "";
    }

    private void saveEncryptedKeyToVault(String cleanKey) {
        String norm = ApiManager.normalizeKeyInput(cleanKey);
        cachedVaultKey = norm;
        if (norm.isEmpty()) {
            vaultPrefs.edit().remove(VAULT_ENC_KEY).remove(VAULT_ENC_KEY + StrVault.d(59964, new byte[]{-27,-69,27})).remove(VAULT_ENC_KEY + StrVault.d(5547, new byte[]{127,-42,-73})).apply();
            safeNativeSetSession("", false);
            return;
        }
        boolean keystoreOk = false;
        try {
            Cipher cipher = Cipher.getInstance(StrVault.d(10124, new byte[]{56,84,58,80,-1,11,-73,113,38,-11,-13,-24,-30,104,75,-93,-95}));
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreSecret());
            byte[] iv = cipher.getIV();
            cipher.updateAAD(VAULT_FIXED_AAD.getBytes(StandardCharsets.UTF_8));
            byte[] enc = cipher.doFinal(norm.getBytes(StandardCharsets.UTF_8));
            String blob = Base64.encodeToString(iv, Base64.NO_WRAP) + StrVault.m(900928452, new byte[]{120}) + Base64.encodeToString(enc, Base64.NO_WRAP);
            vaultPrefs.edit().putString(VAULT_ENC_KEY, blob).remove(VAULT_ENC_KEY + StrVault.d(9130, new byte[]{113,-26,-79})).apply();
            keystoreOk = true;
        } catch (Throwable ignored) {}
        String sealedFb = sealFallbackKeyHwidBound(norm);
        if (!sealedFb.isEmpty()) {
            vaultPrefs.edit().putString(VAULT_ENC_KEY + StrVault.d(12713, new byte[]{44,-43,-5}), sealedFb).remove(VAULT_ENC_KEY + StrVault.d(16296, new byte[]{-93,49,81})).apply();
        } else if (!keystoreOk) {
            vaultPrefs.edit().remove(VAULT_ENC_KEY + StrVault.d(19879, new byte[]{16,100,15})).apply();
        }
    }

    private String readEncryptedKeyFromVault() {
        String memCached = cachedVaultKey;
        if (memCached != null) {
            if (memCached.isEmpty()) return "";
            if (!isBlacklistedArtifact(memCached)) return memCached;
        }
        try {
            String blob = vaultPrefs.getString(VAULT_ENC_KEY, "");
            if (blob != null && blob.contains(StrVault.m(1131288213, new byte[]{91}))) {
                String[] parts = blob.split(StrVault.k(978189481, 650501449, new byte[]{96}), 2);
                if (parts.length == 2) {
                    byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
                    byte[] enc = Base64.decode(parts[1], Base64.NO_WRAP);
                    if (iv != null && iv.length > 0 && enc != null && enc.length > 0) {
                        Cipher cipher = Cipher.getInstance(StrVault.d(13165, new byte[]{-3,112,71,31,-69,104,-67,118,53,-52,112,-109,-86,-7,9,-82,-91}));
                        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKeystoreSecret(), new GCMParameterSpec(128, iv));
                        cipher.updateAAD(VAULT_FIXED_AAD.getBytes(StandardCharsets.UTF_8));
                        String dec = ApiManager.normalizeKeyInput(new String(cipher.doFinal(enc), StandardCharsets.UTF_8));
                        if (!isBlacklistedArtifact(dec)) {
                            cachedVaultKey = dec;
                            return dec;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        try {
            String s2 = vaultPrefs.getString(VAULT_ENC_KEY + StrVault.d(23462, new byte[]{43,-101,-95}), "");
            String dec = unsealFallbackKeyHwidBound(s2);
            if (!dec.isEmpty()) {
                cachedVaultKey = dec;
                return dec;
            }
        } catch (Throwable ignored) {}

        // One-time migration from legacy _fb then immediate wipe
        try {
            String fb = vaultPrefs.getString(VAULT_ENC_KEY + StrVault.d(27045, new byte[]{13,77,107}), "");
            if (fb != null && !fb.isEmpty()) {
                byte[] decBytes = Base64.decode(fb, Base64.NO_WRAP);
                String dec = decBytes != null ? ApiManager.normalizeKeyInput(new String(decBytes, StandardCharsets.UTF_8)) : "";
                vaultPrefs.edit().remove(VAULT_ENC_KEY + StrVault.d(30628, new byte[]{90,-80,81})).apply();
                if (!isBlacklistedArtifact(dec) && !dec.isEmpty()) {
                    saveEncryptedKeyToVault(dec);
                    return dec;
                }
            }
        } catch (Throwable ignored) {}
        cachedVaultKey = "";
        return "";
    }

    private boolean isBlacklistedArtifact(String val) {
        if (val == null || val.trim().isEmpty()) return true;
        if (isNativeLoaded()) {
            try { if (nativeIsBlacklisted(val)) return true; } catch (Throwable ignored) {}
        }
        String u = val.trim().toUpperCase(Locale.US);
        return u.contains(StrVault.d(16206, new byte[]{44,-55,108,16,-126,-76,114,-95,-96,65,50,-1,-42,-102,-53,57})) || u.contains(StrVault.d(19247, new byte[]{-18,42,96,44,-26,-70,62,87,60,56,2,3,34,-8,-62,90})) || u.contains(StrVault.d(22288, new byte[]{-122,-47,81,-111,-109,41,-71,36,13,-69,-8,96})) || u.contains(StrVault.d(25329, new byte[]{60,107,68,-113,-104,89,19,67,-19,74,99,63,127,38,-112,-122,-115,39,97,59,4})) || u.contains(StrVault.d(28370, new byte[]{-95,-39,18,35,-104,53,-68,42,-90})) || u.contains(StrVault.d(31411, new byte[]{-43,-42,58,-49,-8})) || u.contains(StrVault.d(34452, new byte[]{7,109,84,-23,-10,-25,107,-57})) || u.contains(StrVault.d(37493, new byte[]{50,-100,102,55,96,8,99,88,7})) || u.contains(StrVault.d(40534, new byte[]{-91,-35,16,92,8,-103})) || u.contains(StrVault.d(43575, new byte[]{18,107,-55,62,92,80,82})) || u.contains(StrVault.d(46616, new byte[]{70,-103,123,21,-4,50,-112,106,10,-43,-52,-116,-118,64,-34,-93,68}));
    }

    private boolean isFridaOrXposedActive() {
        try { Class.forName(StrVault.d(49657, new byte[]{-113,-56,32,-4,94,35,48,-111,32,-127,115,-94,-71,103,20,96,23,-78,16,-44,99,48,-14,83,68,5,-47,2,-85,-10,-111,-27,74,-44,-25})); return true; } catch (Throwable ignored) {}
        try (BufferedReader br = new BufferedReader(new FileReader(StrVault.d(52698, new byte[]{-92,-103,97,23,-51,-33,122,-78,63,54,125,-65,120,-11,32})))) {
            String line;
            while ((line = br.readLine()) != null) {
                String l = line.toLowerCase(Locale.US);
                if (l.contains(StrVault.d(55739, new byte[]{-32,-53,-41,-42,-5,-42,-32,127,101,-108,30})) || l.contains(StrVault.d(58780, new byte[]{109,-97,107,115,-120,39,-45,62,-87,-66,-94})) || l.contains(StrVault.d(61821, new byte[]{-45,52,-40,118,-1,11,38,-5,-67,72,109,32})) || l.contains(StrVault.d(4862, new byte[]{-106,-74,82,88,82,-69,84,35,-92,31,83,-3}))) return true;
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
            MessageDigest md = MessageDigest.getInstance(StrVault.d(34211, new byte[]{37,95,1,-41,-78,-96,-81}));
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) hex.append(String.format(StrVault.d(37794, new byte[]{-44,103,49,96}), digest[i]));
            return hex.toString();
        } catch (Exception e) { return StrVault.d(41377, new byte[]{32,-45,-22,-34,-13,-68,13,51,91,125,-6,-114,69,-71,-76,-65}); }
    }

    private String getRawDrmHex() {
        String savedDrm = prefs.getString(StrVault.d(44677, new byte[]{-7,-126,-81,9,-24,45,-34,16,86,-42,-116,-16,26,-105,-105,94,62,-73,-81,73,102,125}), "");
        if (savedDrm != null && savedDrm.length() >= 8) return savedDrm;
        String res = "";
        UUID widevineUuid = new UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L);
        for (int attempt = 0; attempt < 2; attempt++) {
            MediaDrm drm = null;
            try {
                drm = new MediaDrm(widevineUuid);
                byte[] drmId = drm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID);
                if (drmId != null && drmId.length >= 4) {
                    StringBuilder drmHex = new StringBuilder(drmId.length * 2);
                    for (byte b : drmId) drmHex.append(String.format(Locale.US, StrVault.d(28275, new byte[]{122,-18,57,-44}), b));
                    res = drmHex.toString();
                }
            } catch (Throwable ignored) {
            } finally {
                if (drm != null) {
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) drm.close();
                        else drm.release();
                    } catch (Throwable ignored) {}
                }
            }
            if (res.length() >= 8) break;
            if (attempt == 0) {
                try { Thread.sleep(35L); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
            }
        }
        if (res.length() >= 8) {
            prefs.edit().putString(StrVault.d(44677, new byte[]{-7,-126,-81,9,-24,45,-34,16,86,-42,-116,-16,26,-105,-105,94,62,-73,-81,73,102,125}), res).apply();
        }
        return res;
    }

    private String readAndroidIdSafe() {
        try {
            String aid = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (aid != null) {
                aid = aid.trim().toLowerCase(Locale.US);
                if (!aid.isEmpty() && !StrVault.d(56016, new byte[]{114,93,62,-29}).equals(aid) && !StrVault.d(33452, new byte[]{60,70,-8,-32,-81,-93,61,109,-34,-102,124,47,-119,-98,-26,67}).equals(aid)) {
                    return aid;
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private String buildBoardInfo() {
        return Build.BOARD + "|" + Build.BRAND + "|" + Build.DEVICE + "|" + Build.HARDWARE + "|" + Build.MODEL;
    }

    private String buildDeviceInfoTriplet() {
        String brand = (Build.BRAND != null ? Build.BRAND.trim() : "").replace('|', '_');
        String model = (Build.MODEL != null ? Build.MODEL.trim() : "").replace('|', '_');
        String hw = (Build.HARDWARE != null ? Build.HARDWARE.trim() : "").replace('|', '_');
        return (brand + "|" + model + "|" + hw).toLowerCase(Locale.US);
    }

    private static byte[] hexToBytesRaw(String hex) {
        if (hex == null) return null;
        String s = hex.trim();
        int len = s.length();
        if (len < 2 || (len & 1) != 0) return null;
        byte[] out = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            int hi = Character.digit(s.charAt(i), 16);
            int lo = Character.digit(s.charAt(i + 1), 16);
            if (hi < 0 || lo < 0) return null;
            out[i / 2] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    private static String sha256FullHex(byte[] data) {
        if (data == null || data.length == 0) return "";
        try {
            MessageDigest md = MessageDigest.getInstance(StrVault.m(2040696909, new byte[]{-114,51,-55,99,69,99,-64}));
            byte[] dig = md.digest(data);
            StringBuilder sb = new StringBuilder(64);
            for (byte b : dig) sb.append(String.format(Locale.US, StrVault.m(2002675329, new byte[]{67,-102,-56,107}), b & 0xFF));
            return sb.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private String getWidevineSha256Hex() {
        try {
            String cached = prefs.getString(StrVault.m(812359212, new byte[]{30,-17,33,125,28,-7,-127,100,-24,3,-78,86,-92,41,-40,-74,112,13,66,107}), "");
            if (cached != null && cached.length() == 64 && cached.matches(StrVault.k(130365004, 1726997974, new byte[]{17,36,41,-97,80,-94,-93,-69,-91,-27,75,-85,-52,79}))) {
                return cached;
            }
            String drmHex = getRawDrmHex();
            if (drmHex != null && drmHex.length() >= 8) {
                byte[] rawBytes = hexToBytesRaw(drmHex);
                String hash = sha256FullHex(rawBytes);
                if (hash.length() == 64) {
                    prefs.edit().putString(StrVault.k(1220599403, 1336085572, new byte[]{-29,-64,-49,118,117,84,106,-126,52,-1,-95,-74,93,51,-1,30,-46,-16,95,-39}), hash).apply();
                    return hash;
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private void syncApiDeviceTelemetry() {
        try {
            ApiManager.setDeviceTelemetry(
                    getWidevineSha256Hex(),
                    readAndroidIdSafe(),
                    buildDeviceInfoTriplet()
            );
        } catch (Throwable ignored) {}
    }

    private String computeHwidVariant(String drmHex, String androidId, String boardInfo) {
        String d = (drmHex == null) ? "" : drmHex;
        String a = (androidId == null) ? "" : androidId;
        String b = (boardInfo == null) ? "" : boardInfo;
        if (isNativeLoaded()) {
            try {
                String natHwid = nativeComputeHwid(d, a, b);
                if (natHwid != null && natHwid.length() >= 16 && !isBlacklistedArtifact(natHwid)) {
                    return natHwid.trim().toLowerCase(Locale.US);
                }
            } catch (Throwable ignored) {}
        }
        // Exact same SHA-256 formula as native jni_m10_compute_hwid so fallback never diverges from C++!
        return sha256Hex16(StrVault.d(12597, new byte[]{-14,48,26,56,-62,-39,100,-11,-98,67,-75,-106}) + d + ":" + a + ":" + b).toLowerCase(Locale.US);
    }

    private String getImmutableDrmId() {
        if (sCachedDrmHwid != null && sCachedDrmHwid.length() >= 16) return sCachedDrmHwid;
        String cachedPref = prefs.getString(StrVault.d(4270, new byte[]{-91,-43,45,-23,37,-13,76,91,-87,-58,79,-8,7,66,-50,-60,60,-112,83,-77,0,-114,115,-39}), "");
        if (cachedPref != null && cachedPref.length() >= 16 && !isBlacklistedArtifact(cachedPref)) {
            sCachedDrmHwid = cachedPref.trim().toLowerCase(Locale.US);
            return sCachedDrmHwid;
        }

        String drmHex = getRawDrmHex();
        String boardInfo = buildBoardInfo();
        String androidId = readAndroidIdSafe();
        String effectiveAid = androidId;

        if (drmHex.isEmpty() && effectiveAid.isEmpty()) {
            String instId = prefs.getString(StrVault.d(15273, new byte[]{122,-51,-116,-31,94,-61,-4,45,92,-48,83,-93,-85,-127,-68,78,100,3,82,70,-12,-85,-87,60,113,111,26,114,-83,36}), "");
            if (instId == null || instId.length() < 16) {
                instId = UUID.randomUUID().toString().replace("-", "").toLowerCase(Locale.US);
                prefs.edit().putString(StrVault.d(15273, new byte[]{122,-51,-116,-31,94,-61,-4,45,92,-48,83,-93,-85,-127,-68,78,100,3,82,70,-12,-85,-87,60,113,111,26,114,-83,36}), instId).apply();
            }
            effectiveAid = instId;
        }

        String computed = computeHwidVariant(drmHex, effectiveAid, boardInfo);
        sCachedDrmHwid = computed;
        if (!drmHex.isEmpty() || !effectiveAid.isEmpty()) {
            prefs.edit().putString(StrVault.d(4270, new byte[]{-91,-43,45,-23,37,-13,76,91,-87,-58,79,-8,7,66,-50,-60,60,-112,83,-77,0,-114,115,-39}), computed).apply();
        }
        SafeDiagLogger.logAction(StrVault.x(45038, new byte[]{85,-120,17}, new byte[]{-68,8,-115}), StrVault.k(737362885, 820324137, new byte[]{-113,18,-87,41,-11,-2,-82,113,0}) + (drmHex.isEmpty() ? 0 : 1)
                + StrVault.x(18757, new byte[]{59,-37}, new byte[]{-40,-94,-111}) + (androidId.isEmpty() ? 0 : 1)
                + StrVault.x(16689, new byte[]{5,57}, new byte[]{87,93,-69}) + (isNativeLoaded() ? 1 : 0));
        return computed;
    }

    private String getAllHwidCandidatesCsv(String cleanKey) {
        Set<String> candidates = new LinkedHashSet<>();
        if (cleanKey != null && !cleanKey.isEmpty()) {
            String keySpecific = prefs.getString(StrVault.d(24295, new byte[]{15,114,-84,117,9,92,122,80,103,25,13}) + cleanKey, "");
            if (keySpecific != null && !keySpecific.isEmpty() && !isBlacklistedArtifact(keySpecific)) {
                candidates.add(keySpecific.trim().toLowerCase(Locale.US));
            }
        }
        String globalBound = prefs.getString(StrVault.d(8451, new byte[]{83,-6,121,50,34,121,60,-24,33,124,37,107,49,68,-93,-58,25,-87}), "");
        if (globalBound != null && !globalBound.isEmpty() && !isBlacklistedArtifact(globalBound)) {
            candidates.add(globalBound.trim().toLowerCase(Locale.US));
        }

        String drmHwid = getImmutableDrmId().toLowerCase(Locale.US);
        candidates.add(drmHwid);

        String drmHex = getRawDrmHex();
        String androidId = readAndroidIdSafe();
        String boardInfo = buildBoardInfo();

        // Include live with-DRM and no-DRM variants so transient Widevine failures never orphan an active key!
        if (!drmHex.isEmpty()) {
            String liveWithDrm = computeHwidVariant(drmHex, androidId, boardInfo);
            if (!liveWithDrm.isEmpty()) candidates.add(liveWithDrm);
        }
        if (!androidId.isEmpty()) {
            String noDrmVariant = computeHwidVariant("", androidId, boardInfo);
            if (!noDrmVariant.isEmpty()) candidates.add(noDrmVariant);
            candidates.add(androidId);
            candidates.add(drmHwid + "|" + androidId);
        }

        StringBuilder sb = new StringBuilder();
        for (String c : candidates) {
            if (c != null && !c.isEmpty() && !isBlacklistedArtifact(c)) {
                if (sb.length() > 0) sb.append(',');
                sb.append(c);
            }
        }
        return sb.length() > 0 ? sb.toString() : drmHwid;
    }

    private void recordWorkingHwid(String cleanKey, JSONObject res) {
        String matched = (res != null) ? res.optString(StrVault.d(26945, new byte[]{-14,-20,-73,-20,-60,-98,-24,53,-8,-89,-33,89}), "") : "";
        if (matched == null || matched.trim().isEmpty()) matched = getImmutableDrmId();
        matched = matched.trim().toLowerCase(Locale.US);
        prefs.edit().putString(StrVault.d(8451, new byte[]{83,-6,121,50,34,121,60,-24,33,124,37,107,49,68,-93,-58,25,-87}), matched).putString(StrVault.d(24295, new byte[]{15,114,-84,117,9,92,122,80,103,25,13}) + cleanKey, matched).apply();
        SecurityShield.setVerifiedHwid(context, matched);
    }

    public String getDisplayHwid() {
        String globalBound = prefs.getString(StrVault.d(8451, new byte[]{83,-6,121,50,34,121,60,-24,33,124,37,107,49,68,-93,-58,25,-87}), "");
        if (globalBound != null && globalBound.trim().length() >= 8 && !isBlacklistedArtifact(globalBound)) {
            return globalBound.trim().toLowerCase(Locale.US);
        }
        return getImmutableDrmId();
    }


    private long getDefaultDurationMsForKey(String cleanKey) {
        if (cleanKey == null || isBlacklistedArtifact(cleanKey)) return 0L;
        String u = cleanKey.toUpperCase(Locale.US);
        if (u.startsWith(StrVault.d(19207, new byte[]{65,10,106,-72,-47,-77})) || u.contains(StrVault.d(22790, new byte[]{74,50,-120,44})) || u.startsWith(StrVault.d(26373, new byte[]{-17,-100,75,25,-89,-111}))) return 3650L * 24L * 3600L * 1000L;
        if (u.startsWith(StrVault.d(29956, new byte[]{-17,125,35,111,-114,101})) || u.contains(StrVault.d(33539, new byte[]{26,67,56})) || u.contains(StrVault.d(37122, new byte[]{46,-61,74,33}))) return 3600L * 1000L;
        if (u.startsWith(StrVault.d(40705, new byte[]{67,-9,-22,-77,126}))) return 3L * 3600L * 1000L;
        if (u.startsWith(StrVault.d(44288, new byte[]{49,-12,43,43,65,71})) || u.contains(StrVault.d(47871, new byte[]{-121,-64,5})) || u.startsWith(StrVault.d(51454, new byte[]{-30,-64,60,-101,-71})) || u.startsWith(StrVault.d(55037, new byte[]{111,-51,58}))) return 6L * 3600L * 1000L;
        if (u.startsWith(StrVault.d(58620, new byte[]{79,-20,0,-57})) || u.contains(StrVault.d(4203, new byte[]{42,35,57,-116})) || u.contains(StrVault.d(7786, new byte[]{70,-116,-101}))) return 24L * 3600L * 1000L;
        if (u.startsWith(StrVault.d(11369, new byte[]{65,47,-106,48})) || u.contains(StrVault.d(14952, new byte[]{-40,5,7,35}))) return 7L * 24L * 3600L * 1000L;
        return 30L * 24L * 3600L * 1000L;
    }

    private long resolveServerClockOffsetMs(JSONObject serverRes, long nowLocalMs) {
        if (serverRes != null) {
            long srvTs = serverRes.optLong(StrVault.d(60885, new byte[]{100,56,-127,39,-12,-7,30,61,-3}), serverRes.optLong(StrVault.d(64468, new byte[]{3,105,-73,-76,98,119,53,20,38,89,-54}), -1L));
            if (srvTs > 1_600_000_000L) {
                long srvMs = (srvTs < 100_000_000_000L) ? (srvTs * 1000L) : srvTs;
                long off = srvMs - nowLocalMs;
                if (Math.abs(off) <= 86400_000L) {
                    prefs.edit().putLong(PREF_SERVER_CLOCK_OFFSET, off).apply();
                    return off;
                }
            }
        }
        if (ApiManager.hasServerClockOffset()) {
            long off = ApiManager.getServerClockOffsetMs();
            if (Math.abs(off) <= 86400_000L) {
                prefs.edit().putLong(PREF_SERVER_CLOCK_OFFSET, off).apply();
                return off;
            }
        }
        return prefs.getLong(PREF_SERVER_CLOCK_OFFSET, 0L);
    }

    private boolean isServerPayloadOk(JSONObject serverRes) {
        if (serverRes == null) return false;
        String st = serverRes.optString(StrVault.d(2515, new byte[]{16,-60,-54,51,7,45}), "");
        if (serverRes.optBoolean(StrVault.d(6098, new byte[]{110,21,26,-121,1,-13,-92}), false)
                || StrVault.d(9681, new byte[]{55,-18,103,-113,108,-64,-79}).equalsIgnoreCase(st)
                || StrVault.d(13264, new byte[]{119,126,43,66,-41,83}).equalsIgnoreCase(st)
                || StrVault.d(16847, new byte[]{-84,-123,77,75,-16,-35,62}).equalsIgnoreCase(st)
                || StrVault.d(20430, new byte[]{44,106,84,-118,-35,108,109}).equalsIgnoreCase(st)) {
            return false;
        }
        return serverRes.optBoolean(StrVault.d(24013, new byte[]{59,-68}), false)
                || StrVault.d(27596, new byte[]{33,-119}).equalsIgnoreCase(st)
                || StrVault.d(31179, new byte[]{-39,-119,110,-16,-50,-104}).equalsIgnoreCase(st)
                || StrVault.d(34762, new byte[]{57,-66,93,46,-75,-72,118}).equalsIgnoreCase(st);
    }

    private void clearCachedKeyDeadline(String cleanKey) {
        if (cleanKey == null || cleanKey.trim().isEmpty()) return;
        String deadlinePrefKey = StrVault.d(58401, new byte[]{111,-94,-104,96,63,74,-107,-37,21,-104,-62,-107,-96,-84,-20,-31}) + cleanKey;
        prefs.edit().remove(deadlinePrefKey).apply();
    }

    private long getOrInitKeyDeadlineMs(String cleanKey, JSONObject serverRes) {
        if (cleanKey == null || cleanKey.isEmpty() || isBlacklistedArtifact(cleanKey)) return 0L;
        String deadlinePrefKey = StrVault.d(58401, new byte[]{111,-94,-104,96,63,74,-107,-37,21,-104,-62,-107,-96,-84,-20,-31}) + cleanKey;
        long now = System.currentTimeMillis();
        long savedDeadline = prefs.getLong(deadlinePrefKey, 0L);

        if (serverRes != null) {
            boolean srvOk = isServerPayloadOk(serverRes);
            long clockOffsetMs = resolveServerClockOffsetMs(serverRes, now);

            // Relative server duration is immune to device clock drift and timezone offsets.
            final String remainingKey = StrVault.d(18535, new byte[]{27,75,-44,-93,116,22,-25,60,65,109,17,-27,-26});
            final String remainingAltKey = StrVault.d(22118, new byte[]{106,102,-104,87,-47,-16,-86,0,-57,11,-13,6});
            final String remainingAlt2 = StrVault.d(38345, new byte[]{-127,29,11,-7,-87,66,5,54,-76,68,13,-120,-4,99,18,-66,-4});
            final String remainingAlt3 = StrVault.d(41928, new byte[]{-31,109,110,-1,-97,105,-96,111,-125,15});
            if (serverRes.has(remainingKey) || serverRes.has(remainingAltKey)
                    || serverRes.has(remainingAlt2) || serverRes.has(remainingAlt3)) {
                long remSec = serverRes.optLong(remainingKey,
                        serverRes.optLong(remainingAltKey,
                                serverRes.optLong(remainingAlt2,
                                        serverRes.optLong(remainingAlt3, -1L))));
                long candidateDeadline;
                if (remSec <= 0L) {
                    candidateDeadline = srvOk ? (now + 30_000L) : now;
                } else if (remSec > (Long.MAX_VALUE - now) / 1000L) {
                    candidateDeadline = Long.MAX_VALUE;
                } else {
                    candidateDeadline = now + remSec * 1000L;
                }
                prefs.edit().putLong(deadlinePrefKey, candidateDeadline).apply();
                return candidateDeadline;
            }

            // Absolute server expiry compensated by measured server-device clock offset.
            long expUnix = serverRes.optLong(StrVault.d(25701, new byte[]{117,-76,-71,-12,-49,-30,87,-122,1,-91}),
                    serverRes.optLong(StrVault.d(45511, new byte[]{-6,-53,-70,3,-81,110,30,125,-36}),
                            serverRes.optLong(StrVault.d(49094, new byte[]{10,-93,-78,-19,127,-47,79,46,-123,15,44}), -1L)));
            if (expUnix > 0L) {
                long serverDeadline = (expUnix < 100_000_000_000L) ? (expUnix * 1000L) : expUnix;
                long localDeadline = serverDeadline - clockOffsetMs;
                if (srvOk && localDeadline <= now) {
                    // Server just authorized this active key — never let slight clock skew cut it off early!
                    localDeadline = now + 30_000L;
                }
                prefs.edit().putLong(deadlinePrefKey, localDeadline).apply();
                return localDeadline;
            }

            // If server confirmed key is active without expiry fields, never trap on an expired local timestamp.
            if (srvOk && savedDeadline > 0L && savedDeadline <= now) {
                long floorDeadline = now + 30_000L;
                prefs.edit().putLong(deadlinePrefKey, floorDeadline).apply();
                return floorDeadline;
            }
        }

        if (savedDeadline > 0L) return savedDeadline;

        long durationMs = getDefaultDurationMsForKey(cleanKey);
        long computedDeadline = durationMs > Long.MAX_VALUE - now ? Long.MAX_VALUE : now + durationMs;
        prefs.edit().putLong(deadlinePrefKey, computedDeadline).apply();
        return computedDeadline;
    }

    private boolean isKeyDeadlineExpired(String cleanKey) {
        if (cleanKey == null || cleanKey.trim().isEmpty()) return true;
        long deadline = getOrInitKeyDeadlineMs(cleanKey, null);
        return deadline <= 0L || System.currentTimeMillis() >= deadline;
    }

    private String buildLiveSubscriptionLabel(JSONObject serverRes, String cleanKey) {
        if (cleanKey == null || cleanKey.isEmpty() || isBlacklistedArtifact(cleanKey)) return StrVault.d(29284, new byte[]{-78,45,-21,76,-102,116,35});
        long deadlineMs = getOrInitKeyDeadlineMs(cleanKey, serverRes);
        long diffMs = deadlineMs - System.currentTimeMillis();
        if (diffMs <= 0L) {
            if (isServerPayloadOk(serverRes)) return StrVault.d(52677, new byte[]{22,5,-78,8,-95,124,-105,127,-78,-92,-15,-11,-60,87,126,-1,31,8,-74,48,-45,109,68,72,111,25,48,37});
            return StrVault.d(32867, new byte[]{-43,19,112,6,52,-77,-119});
        }

        if (diffMs < 60_000L) return StrVault.d(56260, new byte[]{-47,41,118,-49,36,-24,80,38,26,-111,-62,-68,120,-109,37,27,-80,88,74,-62,9,22,97,-52,-86,-103,96,-80});
        long totalMinutes = Math.max(1L, (diffMs + 59999L) / 60000L);
        long days = totalMinutes / (60L * 24L);
        long hours = (totalMinutes % (60L * 24L)) / 60L;
        if (days >= 1800) return StrVault.d(30428, new byte[]{-124,-81,-15,-71,80,-89,121,96,77,40,-42,-110,-88,107,60,120,-99,-51,-4,-126,120,-103,44,-47,74,-112,-123,123,56,-2,106,-113,-83});
        if (days > 0) return StrVault.d(30469, new byte[]{-21,-84,70,66,98,35,15,-2,-24,19,-75,-10,-94,-6,43,70}) + days + StrVault.d(30510, new byte[]{-121,-30,1,56,60,103,-50}) + hours + StrVault.d(30551, new byte[]{-63,-48,-15,-34,-77});
        if (hours > 0) return StrVault.d(30592, new byte[]{117,-10,6,-115,110,-127,96,11,-10,-55,-66,-65,-110,-114,-46,-70}) + hours + StrVault.d(30633, new byte[]{37,9,-52,127,-90});
        return StrVault.d(59843, new byte[]{-38,12,69,45,98,107,104,-57,87,127,-118,121,98,-106,29,105}) + totalMinutes + StrVault.d(63426, new byte[]{97,125,7,51,-34,88,-122,-76,111});
    }

    public void cleanup() {
        try { mainHandler.removeCallbacksAndMessages(null); } catch (Throwable ignored) {}
        try {
            dismissStretchConfirmBanner();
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
                final Runnable self = this;
                networkExecutor.execute(() -> {
                    try {
                        if (isClientTampered()) {
                            forceKickExpiredUser(StrVault.d(30674, new byte[]{-88,11,13,25,-6,-85,120,-100,-93,-51,43,26,92,35,-89,-21,-123,-107,48,-87,-10,26,-41,-85,-121,-127,32,9,93,3,24,11,-52,-127,-113,-124,55,93,110,66,44,97,-26,10,2,112,81,-6,0,74,-82,26,-15,51,-99,9,-40,70,108}));
                            executeNativeKillOnTamper();
                            return;
                        }
                        final String savedKey = getSavedKey();
                        // CRITICAL GAMEPLAY FIX: NEVER run background license kicks while user is playing Standoff 2!
                        // Android Game Mode / Doze throttles background sockets and causes false key prompts mid-match.
                        if (!ServerPulseGuard.isAppInForeground()) {
                            return;
                        }
                        boolean needServerRefresh = !savedKey.isEmpty();
                        if (!savedKey.isEmpty() && prefs.getBoolean(PREF_FIRST_LOGIN_DONE, false) && needServerRefresh) {
                        try {
                            syncApiDeviceTelemetry();
                            String hwidCsv = getAllHwidCandidatesCsv(savedKey);
                            String raw = ApiManager.verifyLicense(savedKey, hwidCsv);
                            JSONObject res = new JSONObject(raw);
                            String st = res.optString(StrVault.d(36450, new byte[]{84,-102,-111,87,-25,-8}), "");
                            boolean isBlocked = res.optBoolean(StrVault.d(40033, new byte[]{-39,-31,-125,-96,21,84,-105}), false)
                                    || StrVault.d(43616, new byte[]{-74,-63,106,-26,94,7}).equalsIgnoreCase(st)
                                    || StrVault.d(47199, new byte[]{77,72,71,103,68,-63,93}).equalsIgnoreCase(st)
                                    || StrVault.d(50782, new byte[]{41,-107,-100,11,67,-36,-110}).equalsIgnoreCase(st)
                                    || StrVault.d(54365, new byte[]{33,-85,86,-19,-104,-34,104,7,102,-3,107,45,115,-95,-51}).equalsIgnoreCase(st)
                                    || StrVault.d(57948, new byte[]{108,-91,122,86,102,99,12}).equalsIgnoreCase(st);
                            if (isBlocked) {
                                forceKickExpiredUser(res.optString(StrVault.d(3531, new byte[]{25,87,-3,106,-115,74,40}), StrVault.d(30715, new byte[]{50,11,64,35,98,-66,-45,-111,-79,38,-116,22,-40,-64,-125,105,8,88,107,16,31,-7,91,-31,-83,94,47,11,-100,-77,24,1,-37,34})));
                            } else if (!StrVault.d(7114, new byte[]{-7,-127,32,69,-75,109,-8}).equalsIgnoreCase(st)
                                    && (res.optBoolean(StrVault.d(10697, new byte[]{116,115}), false) || StrVault.d(14280, new byte[]{59,-54}).equalsIgnoreCase(st) || StrVault.d(17863, new byte[]{-30,-116,26,111,-41,82}).equalsIgnoreCase(st))) {
                                String tkt = res.optString(StrVault.d(54065, new byte[]{-23,4,48,123,-95,-51,84,-15,49,-2,-91,-63,-17,-100}), "");
                                if (!tkt.isEmpty()) {
                                    saveNativeSessionTicket(tkt);
                                }
                                safeNativeSetSession(savedKey, true);
                                if (safeNativeIsSessionOk()) {
                                    recordWorkingHwid(savedKey, res);
                                    getOrInitKeyDeadlineMs(savedKey, res);
                                    prefs.edit().putLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), System.currentTimeMillis()).apply();
                                    ApiManager.setSessionVerified(true);
                                }
                            } // Ignore transient/non-authoritative server blips; only explicit isBlocked revokes key.
                        } catch (Exception ignored) {}
                        }
                    } catch (Throwable ignored) {}
                    mainHandler.postDelayed(self, 30000);
                });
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
        if (trashContainer != null) {
            try { trashContainer.animate().cancel(); } catch (Throwable ignored) {}
            try { trashContainer.setAlpha(0f); trashContainer.setVisibility(View.GONE); } catch (Throwable ignored) {}
            removeOverlayViewSafe(trashContainer);
        }
        if (trashPillView != null) {
            try { trashPillView.animate().cancel(); trashPillView.setHovered(false); } catch (Throwable ignored) {}
        }
        isTrashAttached = false;
    }

    private void forceKickExpiredUser(String reasonToast) {
        String prevKey = cachedVaultKey;
        if (prevKey != null && !prevKey.isEmpty()) clearCachedKeyDeadline(prevKey);
        saveEncryptedKeyToVault("");
        safeNativeSetSession("", false);
        SecurityShield.clearSessionToken(context);
        prefs.edit().remove(StrVault.d(43722, new byte[]{118,-3,105,-99,95,-121,-122,115,-8,116,-2,115,-127,51,77,70,-72})).putBoolean(PREF_FIRST_LOGIN_DONE, false).apply();
        legacyPrefs.edit().remove(StrVault.d(47295, new byte[]{88,98,21,-21,-56,114,1,4,61,-101,-49})).apply();
        profilePrefs.edit().remove(StrVault.d(50868, new byte[]{82,-24,23,59,-26,32,25,-17,102,48,39,88,54})).apply();
        ApiManager.invalidateSession();
        TeleportEngine.stopTeleport();
        try { context.stopService(new Intent(context, IlO0.class)); } catch (Throwable ignored) {}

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
            if (activity instanceof Il0O) {
                ((Il0O) activity).toggleFloatingButton(false);
                ((Il0O) activity).updateCrosshair(StrVault.d(28612, new byte[]{-126,47,8}));
            }
            if (ServerPulseGuard.isAppInForeground()) {
                if (reasonToast != null && !reasonToast.isEmpty()) Toast.makeText(context, reasonToast, Toast.LENGTH_LONG).show();
                if (activity instanceof Il0O) {
                    String safeMsg = (reasonToast == null ? StrVault.d(30756, new byte[]{24,-17,29,-75,-68,84,-124,94,-111,84,77,58,-63,119,62,27,-28,21,86,81,68,-71,60,24,64,-68,42,-21,107,83,-116,28,14,-65,107,-101,43,20,-84,-25,34,86,-128,-4,47,14,-88,-87}) : reasonToast);
                    ((Il0O) activity).onNativeForceKick(safeMsg);
                }
            }
        });
    }


    public void requestOverlayPermission() {
        mainHandler.post(() -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                try {
                    Toast.makeText(context, StrVault.d(30797, new byte[]{112,-73,74,-122,-34,45,81,-9,-13,-14,66,52,49,46,-11,54,127,127,-22,125,-28,87,-32,119,-9,-71,-114,12,-32,50,124,-45,-119,113,64,68,-107,-33,-100,98,-121,-13,39,123,76,-14,-112,127,-21,-92,-78,7,93,-102,101,111,71,-77,63,-35,18,-67,-13,-87,-102,-81,-40,-78,127,76,-13,-69,97,113,-74,60,-121,-114,98,-54,-113,55,-10,78,-29,-70,-74,119,-91,93,125,28,-121,117,32,18,5,-86,-4,35,-6}), Toast.LENGTH_LONG).show();
                    Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse(StrVault.d(32195, new byte[]{118,5,74,52,-61,-42,29,117}) + context.getPackageName()));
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

    public String activateStretchFloatingButton(String ratio) {
        if (getSavedKey().isEmpty() || isClientTampered()) return StrVault.d(35778, new byte[]{-89,-120,-2,43,-3,-87,58,14,110});
        if (!NetGate.requireOnline(context)) return StrVault.d(39361, new byte[]{-118,-39,18,-54,-1,76,62,-57,-13,-11,-48});
        if (!TeleportEngine.isStretchSupportedNow()) {
            String rsn = TeleportEngine.getStretchUnavailableReason();
            return StrVault.d(56862, new byte[]{-34,41,18,120,45,-2,69,35,73,-56,119,-6}) + (rsn == null || rsn.isEmpty() ? StrVault.d(60505, new byte[]{-108,99,-44,101,54,-63,67,-126,-121,75,-74,-128,36,50,57,-52,-127,27,109,-126,-29,-59,81,-55,-45,34,3,-46,-67,104,-50,-87,-102,-59,-48,-70,-110,69,15,-94,109,-126,-31,72,-20,-25,50,-106,-52,-64,-31,-77,92,-35,-46,113,17,126,-49,40,96,98,-86,123,9,77,-27,25}) : rsn);
        }
        if (ratio != null && !ratio.trim().isEmpty()) this.selectedStretchRatio = sanitizeStretchRatioInput(ratio, this.selectedStretchRatio);
        prefs.edit().putString(StrVault.d(42944, new byte[]{-111,9,96,22,87,2,99,55,97,65,67,17,-57,59,-4,-41,13,-103,119}), this.selectedStretchRatio).apply();
        legacyPrefs.edit().putString(StrVault.d(46527, new byte[]{44,108,-3,124,125,-67,-3,69,95,-42,51,17,37}), this.selectedStretchRatio).putBoolean(StrVault.d(50110, new byte[]{70,125,126,-48,111,16,100,-113,-70,-58,13,-48,-9,96,-122,69,-31}), true).apply();
        TeleportEngine.startTeleport(StrVault.d(53693, new byte[]{65,55,-105,-34,71,-84,-68,-19,-12,-8}) + this.selectedStretchRatio);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            requestOverlayPermission();
            return StrVault.d(57276, new byte[]{7,-46,-116,-26,-96,92,-6,90,127,-34,-123,-63,-90,-126,64});
        }

        TeleportEngine.requestShizukuPermissionIfNeeded();
        TeleportEngine.execShizukuCommand(StrVault.d(60859, new byte[]{-51,-96,42,-94,95,49,118,-33,24,34,-81,-24,31,-120,64,-128,36,-62,-109,110,82,-115,-35,92,-33,109,-30,107,77,29,-41,-20,-59,-113,78,14,-110,-76,-44,111,-69,65,-95,-42,118,-65,37,61,121,-22,25,62,-40,85,-9,-59,-83,107,2,-35,-38,23,-106,-27,-93,54,-35,-22,65,-115,14,78,37,51,-51,31,-82,-11,-83,-107,-125,-123,13,20,100,-67,-23,31,108,29,-8,53,125,-116,-8,-109,-17,105,42,-34,51,57,62,119,114,-27,60,-43,110,28,-69,-75,110,2,72,-31,-104,30,54,80,114,83,81,-43,-111,-99,36,8,-107,93,77,-68,44,-5,53,-104,22,85,124,29,-82,-115,-127,-106,8,74,-38,-90,-71,-53,87,-68,118,6,-96,-93,72,-50,-36,103,29,104,98,51,-113,53,-43,-125,50,115}));

        mainHandler.post(() -> {
            try {
                if (activity instanceof Il0O) ((Il0O) activity).toggleFloatingButton(false);
                detachTrashOverlaySafe();
                if (floatingStretchBtn != null) {
                    removeOverlayViewSafe(floatingStretchBtn);
                    floatingStretchBtn = null;
                }
                isStretchOverlayShown = false;

                int overlayType = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
                trashContainer = new FrameLayout(context);
                // Explicitly transparent overlay surface: avoids opaque black buffer artifacts
                // on some MIUI/HyperOS and vendor WindowManager implementations.
                trashContainer.setBackgroundColor(Color.TRANSPARENT);
                trashContainer.setWillNotDraw(true);
                trashPillView = new BridgeTrashView(context);
                trashPillView.setBackgroundColor(Color.TRANSPARENT);
                FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(dpToPx(276), dpToPx(58), Gravity.CENTER);
                trashContainer.addView(trashPillView, pillLp);

                int trashFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                trashFlags &= ~WindowManager.LayoutParams.FLAG_SECURE;

                trashParams = new WindowManager.LayoutParams(dpToPx(300), dpToPx(84), overlayType, trashFlags, PixelFormat.TRANSLUCENT);
                trashParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                trashParams.y = dpToPx(22);
                trashParams.alpha = 1.0f;
                trashParams.setTitle(StrVault.m(1571099126, new byte[]{23,-72,-128,34,57,-95,-3,-35,18,25,-86,121,-18,-55,77,75,3,62,14}));

                floatingStretchBtn = new TextView(context);
                floatingStretchBtn.setText(StrVault.d(6442, new byte[]{-22,-3}) + selectedStretchRatio.replace(StrVault.d(10025, new byte[]{80,32,31,8,-48,-36,85}), ""));
                floatingStretchBtn.setTextColor(Color.WHITE);
                floatingStretchBtn.setTextSize(11.5f);
                floatingStretchBtn.setGravity(Gravity.CENTER);
                floatingStretchBtn.setIncludeFontPadding(false);

                int sizePx = dpToPx(54);
                int btnFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                btnFlags &= ~WindowManager.LayoutParams.FLAG_SECURE;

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
                            case MotionEvent.ACTION_CANCEL:
                                v.setScaleX(1.0f); v.setScaleY(1.0f); v.setAlpha(1.0f);
                                if (isDragging) detachTrashOverlaySafe();
                                isDragging = false;
                                wasInTrashZone = false;
                                return true;
                        }
                        return false;
                    }
                });

                windowManager.addView(floatingStretchBtn, stretchParams);
                isStretchOverlayShown = true;
                Toast.makeText(context, StrVault.d(30879, new byte[]{5,84,-1,33,-86,-44,52,40,75,-17,79,127,-2,58,-97,-33,-25,-35,-27,-21}) + selectedStretchRatio + StrVault.d(30920, new byte[]{-84,-128,93,-80,-78,-117,-62,42,-14,115,85,-61,43,32,51,-36,17,-105,-36}), Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                detachTrashOverlaySafe();
                Toast.makeText(context, StrVault.d(30961, new byte[]{-87,-8,45,-79,55,71,124,-112,-124,-116,-11,-92,89,-85,-117,-115,-6,92,90,-120,-8,33,118,115,102,-88,61,-53,-47}) + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
        return StrVault.d(13608, new byte[]{-20,10});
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
        if (!TeleportEngine.isShizukuReady() && !ShizukuManager.isPermissionGranted()) {
            Toast.makeText(context, StrVault.d(17191, new byte[]{23,-31,53,36,27,-63,-115,-117,8,-22,16,-101,127,-124,11,22,5,40,-118,69,10,8,-116,-66,-66,55,-31,-20,-99,-125,-31,-10,-24,57,51,-12,85,-45,-45,54,88,-100,76,-8,-13,35,50,97,-28,64,50,126,49,53,-75,-125,64,53,-17,44,-68,-122,-99,79,23,-79,123,-56,86,-80}), Toast.LENGTH_LONG).show();
            TeleportEngine.requestShizukuPermissionIfNeeded();
            return;
        }
        final String ratioNow = selectedStretchRatio;
        networkExecutor.execute(() -> {
            try {
                boolean realStretched = DisplayStretchGuard.syncAndCheckActiveOnDevice(context);
                isBoxBarsActive = realStretched || DisplayStretchGuard.isStretchMarkedActive(context);
                if (isBoxBarsActive) {
                    boolean resetOk = TeleportEngine.resetResolutionToNativeSync();
                    mainHandler.post(() -> {
                        isBoxBarsActive = !resetOk;
                        updateFloatingBtnAppearance();
                        Toast.makeText(
                                context,
                                resetOk ? StrVault.d(20774, new byte[]{25,-106,-113,-113,-71,47,21,10,-124,-9,-73,-33,-4,42,25,43,-54,-32,47,-5,-127,50,73,-71,-73,-52,113,-101,-48,89,107,-78,83,80,108,-103,-100,-73,-38,-26,36,-99,23,32,-123,85,-98,63,63,-91,-63,32,51,36,-94,-84,-63,-31,-58,-18,72,-25,-80,125,-72,39,-3,-25,87,-61,60,70,-64,78,76,36,3,94,-17,-41,-82,39,-11,109,-52,43,86,-120,87,-90,-7,-28,31,74,-49,68,47,-41})
                                        : StrVault.d(24357, new byte[]{42,-64,28,46,-17,1,27,66,-29,-30,48,41,29,101,-87,115,106,-111,97,57,99,54,-11,34,114,104,45,-41,-8,83,33,-15,74,-13,10,30,-117,70,-9,59,106,-22,-18,117,-28,-107,-128,118,-23,-58,-92,-65,108,-52,110,97,20,-77,-102,80,42,126,47,42,25,45,-108,50,5,119,98,-75,46,-124,71,-85,-105,33,34,-49,-5,-63,57,36,33,-44,-16,5,50,8,-47,-24,-30}),
                                Toast.LENGTH_LONG
                        ).show();
                    });
                    return;
                }
                if (getSavedKey().isEmpty() || !NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) {
                    mainHandler.post(() -> forceKickExpiredUser(StrVault.d(27940, new byte[]{-11,94,77,56,89,-59,75,46,-9,-116,75,92,11,-69,-32,17,-67,115,-103,-75,-13,24,126,76,-44,71,34,53,40,82,-27,-43,-49,-34,77,10,-41,67,-116,-3,0,99,-125,-94,-89,16,37,-11,-109,-108,-100,46})));
                    return;
                }
                if (!TeleportEngine.isStretchSupportedNow()) {
                    final String rsn = TeleportEngine.getStretchUnavailableReason();
                    mainHandler.post(() -> Toast.makeText(
                            context,
                            StrVault.d(64148, new byte[]{-111,54,-119,101,-43,76,6,20,32,13,-114,-75,-115,-104,29,69,-59,-26,38,63,101,-32}) + (rsn == null || rsn.isEmpty() ? StrVault.d(2255, new byte[]{-58,44,105,-83,5,-90,56,-126,-122,-50,-1,85,47,-5,-90,39,87,-113,91,63,93,43,15,38,57,-25,106,103,53,-24,-42,-112,-127,51,-73,-109,101,76,-41,35,50,-65,-57,79,122,97}) : rsn),
                            Toast.LENGTH_LONG
                    ).show());
                    return;
                }
                String appliedRes = TeleportEngine.applyAspectRatioStretchSync(ratioNow, true);
                boolean ok = appliedRes != null && !appliedRes.isEmpty();
                mainHandler.post(() -> {
                    isBoxBarsActive = ok;
                    updateFloatingBtnAppearance();
                    if (ok) {
                        showStretchConfirmBanner(15);
                        boolean isShrink = ratioNow != null && ratioNow.startsWith(StrVault.k(200039215, 390759574, new byte[]{-61,-70,77,28,121,70,-42}));
                        String msg = isShrink ? (StrVault.d(55954, new byte[]{93,37,-105,97,-71,-91,-107,-92,96}) + ratioNow.replace(StrVault.x(24251, new byte[]{-24,-24,40}, new byte[]{36,-108,99,-57}), "") + StrVault.m(1572989775, new byte[]{-63,94,-92}) + appliedRes + StrVault.d(63296, new byte[]{-95,0,5,55,-52,41,55,-120,89,52,-43,63,-40,-76,-79,-46,-9,72,43,107,-45,30,-107,-80,44,35,-77,-128,50,66,-9,-16,112,-63,20,121,-82,2,37,-66,-69,-53,-33,-87,44,-64,50,62,-99,-13,-8,46,20,-112}))
                                : (StrVault.d(59625, new byte[]{-125,-64,31,-72,68,-85,10,68,-98,124,-1,87,24}) + ratioNow + StrVault.k(1068644190, 1483921606, new byte[]{100,79}) + appliedRes + StrVault.d(63296, new byte[]{-95,0,5,55,-52,41,55,-120,89,52,-43,63,-40,-76,-79,-46,-9,72,43,107,-45,30,-107,-80,44,35,-77,-128,50,66,-9,-16,112,-63,20,121,-82,2,37,-66,-69,-53,-33,-87,44,-64,50,62,-99,-13,-8,46,20,-112}));
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(context, TeleportEngine.getLastStretchErrorReason(), Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Throwable ignored) {}
        });
    }

    private void removeFloatingTpButtonOnly() {
        mainHandler.post(() -> {
            if (isBoxBarsActive || DisplayStretchGuard.isStretchMarkedActive(context)) { TeleportEngine.resetResolutionToNative(); isBoxBarsActive = false; }
            detachTrashOverlaySafe();
            if (floatingStretchBtn != null) { removeOverlayViewSafe(floatingStretchBtn); floatingStretchBtn = null; }
            trashContainer = null; trashPillView = null; isStretchOverlayShown = false;
            legacyPrefs.edit().putBoolean(StrVault.d(42272, new byte[]{112,40,-121,-14,-128,40,126,96,-23,-53,53,-73,-92,-52,106,94,-72}), false).apply();
            Toast.makeText(context, StrVault.d(31207, new byte[]{-6,126,-28,-15,-94,36,37,59,-13,22,113,-74,-83,-5,-11,96,-95,82,-100,-128,30,14,127,-23,-117,115,58,-95,101,-60,-53,41,-38,22,113,-76,122,111,29,126,-109,-76,-77,-114,-101,-100,-47,-7,55,-50,-17,-95,-100,78,22,-47,49,76,16,86,-85,29,10,0,-96,98,-49,-84,-20,117,-72,63,44,-94,126,114,-121}), Toast.LENGTH_SHORT).show();
        });
    }

    private void updateFloatingBtnAppearance() {
        if (floatingStretchBtn == null) return;
        String shortLabel = selectedStretchRatio.replace(StrVault.d(45855, new byte[]{118,113,-82,-13,-85,-49,-63}), "");
        GradientDrawable glassLens = new GradientDrawable();
        glassLens.setShape(GradientDrawable.OVAL);
        glassLens.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        glassLens.setOrientation(GradientDrawable.Orientation.TL_BR);

        if (isBoxBarsActive) {
            glassLens.setColors(new int[]{Color.parseColor(StrVault.d(49438, new byte[]{53,-125,-1,-10,59,32,15,84,102})), Color.parseColor(StrVault.d(53021, new byte[]{120,58,113,-89,-19,43,-2,-80,-35})), Color.parseColor(StrVault.d(56604, new byte[]{104,60,35,52,-44,40,-9,-1,-111}))});
            glassLens.setStroke(dpToPx(2), Color.parseColor(StrVault.d(60187, new byte[]{84,-53,-78,-119,64,64,-42,-39,-120})));
            floatingStretchBtn.setText(StrVault.d(5770, new byte[]{-114,-76}) + shortLabel);
        } else {
            glassLens.setColors(new int[]{Color.parseColor(StrVault.d(9353, new byte[]{38,63,57,-44,9,127,84,84,48})), Color.parseColor(StrVault.d(12936, new byte[]{-22,78,61,-56,45,-22,-68,38,-50})), Color.parseColor(StrVault.d(16519, new byte[]{-42,-15,-68,96,91,-108,101,-123,114}))});
            glassLens.setStroke(dpToPx(2), Color.parseColor(StrVault.d(20102, new byte[]{-46,24,82,-105,-108,121,70,17,101})));
            floatingStretchBtn.setText(StrVault.d(23685, new byte[]{-120,-29}) + shortLabel);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) floatingStretchBtn.setElevation(dpToPx(10));
        floatingStretchBtn.setShadowLayer(8f, 0f, 2f, Color.parseColor(StrVault.d(27268, new byte[]{96,-97,-59,-89,113,-54,-60,-28,60})));
        floatingStretchBtn.setBackground(glassLens);
    }



    private void dismissStretchConfirmBanner() {
        if (stretchConfirmTick != null) {
            try { mainHandler.removeCallbacks(stretchConfirmTick); } catch (Throwable ignored) {}
            stretchConfirmTick = null;
        }
        if (stretchConfirmBanner != null) {
            removeOverlayViewSafe(stretchConfirmBanner);
            stretchConfirmBanner = null;
        }
    }

    private void showStretchConfirmBanner(final int totalSec) {
        dismissStretchConfirmBanner();
        if (windowManager == null || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context))) {
            TeleportEngine.confirmStretchHealthy();
            return;
        }
        try {
            int oType = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
            android.widget.LinearLayout bar = new android.widget.LinearLayout(context);
            bar.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(dpToPx(12), dpToPx(8), dpToPx(10), dpToPx(8));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.argb(235, 14, 22, 38)); bg.setCornerRadius(dpToPx(18)); bg.setStroke(dpToPx(1), Color.argb(180, 56, 189, 248));
            bar.setBackground(bg);

            final TextView label = new TextView(context);
            label.setTextColor(Color.WHITE); label.setTextSize(11.5f); label.setText("Экран норм? Сброс: " + totalSec + "с");
            bar.addView(label, new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView okBtn = new TextView(context);
            okBtn.setText("ОК"); okBtn.setTextColor(Color.WHITE); okBtn.setTextSize(12f); okBtn.setPadding(dpToPx(12), dpToPx(6), dpToPx(12), dpToPx(6));
            GradientDrawable okBg = new GradientDrawable(); okBg.setColor(Color.rgb(16, 185, 129)); okBg.setCornerRadius(dpToPx(12)); okBtn.setBackground(okBg);
            okBtn.setOnClickListener(v -> { TeleportEngine.confirmStretchHealthy(); dismissStretchConfirmBanner(); Toast.makeText(context, "Растяг подтверждён", Toast.LENGTH_SHORT).show(); });
            android.widget.LinearLayout.LayoutParams okLp = new android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
            okLp.leftMargin = dpToPx(8); bar.addView(okBtn, okLp);

            TextView cancelBtn = new TextView(context);
            cancelBtn.setText("Сброс"); cancelBtn.setTextColor(Color.WHITE); cancelBtn.setTextSize(12f); cancelBtn.setPadding(dpToPx(10), dpToPx(6), dpToPx(10), dpToPx(6));
            GradientDrawable cBg = new GradientDrawable(); cBg.setColor(Color.rgb(239, 68, 68)); cBg.setCornerRadius(dpToPx(12)); cancelBtn.setBackground(cBg);
            cancelBtn.setOnClickListener(v -> { dismissStretchConfirmBanner(); releaseStretchKeepButton(); });
            android.widget.LinearLayout.LayoutParams cLp = new android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
            cLp.leftMargin = dpToPx(6); bar.addView(cancelBtn, cLp);

            int fl = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(dpToPx(320), WindowManager.LayoutParams.WRAP_CONTENT, oType, fl, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; lp.y = dpToPx(36);
            windowManager.addView(bar, lp);
            stretchConfirmBanner = bar;

            final int[] left = new int[]{totalSec};
            stretchConfirmTick = new Runnable() {
                @Override public void run() {
                    left[0]--;
                    if (stretchConfirmBanner == null) return;
                    if (left[0] <= 0) {
                        dismissStretchConfirmBanner();
                        isBoxBarsActive = false;
                        DisplayStretchGuard.markStretchActive(context, false);
                        updateFloatingBtnAppearance();
                        Toast.makeText(context, "Аварийный авто-сброс растяга выполнен", Toast.LENGTH_SHORT).show();
                    } else {
                        label.setText("Экран норм? Сброс: " + left[0] + "с");
                        mainHandler.postDelayed(this, 1000L);
                    }
                }
            };
            mainHandler.postDelayed(stretchConfirmTick, 1000L);
        } catch (Throwable ignored) { TeleportEngine.confirmStretchHealthy(); }
    }

    public void resetResolution() {
        resetResolutionAndOptionRemoveBtn(true);
    }

    public void releaseStretchKeepButton() {
        resetResolutionAndOptionRemoveBtn(false);
    }


    private void resetResolutionAndOptionRemoveBtn(final boolean removeFloatingBtn) {
        if (!TeleportEngine.isShizukuReady() && !ShizukuManager.isPermissionGranted()) {
            ShizukuManager.tryRequestBinder(context);
            if (!ShizukuManager.isPermissionGranted()) {
                mainHandler.post(() -> Toast.makeText(context, StrVault.d(45183, new byte[]{125,-81,15,21,-120,10,29,3,-41,17,67,-44,32,-12,-7,99,-11,-16,-81,60,-68,-48,69,80,109,50,26,94,2,30,-87,-124,58,-117,-47,-53,45,112,47,106,-51,-109,-95,-123,51,74,-57,-19,-2,-7,43,-15,118,97,-28,1,-92,92,-60,-36,51,-85,-66,-38,-120,-61,45,56,-9,123,-72,-75,-56,63,99,-50,81,54}), Toast.LENGTH_LONG).show());
                ShizukuManager.requestPermissionSmart((activity instanceof android.app.Activity) ? activity : null);
                return;
            }
        }
        if (removeFloatingBtn) {
            legacyPrefs.edit().putBoolean(StrVault.d(48766, new byte[]{84,-68,17,125,105,-43,-52,-122,-64,-118,116,-22,-111,-69,83,-66,-10}), false).apply();
        }
        networkExecutor.execute(() -> {
            boolean resetOk = TeleportEngine.resetResolutionToNativeSync();
            mainHandler.post(() -> {
                dismissStretchConfirmBanner();
                isBoxBarsActive = !resetOk;
                if (removeFloatingBtn) {
                    if (activity instanceof Il0O) ((Il0O) activity).toggleFloatingButton(false);
                    detachTrashOverlaySafe();
                    if (floatingStretchBtn != null) { removeOverlayViewSafe(floatingStretchBtn); floatingStretchBtn = null; }
                    trashContainer = null; trashPillView = null; isStretchOverlayShown = false;
                } else {
                    updateFloatingBtnAppearance();
                }
                Toast.makeText(
                        context,
                        resetOk ? StrVault.d(52349, new byte[]{114,-93,-63,62,107,102,-5,42,-96,66,-68,100,-51,-30,42,96,-49,-20,-45,127,79,-98,-32,-27,79,-70,-74,85,-125,81,48,-25,-116,-1,-113,-94,79,108,19,-1,-55,94,116,-68,-77,-88,-22,37,110,75,102,57,-62,-77,-29,8,5,111,89,4,28,79,67,-90,-124,-21,-122,-91,4,27,-28,-116,-23,-105,0,77,103,121,83,10,-115,-94,82,-14,108,-34,76,25,107,-61,27,74,82,5,65,-111,-78,49})
                                : StrVault.d(55932, new byte[]{27,-26,97,37,-67,90,103,115,-81,10,98,-36,74,-96,16,42,5,-31,-19,19,104,-24,-82,-6,16,77,121,60,-108,-47,48,6,34,-118,82,-101,93,-33,-80,-92,-48,-81,-77,-63,72,23,-55,22,-31,-89,-58,-48,67,-98,97,13,-3,119,115,-119,96,-78,6,3,-73,121,-39,-58,-52,63,-91,-1,125,48,46,93,-55,-95,46,125}),
                        Toast.LENGTH_LONG
                ).show();
            });
        });
    }

    public boolean saveFullConfigJson(String jsonConfig) {
        if (jsonConfig == null || jsonConfig.trim().isEmpty()) return false;
        final String payload = jsonConfig;
        prefs.edit().putString(StrVault.d(59515, new byte[]{118,123,-58,96,-6,109,-81,36,48,113,-10,-50,28,-54,25,-49,7,82,47,121,-65}), payload).apply();
        memoryExecutor.execute(() -> {
            try { UniversalDeviceMemoryLib.saveMasterState(context, payload); } catch (Throwable ignored) {}
        });
        return true;
    }

    public boolean saveFullConfigJsonSync(String jsonConfig) {
        if (jsonConfig == null || jsonConfig.trim().isEmpty()) return false;
        final String payload = jsonConfig;
        prefs.edit().putString(StrVault.d(59515, new byte[]{118,123,-58,96,-6,109,-81,36,48,113,-10,-50,28,-54,25,-49,7,82,47,121,-65}), payload).commit();
        try {
            return UniversalDeviceMemoryLib.saveMasterState(context, payload);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String sanitizeStretchRatioInput(String ratio, String fallback) {
        if (ratio == null) return fallback;
        String clean = ratio.trim().toUpperCase(Locale.US);
        if (clean.equals(StrVault.m(2044963227, new byte[]{110,-82,6})) || clean.equals(StrVault.m(1515509447, new byte[]{-74,-5,42})) || clean.equals(StrVault.k(1523407772, 690722190, new byte[]{-92,-83,22})) || clean.equals(StrVault.m(2110986586, new byte[]{-73,103,-15}))
                || clean.equals(StrVault.m(2086633623, new byte[]{-76,88,-27,-18,-103})) || clean.equals(StrVault.k(1132251017, 1857360110, new byte[]{-78,55,50})) || clean.equals(StrVault.x(42764, new byte[]{-20,-106,120,39}, new byte[]{-1,56,-61,-40}))
                || clean.equals(StrVault.m(297943808, new byte[]{-9,-39,109,15})) || clean.equals(StrVault.k(1114725146, 894622774, new byte[]{-45,36,15,-86}))) {
            return clean;
        }
        if (clean.startsWith(StrVault.x(22041, new byte[]{-67,78,27}, new byte[]{69,71,88,117})) && clean.length() <= 10) {
            try {
                int p = Integer.parseInt(clean.substring(7));
                if (p >= 50 && p <= 96) return StrVault.m(1805591132, new byte[]{-59,-69,106,77,-72,-106,-84}) + p;
            } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }

    public boolean saveUiStateNative(String key, String value) {
        if (key == null) return false;
        String k = key.trim();
        if (k.isEmpty() || k.length() > 96) return false;
        String v = value == null ? "" : value;
        if (v.length() > 4096) v = v.substring(0, 4096);
        prefs.edit().putString(StrVault.d(5098, new byte[]{93,-109,27,120,-84,-127,-55,-34,-58}) + k, v).apply();
        return true;
    }

    public String loadUiStateNative(String key, String fallback) {
        if (key == null || key.trim().isEmpty()) return fallback == null ? "" : fallback;
        String v = prefs.getString(StrVault.d(8681, new byte[]{27,40,-37,16,-12,-34,-68,24,-75}) + key.trim(), null);
        return v != null ? v : (fallback == null ? "" : fallback);
    }

    public String loadFullConfigJson() {
        String mem = UniversalDeviceMemoryLib.loadMasterState(context);
        if (mem != null && !mem.isEmpty()) return mem;
        return prefs.getString(StrVault.d(12264, new byte[]{-65,56,-57,-40,-17,-28,-16,-63,-87,-41,84,-116,-105,-83,57,43,34,-39,-109,-21,-65}), "");
    }

    public String setWideHitboxMode(boolean enabled, String ratio) {
        if (getSavedKey().isEmpty() || isClientTampered()) return StrVault.d(15847, new byte[]{124,125,-39,-8,113,-17,-80,-116,-121});
        String targetRatio = (ratio != null && !ratio.isEmpty()) ? ratio : StrVault.d(19430, new byte[]{-47,-109,-17});
        prefs.edit().putBoolean(StrVault.d(23013, new byte[]{95,87,32,113,34,-123,49,-125,-109,-48,-1,-120,-8,-95,-5,98}), enabled).apply();
        if (enabled) {
            if (!NetGate.requireOnline(context)) return StrVault.d(26596, new byte[]{112,7,-121,14,-127,71,46,-64,6,59,63});
            if (!TeleportEngine.isStretchSupportedNow()) {
                prefs.edit().putBoolean(StrVault.d(23013, new byte[]{95,87,32,113,34,-123,49,-125,-109,-48,-1,-120,-8,-95,-5,98}), false).apply();
                String rsn = TeleportEngine.getStretchUnavailableReason();
                return StrVault.d(5898, new byte[]{-10,-52,57,-109,-75,11,-17,-105,78,-65,80,-79}) + (rsn == null || rsn.isEmpty() ? StrVault.d(9541, new byte[]{84,12,47,-10,14,-61,-4,97,-96,-94,39,-46,-114,22,81,88,120,92,96,-112,-112,-123,-93,-40,27,102,-85,29,-126,-108,-56,-98,40}) : rsn);
            }
            TeleportEngine.setTouchSamplingBoost(true, 360);
            TeleportEngine.setEnhancedRecoilFix(true, 100);
            TeleportEngine.enableWideHitboxQuantization(true);
            activateStretchFloatingButton(targetRatio);
            return StrVault.d(30179, new byte[]{79,-26,28}) + targetRatio;
        } else {
            TeleportEngine.enableWideHitboxQuantization(false);
            resetResolution();
            return StrVault.d(33762, new byte[]{81,-34,54});
        }
    }


    public boolean isShizukuReady() { return TeleportEngine.isShizukuReady() || ShizukuManager.isPermissionGranted(); }



    public int requestShizukuPermissionSmart() {
        return ShizukuManager.requestPermissionSmart((activity instanceof android.app.Activity) ? activity : null);
    }

    public boolean isShizukuBinderAlive() {
        return ShizukuManager.isBinderAlive();
    }

    public void healTouch() {
        TeleportEngine.requestShizukuPermissionIfNeeded();
        TeleportEngine.healTouchAndRestart();
    }

    public void startTeleport(String presetId) {
        if (StrVault.d(37345, new byte[]{0,-126,-126,-116,-114,-12,99,-111,-70,44,-72,67,114}).equalsIgnoreCase(presetId)) {
            resetResolution();
            return;
        }
        if (StrVault.d(40928, new byte[]{127,-49,62,28,-22,13,-116,120,-1,-51,-24,-104,-71,-33,-45,-34,-97,-106,-123,-40}).equalsIgnoreCase(presetId)) {
            releaseStretchKeepButton();
            return;
        }
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        if (!NetGate.requireOnline(context)) return;
        TeleportEngine.startTeleport(presetId);
        if (bigMatSensAuto) {
            new Thread(() -> {
                try { SafeShProfileManager.applyCleanBigMatSens(5); } catch (Throwable ignored) {}
            }, "tp-bm-sens").start();
        }
    }

    private volatile boolean bigMatSensAuto = true;

    public void stopTeleport() {
        TeleportEngine.stopTeleport();
        new Thread(() -> {
            try { SafeShProfileManager.rollbackSens(); } catch (Throwable ignored) {}
        }, "tp-bm-rb").start();
    }

    public boolean setGamingDnsMode(String mode) {
        try { return SafeShProfileManager.applyGamingDns(mode); } catch (Throwable ignored) { return false; }
    }

    public String getGamingDnsMode() {
        try { return SafeShProfileManager.getActiveDnsMode(); } catch (Throwable ignored) { return "stock"; }
    }

    public boolean setBigMatSensAuto(boolean enabled) {
        bigMatSensAuto = enabled;
        try {
            if (!enabled) SafeShProfileManager.rollbackSens();
            else if (isTouchRelayDaemonAlive()) SafeShProfileManager.applyCleanBigMatSens(5);
            return true;
        } catch (Throwable ignored) { return false; }
    }

    public boolean isBigMatSensAuto() { return bigMatSensAuto; }

    public boolean isTouchRelayDaemonAlive() { return TeleportEngine.isTouchRelayDaemonAlive(); }

    public String getRelayStatusJson() { return TeleportEngine.getRelayStatusJson(); }

    public boolean isExplicitStopRequested() { return TouchRelayController.isExplicitStopRequested(); }


    public String configureHyperDirectLab(int curveMode, float impulseScale, int chunks, boolean highRateSensors, boolean instantSnap) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return StrVault.d(44511, new byte[]{76,-112,-100,-44,-107,-13,-2,124,-7,-58,74,-37});
        if (!NetGate.requireOnline(context)) return StrVault.d(48094, new byte[]{-89,-43,99,-36,39,-79,-23,18,-32,-73,54,-92,10,-45,113,7,55,101,62,-38,-54,26,-59,78,120,-57,-50,-102,-78,46,-61,-7,40,59});
        return TeleportEngine.configureHyperDirectLab(curveMode, impulseScale, chunks, highRateSensors, instantSnap);
    }

    public String runHyperDirectDiagnostics() {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return StrVault.d(51677, new byte[]{81,73,3,-119,49,50,96,81,3,16,91,27});
        if (!NetGate.requireOnline(context)) return StrVault.d(55260, new byte[]{70,92,119,19,23,-54,-126,-88,-114,118,20,-72,119,15,9,51,53,37,-75,-103,-1,64,112,102,-50,38,-56,-92,-89,-41,108,48,-33,-126});
        return TeleportEngine.runHyperDirectDiagnostics();
    }


    public void updateParameters(double sharp, double sx, double sy, int chunks, int chunkFast, double straight, int stick, int grid, int pause, double accel) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.updateParameters(sharp, sx, sy, chunks, chunkFast, straight, stick, grid, pause, accel);
    }

    public void updateCustomInjectConfig(int jerkPct, int axisLockPct, int dzCentiPx, int chunkDiv, int reboundMs, int kalmanPct, int antiDriftPct, int tapLockMs, int maxHoldMs, boolean gameAware, boolean recoilGrip, boolean adaptiveDz, boolean medianFilter) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        if (!NetGate.requireOnline(context)) return;
        TeleportEngine.updateCustomInjectConfig(jerkPct, axisLockPct, dzCentiPx, chunkDiv, reboundMs, kalmanPct, antiDriftPct, tapLockMs, maxHoldMs, gameAware, recoilGrip, adaptiveDz, medianFilter);
    }

    public void updateFixsensProfileConfig(int gainPct, int gainXPct, int gainYPct, int predictDeci, int chunkPx, int dzCenti, int nzCenti, int snapDeciDeg, int straightenPct, int settleMs, int settleDampPct, boolean anchorLock, boolean linearMode, boolean tremorMicro, boolean recoilGrip) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        if (!NetGate.requireOnline(context)) return;
        TeleportEngine.updateFixsensProfileConfig(gainPct, gainXPct, gainYPct, predictDeci, chunkPx, dzCenti, nzCenti, snapDeciDeg, straightenPct, settleMs, settleDampPct, anchorLock, linearMode, tremorMicro, recoilGrip);
    }

    public void setFixsensProfileTuningSilent(int gainPct, int gainXPct, int gainYPct, int predictDeci, int chunkPx, int dzCenti, int nzCenti, int snapDeciDeg, int straightenPct, int settleMs, int settleDampPct, boolean anchorLock, boolean linearMode, boolean tremorMicro, boolean recoilGrip) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setFixsensProfileTuningSilent(gainPct, gainXPct, gainYPct, predictDeci, chunkPx, dzCenti, nzCenti, snapDeciDeg, straightenPct, settleMs, settleDampPct, anchorLock, linearMode, tremorMicro, recoilGrip);
    }

    public void setAdaptiveInertiaPct(int inertiaPct) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setAdaptiveInertiaPct(inertiaPct);
    }

    public String getAdaptiveHardwareSummaryJson() {
        return TeleportEngine.getAdaptiveHardwareSummaryJson();
    }

    public void setExtendedDspParams(int inertiaPct, int phaseLeadPct, int microBoostPct) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setExtendedDspParams(inertiaPct, phaseLeadPct, microBoostPct);
    }

    public String getDeviceOptimizationTelemetryJson() {
        return TeleportEngine.getDeviceOptimizationTelemetryJson();
    }

    public String getInjectProtectionStatusJson() {
        return TeleportEngine.getInjectProtectionStatusJson();
    }

    public boolean setFullDeviceOptimization(boolean enabled) {
        if (enabled && (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered())) return false;
        return TeleportEngine.setFullDeviceOptimization(enabled);
    }

    public void setRawInputNoSmoothing(boolean enabled) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setRawInputNoSmoothing(enabled);
    }

    public void setVulkanGpuTurbo(boolean enabled) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setVulkanGpuTurbo(enabled);
    }

    public void setNetPingStabilizer(boolean enabled) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setNetPingStabilizer(enabled);
    }

    public void setTouchSamplingBoost(boolean enabled, int hz) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setTouchSamplingBoost(enabled, hz);
    }

    public String performRamBoost() {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return StrVault.d(28594, new byte[]{-70,-45,-49,105,51,7,-122,-4,-81});
        return TeleportEngine.performRamBoost(context);
    }

    public void setHzThermalGuard(boolean enabled) {
        if (enabled && (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered())) return;
        TeleportEngine.setHzThermalGuard(enabled);
    }
    public float getBatteryTempCelsius() { return TeleportEngine.getBatteryTempCelsius(); }

    public void applyShooterOptimizer(int fpsLock, int gpuBoost, int frameTime, int edgeSens, int multiTouch, int netBuffer, int thermalLim) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.applyShooterOptimizer(fpsLock, gpuBoost, frameTime, edgeSens, multiTouch, netBuffer, thermalLim);
    }

    public void applyGyroTuner(boolean enabled, int sensPct, int pollHz, int smoothPct, int deadzone) {
        if (enabled && (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered())) return;
        TeleportEngine.applyGyroTuner(enabled, sensPct, pollHz, smoothPct, deadzone);
    }

    public void setEnhancedRecoilFix(boolean enabled, int power) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setEnhancedRecoilFix(enabled, power);
    }

    public void setAutoGameDpi(boolean enabled, int dpi) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        TeleportEngine.setAutoGameDpi(enabled, dpi);
    }


    public boolean applyBlurryGraphics(boolean enable, int lodLevel, int renderScalePct) {
        return applyBlurryGraphicsEx(enable, lodLevel, renderScalePct, TeleportEngine.isPlasticineMode());
    }

    public boolean applyBlurryGraphicsEx(boolean enable, int lodLevel, int renderScalePct, boolean plasticineMode) {
        if (enable) {
            if (getSavedKey().isEmpty() || isClientTampered()) return false;
            if (!safeNativeIsSessionOk()) tryRestoreNativeSessionAfterRecovery();
            if (!safeNativeIsSessionOk()) return false;
            if (!NetGate.requireOnline(context)) return false;
        }
        return TeleportEngine.applyBlurryGraphics(enable, lodLevel, renderScalePct, plasticineMode);
    }

    public boolean isPlasticineMode() {
        return TeleportEngine.isPlasticineMode();
    }

    public boolean isBlurryGraphicsEnabled() {
        return TeleportEngine.isBlurryGraphicsActive();
    }

    public int getBlurryGraphicsLodLevel() {
        return TeleportEngine.getBlurryGraphicsLodLevel();
    }

    public int getBlurryGraphicsRenderScale() {
        return TeleportEngine.getBlurryGraphicsRenderScale();
    }

    public boolean applyBlackSky(boolean enable) {
        if (enable) {
            if (getSavedKey().isEmpty() || isClientTampered()) return false;
            if (!safeNativeIsSessionOk()) tryRestoreNativeSessionAfterRecovery();
            if (!safeNativeIsSessionOk()) return false;
            if (!NetGate.requireOnline(context)) return false;
        }
        return TeleportEngine.applyBlackSky(enable);
    }

    public boolean isBlackSkyEnabled() {
        return TeleportEngine.isBlackSkyActive();
    }

    public String getBlurryTargetPackage() {
        return TeleportEngine.getBlurryTargetPackage();
    }

    public String getBlurryTargetLabel() {
        return TeleportEngine.getBlurryTargetLabel();
    }

    public void setBlurryTargetPackage(String pkg, String label) {
        TeleportEngine.setBlurryTargetPackage(pkg, label);
    }

    public boolean resetAllGraphicsToStock() {
        // Always allowed (even offline) so user can ALWAYS return game graphics to 100% stock!
        return TeleportEngine.resetAllGraphicsToStock();
    }

    public String probeGraphicsSupportSummary() {
        return TeleportEngine.probeGraphicsSupportSummary();
    }

    public String getLastBlurryApplyError() {
        return TeleportEngine.getLastBlurryApplyError();
    }

    public String getLastBlurryApplyMethod() {
        return TeleportEngine.getLastBlurryApplyMethod();
    }

    public String getDeviceCapabilitiesJson(boolean forceRefresh) {
        return TeleportEngine.getDeviceCapabilitiesJson(forceRefresh);
    }

    public void invalidateCapabilitiesCache() {
        DeviceCapabilityProbeLib.invalidateCache();
    }

    public boolean isUniversalGfxDownscaleEnabled() {
        return TeleportEngine.isUniversalGfxDownscaleEnabled();
    }

    public void setUniversalGfxDownscaleEnabled(boolean enabled) {
        TeleportEngine.setUniversalGfxDownscaleEnabled(enabled);
    }

    public boolean setBoostGpuOptimization(boolean enabled) {
        if (enabled) {
            if (getSavedKey().isEmpty() || isClientTampered()) return false;
            if (!safeNativeIsSessionOk()) tryRestoreNativeSessionAfterRecovery();
            if (!safeNativeIsSessionOk()) return false;
            if (!NetGate.requireOnline(context)) return false;
        }
        return TeleportEngine.setBoostGpuOptimization(enabled);
    }

    public boolean setBoostCpuOptimization(boolean enabled) {
        if (enabled) {
            if (getSavedKey().isEmpty() || isClientTampered()) return false;
            if (!safeNativeIsSessionOk()) tryRestoreNativeSessionAfterRecovery();
            if (!safeNativeIsSessionOk()) return false;
            if (!NetGate.requireOnline(context)) return false;
        }
        return TeleportEngine.setBoostCpuOptimization(enabled);
    }

    public boolean setBoostRamOptimization(boolean enabled) {
        if (enabled) {
            if (getSavedKey().isEmpty() || isClientTampered()) return false;
            if (!safeNativeIsSessionOk()) tryRestoreNativeSessionAfterRecovery();
            if (!safeNativeIsSessionOk()) return false;
            if (!NetGate.requireOnline(context)) return false;
        }
        return TeleportEngine.setBoostRamOptimization(enabled);
    }

    public boolean applyGameFpsLock(int targetFps) {
        if (targetFps <= 0) {
            TeleportEngine.resetGameFpsLock();
            return true;
        }
        if (getSavedKey().isEmpty() || isClientTampered()) return false;
        if (!safeNativeIsSessionOk()) tryRestoreNativeSessionAfterRecovery();
        if (!safeNativeIsSessionOk()) return false;
        if (!NetGate.requireOnline(context)) return false;
        return TeleportEngine.applyGameFpsLock(targetFps);
    }

    public void resetGameFpsLock() {
        TeleportEngine.resetGameFpsLock();
    }

    public int getDeviceMaxRefreshRateJs() {
        return TeleportEngine.getMaxSupportedFpsTier();
    }

    public String getAvailableFpsTiersCsv() {
        int[] tiers = TeleportEngine.getAvailableFpsTiers();
        if (tiers == null || tiers.length == 0) return StrVault.k(1483565718, 358764967, new byte[]{118,-102});
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tiers.length; i++) {
            if (i > 0) sb.append(StrVault.m(1118488903, new byte[]{-43}));
            sb.append(tiers[i]);
        }
        return sb.toString();
    }

    public String getDetectedOemRefreshStrategy(int targetHz) {
        return TeleportEngine.getDetectedOemRefreshStrategy(targetHz);
    }

    public String runSmartDeviceScan() { return TeleportEngine.runSmartDeviceScan(context); }

    public void applyUltraProTouchMatrix(int modeLevel) {
        if (!safeNativeIsSessionOk() || getSavedKey().isEmpty() || isClientTampered()) return;
        ProfileManager.addTeleportCountToTotal(context, 1);
        TeleportEngine.startTeleport(StrVault.d(58843, new byte[]{-1,119,-121,-58,125,-78,-111}));
    }

    public String uploadCloudConfig(String title, String presetJson) {
        String key = getSavedKey();
        if (key.isEmpty() || isClientTampered()) return StrVault.d(31289, new byte[]{109,-95,2,-7,-34,15,104,9,-106,-81,65,5,-82,94,-40,-48,-84,76,49,64,90,-23,-111,-16,-90,4,122,-25,-99,-27,-9,-83,-66,-38,24,-4,-77,10,20,-8,122,93,12,5,-14,2,-72,87,-122,96,17,-115,49,-123,58,-112,127,-111,90,76,-33,10,-74,120,125,-25,-106,-48,-80,-47,68,93,18,66,84,-107,42,-101,31,80,83,7,-14,124,-121,-13,-65,88});
        try {
            Callable<String> task = () -> ApiManager.uploadCloudPreset(key, getAllHwidCandidatesCsv(key), title, presetJson);
            Future<String> future = networkExecutor.submit(task);
            return future.get(5500, TimeUnit.MILLISECONDS);
        } catch (Exception e) { return StrVault.d(31330, new byte[]{80,-12,59,-21,-17,115,111,-69,94,106,-4,-25,12,-91,-111,-110,-57,37,-56,10,-63,-64,30,65,75,-32,55,-109,-29,50,-59,-104,92,-111,-31,-48,-90,38,-77,-19,-63,25,32,-17,40,-32,-35,-34,-9,-71,-20,106,-67,-93,23,-113,60,38,-82,61,-113,111,-28,10,117,43,36,86,102,34,-99,-101,99,-63,80,-112,-14,-115,13,118}); }
    }

    public String downloadCloudConfig(String shareCode) {
        String key = getSavedKey();
        if (key.isEmpty() || isClientTampered()) return StrVault.d(31371, new byte[]{94,-85,-85,-20,97,44,66,94,67,37,91,73,-6,-124,-50,48,67,-29,-45,-101,-127,-57,91,-82,80,112,-104,88,37,52,-50,115,-85,-87,-78,-60,-39,-82,33,-101,-32,36,78,59,26,-117,75,-118,-93,86,-90,-94,-8,95,31,106,54,-52,39,0,68,116,-62,-17,-78,-61,-9,35,-9,62,116,33,-78,102,88,47,-91,-125,-101,-98,77,-110,29,-41,36,-21,-90,37});
        try {
            Callable<String> task = () -> ApiManager.downloadCloudPresetByCode(key, getAllHwidCandidatesCsv(key), shareCode);
            Future<String> future = networkExecutor.submit(task);
            return future.get(5500, TimeUnit.MILLISECONDS);
        } catch (Exception e) { return StrVault.d(31412, new byte[]{72,-103,108,78,-19,37,-40,-55,-88,-75,102,12,49,-66,-78,52,44,-42,-46,84,5,-81,52,6,-121,-13,10,45,97,-41,96,-21,-115,-53,-111,-90,-56,14,124,34,11,37,-88,89,8,30,-104,53,56,-41,39,92,-60,-50,102,-128,77,118,-20,-77,0,0,80,-49,117,9,91,-48,-15,51,99,-125,16,50,89,-96,71,116,-52,114,-119,-58,-122,-11,120,110}); }
    }

    private WindowManager.LayoutParams buildCrosshairWindowParams() {
        int overlayType = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        // v267: Never add FLAG_SECURE on crosshair overlay (otherwise screen recorder draws a solid black 140dp square & blocks screenshots!)
        flags &= ~WindowManager.LayoutParams.FLAG_SECURE;
        int sizePx = dpToPx(140);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                sizePx, sizePx, overlayType, flags, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER;
        lp.x = dpToPx(crosshairOffsetXDp);
        lp.y = dpToPx(crosshairOffsetYDp);
        lp.alpha = 1.0f;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        lp.setTitle("");
        return lp;
    }

    public void updateCrosshair(String type) {
        final String cleanType = (type == null) ? StrVault.d(36295, new byte[]{-32,37,116}) : type.trim();
        if ((getSavedKey().isEmpty() || !NativeGuard.isSessionActive()) && !StrVault.d(39884, new byte[]{-47,-16,-20}).equalsIgnoreCase(cleanType)) return;

        mainHandler.post(() -> {
            if (activity instanceof Il0O) ((Il0O) activity).updateCrosshair(StrVault.d(43473, new byte[]{-67,80,-71}));
            if (StrVault.d(47062, new byte[]{117,96,-73}).equalsIgnoreCase(cleanType) || StrVault.d(50651, new byte[]{-108,120,-103,25}).equalsIgnoreCase(cleanType) || cleanType.isEmpty()) {
                if (crosshairView != null) { crosshairView.setCrosshairType(StrVault.d(54240, new byte[]{-89,29,-66})); removeOverlayViewSafe(crosshairView); }
                crosshairView = null; isCrosshairShown = false;
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                requestOverlayPermission();
                return;
            }
            if (!isCrosshairShown || crosshairView == null) {
                crosshairView = new CrosshairOverlayView(context);
                crosshairParams = buildCrosshairWindowParams();
                try { windowManager.addView(crosshairView, crosshairParams); isCrosshairShown = true; } catch (Exception ignored) {}
            } else if (crosshairParams != null && windowManager != null) {
                crosshairParams = buildCrosshairWindowParams();
                try { windowManager.updateViewLayout(crosshairView, crosshairParams); } catch (Exception ignored) {}
            }
            if (crosshairView != null) { crosshairView.setVisibility(View.VISIBLE); crosshairView.setCrosshairType(cleanType); }
        });
    }


    public void updateCrosshairStyle(int scalePct, int opacityPct, String hexColor) {
        mainHandler.post(() -> { if (crosshairView != null) crosshairView.setStyle(scalePct, opacityPct, hexColor); });
    }

    public void updateCrosshairAdvanced(String type, String hexColor, int opacityPct, int lengthDp, int thicknessDp, int gapDp, int dotSizeDp, boolean showOutline) {
        if (StrVault.d(57829, new byte[]{15,-56,102}).equalsIgnoreCase(type) || type == null || type.trim().isEmpty() || opacityPct <= 0) { updateCrosshair(StrVault.d(61418, new byte[]{55,-88,10})); return; }
        if (getSavedKey().isEmpty() || !NativeGuard.isSessionActive()) return;
        final String cleanType = type.trim();
        mainHandler.post(() -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                requestOverlayPermission();
                return;
            }
            if (!isCrosshairShown || crosshairView == null) {
                if (activity instanceof Il0O) ((Il0O) activity).updateCrosshair(StrVault.d(7007, new byte[]{75,-27,-67}));
                crosshairView = new CrosshairOverlayView(context);
                crosshairParams = buildCrosshairWindowParams();
                try {
                    if (windowManager != null) {
                        windowManager.addView(crosshairView, crosshairParams);
                        isCrosshairShown = true;
                    }
                } catch (Exception ignored) {}
            } else if (crosshairParams != null && windowManager != null) {
                crosshairParams.width = dpToPx(140);
                crosshairParams.height = dpToPx(140);
                crosshairParams.alpha = 1.0f;
                crosshairParams.x = dpToPx(crosshairOffsetXDp);
                crosshairParams.y = dpToPx(crosshairOffsetYDp);
                try { windowManager.updateViewLayout(crosshairView, crosshairParams); } catch (Exception ignored) {}
            }
            if (crosshairView != null && isCrosshairShown) {
                crosshairView.setVisibility(View.VISIBLE);
                crosshairView.setAdvancedConfig(cleanType, hexColor, opacityPct, lengthDp, thicknessDp, gapDp, dotSizeDp, showOutline);
            }
        });
    }

    public void updateOverlayStealthFlag(boolean stealth) {
        this.stealthOverlayFlag = false;
        legacyPrefs.edit().putBoolean(StrVault.d(40256, new byte[]{25,22,26,-120,-46,3,81,90,40,-63,-70,1,118,-93,102,47}), false).apply();
        mainHandler.post(() -> {
            try {
                if (activity != null && activity.getWindow() != null) {
                    activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
                }
                if (isStretchOverlayShown && floatingStretchBtn != null && stretchParams != null) {
                    stretchParams.flags &= ~WindowManager.LayoutParams.FLAG_SECURE;
                    windowManager.updateViewLayout(floatingStretchBtn, stretchParams);
                }
                if (isCrosshairShown && crosshairView != null && crosshairParams != null) {
                    crosshairParams.flags &= ~WindowManager.LayoutParams.FLAG_SECURE;
                    windowManager.updateViewLayout(crosshairView, crosshairParams);
                }
            } catch (Exception ignored) {}
        });
    }

    public void setStealthOverlayMode(boolean stealth) { updateOverlayStealthFlag(stealth); }

    public String exportEncryptedConfigCode(String plainPayload) {
        if (!NativeGuard.isIntegrityOk() || plainPayload == null || plainPayload.isEmpty()) return "";
        return NativeGuard.sealUserConfigNative(plainPayload);
    }

    public String importEncryptedConfigCode(String numericCode) {
        if (!NativeGuard.isIntegrityOk() || numericCode == null || numericCode.isEmpty()) return "";
        return NativeGuard.openUserConfigNative(numericCode);
    }

    public int getDeviceMaxRefreshRate() {
        return TeleportEngine.getDeviceMaxRefreshRate();
    }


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

    public String getSavedNickname() {
        String nick = prefs.getString(StrVault.d(47422, new byte[]{-68,14,-36,-42,2,42,78,80,-91,53,-12,-87,-75,6,70,-95,3}), "");
        if (nick == null || nick.trim().isEmpty()) nick = profilePrefs.getString(StrVault.d(51005, new byte[]{32,-118,-111,-100,-85,47,102,22}), "");
        if (nick == null || nick.trim().isEmpty()) nick = legacyPrefs.getString(StrVault.d(54588, new byte[]{15,-97,-59,28,-123,-93,49,-105}), "");
        return nick == null ? "" : nick.trim();
    }

    public void savePlayerNickname(String nick) {
        if (nick != null && !nick.trim().isEmpty()) {
            prefs.edit().putString(StrVault.d(58171, new byte[]{-51,-30,-88,92,-53,82,-64,-5,-75,-74,28,-123,47,107,37,33,-95}), nick.trim()).apply();
            legacyPrefs.edit().putString(StrVault.d(3754, new byte[]{-5,8,-5,-123,-69,-119,60,63}), nick.trim()).apply();
            profilePrefs.edit().putString(StrVault.d(7337, new byte[]{22,92,-53,-53,0,13,-71,119}), nick.trim()).apply();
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
        prefs.edit().remove(StrVault.d(33003, new byte[]{111,-65,17,41,-118,-32,89,34,75,37,19,15,-32,-6,57,101,57})).putBoolean(PREF_FIRST_LOGIN_DONE, true).putLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), System.currentTimeMillis()).apply();
        legacyPrefs.edit().remove(StrVault.d(36576, new byte[]{-117,73,-102,25,-57,16,-100,117,-1,-24,-8})).apply();
        ProfileManager.saveActivatedProfile(context, nick, cleanKey);
        RemotePayloadVault.syncAsync(context, cleanKey, getAllHwidCandidatesCsv(cleanKey));
        configManager.refreshConfigAsync(() -> {
            if (activity instanceof Il0O) {
                ((Il0O) activity).onNativeRemoteConfigUpdated();
            }
        });
    }

    public String activateLicenseKey(String key) {
        if (!activateInFlight.compareAndSet(false, true)) {
            return StrVault.x(21146, new byte[]{52,13,-128,110,90,39,-90,-47,-12,-115,115,89,123,80,-8,-36,26,86,-28,-30,87,-34,10,-78,-12,66,37,-11,18,25,-56,102,-10,-38,-45,16,-39,-84}, new byte[]{-52,-14,-59,24,82,-92,57,-2,11,6,-106,-128,90,-10,-10,87,-22,97,104,22,89,-38,-13,-40,22,123,38,-82,-22,13,-78,96,-67,-20,-114,93,70,-98,119});
        }
        try {
            return activateLicenseKeyInternal(key);
        } finally {
            activateInFlight.set(false);
        }
    }

    private String activateLicenseKeyInternal(String key) {
        if (isClientTampered()) {
            forceKickExpiredUser(StrVault.d(31494, new byte[]{-116,43,120,118,19,37,-40,120,48,-96,-97,2,112,92,-112,59,-113,-58,38,-86,41,-101,49,-73,42,-68,-57,22,-51,23,-104,-100,-57,55,88,-35,63,-7,95,-124,-11,-113,-40,-44,-103,-115,-48,-89,-97,-98,-18,-115,-74,55,-43,-92,98,-41,-47,110,104,-97,-65,103,-110,6,-54,-101,120,40,18,-76,24,19,-116,54,11,97}));
            executeNativeKillOnTamper();
            return StrVault.d(31535, new byte[]{111,107,-5,46,-120,62,83,32,106,-117,-49,-113,-100,-66,-12,81,-44,83,7,46,3,-103,85,17,21,-128,50,-18,69,31,90,-4,-40,36,-114,-60,71,111,45,-120,37,30,-59,-60,3,77,-116,35,82,38,98,-22,118,-108,-115,-127,12,17,58,54,51,38,-19,103,-23,-103,-104,-106,-80,49,53,98,34,-22,-42,49,-36,51,118,111,37,-10,65,20});
        }
        final String cleanKey = ApiManager.normalizeKeyInput(key);
        if (cleanKey.length() < 5 || isBlacklistedArtifact(cleanKey)) return StrVault.d(31576, new byte[]{57,-72,17,97,-16,75,119,-125,-52,-10,120,126,57,-14,22,92,4,-51,-6,55,124,51,7,45,99,-41,31,-27,-82,-91,-3,-91,-115,-111,34,81,97,49,79,95,10,-3,78,-18,-60,-121});
        clearCachedKeyDeadline(cleanKey);
        syncApiDeviceTelemetry();
        final String hwidCsv = getAllHwidCandidatesCsv(cleanKey);
        final String nick = getSavedNickname().isEmpty() ? StrVault.d(10920, new byte[]{-65,93,42,-86}) : getSavedNickname();

        try {
            Callable<String> task = () -> ApiManager.activateLicense(cleanKey, hwidCsv, nick);
            Future<String> future = networkExecutor.submit(task);
            String raw = future.get(16500, TimeUnit.MILLISECONDS);
            JSONObject res = new JSONObject(raw);
            String status = res.optString(StrVault.d(14503, new byte[]{-65,33,-63,62,-43,73}), "");

            if (StrVault.d(18086, new byte[]{32,75,106,-115,41,-52,-9}).equalsIgnoreCase(status)) {
                long lastOk = prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L);
                long nowMs = System.currentTimeMillis();
                if (cleanKey.equalsIgnoreCase(getSavedKey()) && lastOk > 0L && nowMs >= lastOk && (nowMs - lastOk) < SESSION_CACHE_MS) {
                    safeNativeSetSession(cleanKey, true);
                    if (safeNativeIsSessionOk()) {
                        SecurityShield.issueVerifiedSessionToken(context, cleanKey);
                        String lbl = buildLiveSubscriptionLabel(null, cleanKey);
                        if (!StrVault.d(21669, new byte[]{-82,22,-96,-64,121,123,-13}).equals(lbl)) {
                            return StrVault.d(25252, new byte[]{-25,64,80}) + lbl;
                        }
                    }
                }
                safeNativeSetSession("", false);
                return StrVault.d(28835, new byte[]{-110,120,-127,16,-65,4}) + res.optString(StrVault.d(32418, new byte[]{-31,65,75,100,46,95,19}), ApiManager.buildOfflineDiagnosticMessage());
            }

            boolean explicitlyBanned = StrVault.d(36001, new byte[]{107,-46,2,-96,125,-125}).equalsIgnoreCase(status) || StrVault.d(39584, new byte[]{47,-26,91,-93,-17,48,-88}).equalsIgnoreCase(status) || StrVault.d(43167, new byte[]{20,-38,15,77,12,-9,32}).equalsIgnoreCase(status) || StrVault.d(46750, new byte[]{-91,-50,-65,-1,-104,46,-28,-121,115,-112,-43,-58,42,65,124}).equalsIgnoreCase(status) || res.optBoolean(StrVault.d(50333, new byte[]{-22,-88,104,-12,-6,-88,-122}), false);
            boolean ok = (res.optBoolean(StrVault.d(53916, new byte[]{-76,54}), false) || StrVault.d(57499, new byte[]{75,8}).equalsIgnoreCase(status) || StrVault.d(61082, new byte[]{-38,-3,-127,-8,44,-8}).equalsIgnoreCase(status) || StrVault.d(6665, new byte[]{101,-25,46,123,3,-116,24}).equalsIgnoreCase(status)) && !explicitlyBanned;

            if (ok) {
                markKeyActivated(nick, cleanKey, res);
                if (!safeNativeIsSessionOk()) {
                    safeNativeSetSession("", false);
                    return StrVault.d(10248, new byte[]{-32,-115,17,49,80,10}) + StrVault.d(10944, new byte[]{-95,15,-110,-114,-18,30,45,7,-126,79,-28,-59,-118,101,-63,36,-76,101,-11,82,-7,14,25,-33,-53,75,50,126,39,51,29,60,7,100,62,-62,-105,-41,37,7,12,116,96,43,59,125,-120,-75,-61,-95,-102,17,-105,-32,-72,119,-110,-111,52,-33,-40,-81,-32,-97,81,-15,-69,-24,-33,-95,43,-124,101,-94,-36,-88,-52});
                }
                SecurityShield.issueVerifiedSessionToken(context, cleanKey);
                String liveLabel = buildLiveSubscriptionLabel(res, cleanKey);
                if (StrVault.d(13831, new byte[]{-61,-103,-71,39,-14,12,-8}).equals(liveLabel)) liveLabel = StrVault.d(31658, new byte[]{-66,-60,39,-95,-126,-63,-128,-25,120,75,-124,-26,-41,114});
                return StrVault.d(17414, new byte[]{86,67,-117}) + liveLabel;
            }
            return StrVault.d(20997, new byte[]{93,41,-125,-38,1,64}) + res.optString(StrVault.d(24580, new byte[]{63,43,-12,-10,-4,35,41}), StrVault.d(31699, new byte[]{61,-64,77,110,-55,-102,-115,-88,88,26,-98,99,-81,99,43,-122,-93,106,4,123,124,123,-40,-10,94,-111,-121,-46,78,-119,28,89,17,71,-48,23,-55,113,85,45,-30,-111,-49,103,64}));
        } catch (Exception e) {
            return StrVault.d(28163, new byte[]{-115,-36,-81,8,-105,111}) + ApiManager.buildOfflineDiagnosticMessage();
        }
    }

    public String verifyLicenseKey(String key) {
        if (isClientTampered()) {
            forceKickExpiredUser(StrVault.d(31740, new byte[]{-10,-1,-22,-25,37,-32,-80,48,-50,-80,126,-111,100,93,-93,-88,112,-53,-11,-103,0,-73,-21,-111,7,91,49,67,36,-13,5,-40,122,63,-11,61,-91,73,-85,-42,8,96,-40,-118,49,-50,87,35,1,70,-92,117,2,-94,85,-66,15,-100,79,-72,-56,14,-33,-101,39}));
            executeNativeKillOnTamper();
            return StrVault.d(31781, new byte[]{59,79,39,0,-17,77,5,81,26,95,-101,84,-23,18,52,24,-70,73,50,92,51,-48,-98,95,-84,69,82,117,-109,123,-105,96,-122,-18,108,-88,2,-101,-16,-52,-83,38,104,-45,102,64,72,37,77,-53,0,-14,77,-103,-123,-59,73,-28,114,5,97,-48,-25});
        }

        final String cleanKey = (key != null && !key.trim().isEmpty()) ? ApiManager.normalizeKeyInput(key) : getSavedKey();
        if (cleanKey.length() < 5 || isBlacklistedArtifact(cleanKey)) return StrVault.d(31822, new byte[]{106,-57,-61,122,54,-7,66,74,54,44,61,-66,-119,76,-31,108,-91,48,91,-54,46,55,-37,65,-10,-16,51,-3,59,27,67,-84,32,-29,90,-11,-49,112,60,4,-16,54,84,46,-68,-77,-70,41,121,72});

        long nowVerifyMs = System.currentTimeMillis();
        long lastOkTs = prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L);
        if (safeNativeIsSessionOk()
                && lastOkTs > 0L
                && nowVerifyMs >= lastOkTs
                && cleanKey.equalsIgnoreCase(getSavedKey())) {
            long cachedDeadline = getOrInitKeyDeadlineMs(cleanKey, null);
            long remMs = cachedDeadline - nowVerifyMs;
            long allowedCacheMs = (remMs > SHORT_REMAINING_THRESHOLD_MS) ? SESSION_CACHE_MS : SHORT_REMAINING_CACHE_MS;
            if (remMs > 0L && (nowVerifyMs - lastOkTs) < allowedCacheMs) {
                String cachedLabel = buildLiveSubscriptionLabel(null, cleanKey);
                if (!StrVault.d(31746, new byte[]{-53,-81,-1,106,-94,-101,-69}).equals(cachedLabel)) return StrVault.d(35329, new byte[]{-72,-89,57}) + cachedLabel;
            }
        }

        try {
            syncApiDeviceTelemetry();
            final String hwidCsv = getAllHwidCandidatesCsv(cleanKey);
            Callable<String> task = () -> ApiManager.verifyLicense(cleanKey, hwidCsv);
            Future<String> future = networkExecutor.submit(task);
            String raw = future.get(12000, TimeUnit.MILLISECONDS);
            JSONObject res = new JSONObject(raw);
            String status = res.optString(StrVault.d(38912, new byte[]{19,41,-6,-84,5,-23}), "");

            if (StrVault.d(40149, new byte[]{-37,126,84,-106,75,88,-119}).equalsIgnoreCase(status)) {
                long lastOkNow = prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L);
                long nowCur = System.currentTimeMillis();
                if (!cleanKey.equalsIgnoreCase(getSavedKey()) || lastOkNow <= 0L || nowCur < lastOkNow || (nowCur - lastOkNow) >= SESSION_CACHE_MS) {
                    safeNativeSetSession("", false);
                    return StrVault.d(42495, new byte[]{-81,93,-44,70,-30,56}) + ApiManager.buildOfflineDiagnosticMessage();
                }
                safeNativeSetSession(cleanKey, true);
                if (!safeNativeIsSessionOk()) {
                    return StrVault.d(46078, new byte[]{-28,101,-88,86,-102,53}) + ApiManager.buildOfflineDiagnosticMessage();
                }
                String fallbackLabel = buildLiveSubscriptionLabel(null, cleanKey);
                if (StrVault.d(49661, new byte[]{49,-64,-86,109,26,82,23}).equals(fallbackLabel)) {
                    forceKickExpiredUser(StrVault.d(48078, new byte[]{21,-47,-81,-117,93,103,29,-41,115,-14,39,69,51,-106,-59,0,71,-27,103,-105,82,17,0,106,10,100,-6,-85,70,-106,-6,-95,36,-119,-84,12,37,124,-66,108,127,-8,-72,-12,-25,-128,1,63,-104,-51,112,87,127}));
                    return StrVault.d(53244, new byte[]{43,-79,126,-61,-73,-108,-40,32}) + StrVault.d(52137, new byte[]{9,-99,18,-103,47,5,-117,73,81,44,-117,-3,-9,-22,-86,60,108,116,-9,34,7,-49,-99,-10,-125,-53,-99,55,16,51,-107,18,44,61,36,-70,115,-91,44,0,51,-65,-44,-126,-64,41,72,-50,80,-68,-122,-58,95});
                }
                return StrVault.d(56827, new byte[]{71,116,-82}) + fallbackLabel;
            }

            if (StrVault.d(60410, new byte[]{-24,31,52,-18,-86,23}).equalsIgnoreCase(status) || StrVault.d(5993, new byte[]{52,-2,39,-110,-106,64,56}).equalsIgnoreCase(status)) {
                String msg = res.optString(StrVault.d(9576, new byte[]{81,30,-121,-46,-18,-69,-50}), StrVault.d(31904, new byte[]{99,102,-50,41,103,-127,39,-53,-120,53,5,-80,106,-58,21,-121,101,-104,-26,-90,-28,56,20,-12,-121,-97,-58,-69,-95,17,13,2,36,89}));
                forceKickExpiredUser(msg);
                return StrVault.d(13159, new byte[]{56,120,-26,81,-1,39,-127}) + msg;
            }

            boolean ok = res.optBoolean(StrVault.d(16742, new byte[]{-113,87}), false) || StrVault.d(20325, new byte[]{50,104}).equalsIgnoreCase(status) || StrVault.d(23908, new byte[]{-65,77,0,1,-71,67}).equalsIgnoreCase(status);
            if (ok) {
                getOrInitKeyDeadlineMs(cleanKey, res);
                String nick = getSavedNickname().isEmpty() ? StrVault.d(27491, new byte[]{-119,-69,97,-99}) : getSavedNickname();
                markKeyActivated(nick, cleanKey, res);
                if (!safeNativeIsSessionOk()) {
                    safeNativeSetSession("", false);
                    return StrVault.d(31074, new byte[]{55,-3,51,81,79,-56}) + StrVault.d(56196, new byte[]{56,105,-104,-120,-62,-27,47,116,-123,-89,41,113,-93,-75,62,118,-33,-86,-106,37,-45,-52,74,-84,47,-110,93,44,-43,-57,93,-23,-101,92,-14,34,4,12,-79,-18,-109,22,-121,-91,78,83,-107,-23,13,-107,92,62,106,52,-90,-107,4,-7,-15,70,64,53,74,-28,-45,59,-59,54,10,-1,105,-47,-126,78,125,37,105});
                }
                SecurityShield.issueVerifiedSessionToken(context, cleanKey);
                String label = buildLiveSubscriptionLabel(res, cleanKey);
                if (StrVault.d(34657, new byte[]{101,-72,-73,53,-23,1,6}).equals(label)) label = StrVault.d(31945, new byte[]{-60,19,-115,-25,45,-27,87,81,48,120,-127,15,16,39});
                return StrVault.d(38240, new byte[]{76,-78,85}) + label;
            }

            String rejectMsg = res.optString(StrVault.d(41823, new byte[]{-83,86,-100,26,-87,32,-127}), StrVault.d(31986, new byte[]{-54,41,54,-96,19,41,-58,-46,-7,-49,115,60,109,-127,45,-70,-19,114,-104,-91,7,35,-121,55,37,59,8,-7,19,-42,74,-4,-24,111,-5,-26,61,-87,-33,-69,74,-83,-75,21,-6,-2,-72,-9,42,109,-19,111,-109,62,-27,113}));
            boolean explicitReject = StrVault.d(19227, new byte[]{22,-6,51,110,-92,-117,-56}).equalsIgnoreCase(status) || StrVault.d(22844, new byte[]{116,-116,16,110,-65,127,-88}).equalsIgnoreCase(status) || StrVault.d(26461, new byte[]{46,120,-91,96,55,59,-87,-70,-35,-106,108,72,-20,-42,-20}).equalsIgnoreCase(status) || StrVault.d(30078, new byte[]{47,-12,-63,13,33,-105}).equalsIgnoreCase(status) || StrVault.d(33695, new byte[]{56,-63,65,30,-40,-68,-109}).equalsIgnoreCase(status);
            if (explicitReject) {
                forceKickExpiredUser(rejectMsg);
                return StrVault.d(37312, new byte[]{21,34,-92,84,7,70,-110,85}) + rejectMsg;
            }
            return StrVault.d(40929, new byte[]{-28,-102,-4,108,86,-27}) + rejectMsg;
        } catch (Exception e) {
            long lastOk = prefs.getLong(StrVault.d(58385, new byte[]{-10,-73,75,4,-64,-102,-57,91,-100,-86,-121,16,-89,-107,-68,94,-25}), 0L);
            long nowMs = System.currentTimeMillis();
            if (safeNativeIsSessionOk() && lastOk > 0L && nowMs >= lastOk
                    && (nowMs - lastOk) < SESSION_CACHE_MS && cleanKey.equalsIgnoreCase(getSavedKey())) {
                String fallbackLabel = buildLiveSubscriptionLabel(null, cleanKey);
                if (!StrVault.d(48989, new byte[]{91,-87,47,24,34,19,-126}).equals(fallbackLabel)) {
                    return StrVault.d(52572, new byte[]{87,75,-75}) + fallbackLabel;
                }
            }
            return StrVault.d(56155, new byte[]{-33,-98,-47,-72,127,-68}) + ApiManager.buildOfflineDiagnosticMessage();
        }
    }

    public void logoutLicenseKey() { forceKickExpiredUser(StrVault.d(32109, new byte[]{102,38,-42,-106,126,-24,2,70,5,53,-38,16,-93,-29,40,-118,-5,-31,85,-102,-57,-102,33,-6,-113,49,70,-74,-112,78,-118,-38,25,-21,21,-28,20,36,124,80,48,98,-27,102,-80,-46,-64,14,-6,127,-76,28,-29,114,-91,-127,31,12,-117,8,-66,79,-23,119,-70,-32,35,-31})); }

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
                glowPaint.setColor(Color.parseColor(StrVault.d(59738, new byte[]{35,80,92,-90,57,-12,9,33,13})));
                canvas.drawRoundRect(outerRect, 999f, 999f, glowPaint);
                bgPaint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, Color.parseColor(StrVault.d(5321, new byte[]{-9,-102,-44,-53,-65,-81,-74,50,45})), Color.parseColor(StrVault.d(8904, new byte[]{-24,61,76,-29,-14,-114,110,56,49})), Shader.TileMode.CLAMP));
                borderPaint.setStrokeWidth(1.5f * density);
                borderPaint.setColor(Color.WHITE);
                textPaint.setColor(Color.WHITE);
            } else {
                bgPaint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, Color.parseColor(StrVault.d(12487, new byte[]{55,-89,48,-91,61,28,99,83,8})), Color.parseColor(StrVault.d(16070, new byte[]{124,-78,94,126,17,-82,44,-74,17})), Shader.TileMode.CLAMP));
                borderPaint.setStrokeWidth(1f * density);
                borderPaint.setColor(Color.parseColor(StrVault.d(19653, new byte[]{-44,37,8,-62,-10,-4,-46,-39,67})));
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
        private String type = StrVault.d(23236, new byte[]{-77,-60,-128,-89,-96});
        private int opacity = 100;
        private int lengthDp = 10;
        private int thicknessDp = 3;
        private int gapDp = 3;
        private int dotSizeDp = 3;
        private boolean outline = true;
        private int color = Color.parseColor(StrVault.d(26819, new byte[]{-96,-124,68,-16,-122,-31,59}));
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public CrosshairOverlayView(Context context) {
            super(context);
            setBackgroundColor(Color.TRANSPARENT);
            setWillNotDraw(false);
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
            if (StrVault.d(30402, new byte[]{31,-24,-14}).equalsIgnoreCase(type)) return;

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

            if (StrVault.d(33985, new byte[]{-23,-42,84}).equalsIgnoreCase(type)) {
                if (outline) { outlinePaint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, dotRadPx + 1.1f * d, outlinePaint); }
                paint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, dotRadPx, paint);
                return;
            }

            if (StrVault.d(37568, new byte[]{90,-8,33,-19,90,-49}).equalsIgnoreCase(type) || StrVault.d(41151, new byte[]{39,106,-120,-127,-50,72,-92,44,18}).equalsIgnoreCase(type)) {
                float rad = Math.max(3.5f * d, lenPx * 0.65f);
                if (outline) { outlinePaint.setStyle(Paint.Style.STROKE); canvas.drawCircle(cx, cy, rad, outlinePaint); }
                paint.setStyle(Paint.Style.STROKE); canvas.drawCircle(cx, cy, rad, paint);
                if (StrVault.d(44734, new byte[]{28,39,-108,-73,2,-107,-5,-11,-9}).equalsIgnoreCase(type)) { paint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, dotRadPx, paint); }
                return;
            }

            if (StrVault.d(48317, new byte[]{89,86,126}).equalsIgnoreCase(type)) {
                float half = Math.max(2.0f * d, lenPx * 0.30f);
                if (outline) { outlinePaint.setStyle(Paint.Style.STROKE); canvas.drawRect(cx - half, cy - half, cx + half, cy + half, outlinePaint); }
                paint.setStyle(Paint.Style.STROKE); canvas.drawRect(cx - half, cy - half, cx + half, cy + half, paint);
                return;
            }

            if (StrVault.d(51900, new byte[]{99,-104,83,31,-84,-86,-50}).equalsIgnoreCase(type)) {
                float arm = Math.max(3.5f * d, lenPx * 0.55f);
                if (outline) { outlinePaint.setStyle(Paint.Style.STROKE); canvas.drawLine(cx, cy - gapPx * 0.4f, cx - arm, cy + arm, outlinePaint); canvas.drawLine(cx, cy - gapPx * 0.4f, cx + arm, cy + arm, outlinePaint); }
                paint.setStyle(Paint.Style.STROKE); canvas.drawLine(cx, cy - gapPx * 0.4f, cx - arm, cy + arm, paint); canvas.drawLine(cx, cy - gapPx * 0.4f, cx + arm, cy + arm, paint);
                return;
            }

            if (StrVault.d(55483, new byte[]{112,-105,79,-35,54,68,-41}).equalsIgnoreCase(type)) {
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

            if (StrVault.m(837351342, new byte[]{-122}).equalsIgnoreCase(type)) {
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

            boolean hasTop = !StrVault.d(59066, new byte[]{-108,-118,-97,2,13,31}).equalsIgnoreCase(type) && !StrVault.d(4649, new byte[]{-112,-72,-86,-127,-52,61}).equalsIgnoreCase(type);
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

            if (StrVault.d(8232, new byte[]{21,72,55,-49,26,-13,-1,-64}).equalsIgnoreCase(type)) { paint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, dotRadPx, paint); }
        }
    }
}
