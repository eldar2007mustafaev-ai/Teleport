package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.media.MediaDrm;
import android.os.Build;
import android.os.Debug;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.view.Window;
import android.view.WindowManager;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class SecurityShield {

    private static volatile String cachedHwid = null;
    private static volatile String cachedVerifiedKey = "";
    private static volatile String cachedCertHash = "";
    private static volatile boolean runtimeClean = true;
    private static volatile boolean guardStarted = false;
    private static final ScheduledExecutorService bgGuard = Executors.newSingleThreadScheduledExecutor();

    public static void startBackgroundGuard(final Context ctx) {
        if (guardStarted) return;
        guardStarted = true;
        bgGuard.scheduleWithFixedDelay(() -> {
            if (!ServerPulseGuard.isAppInForeground()) return;
            enforceAntiDebugAndFrida();
            if (ctx != null && cachedHwid == null) {
                getHardwareBoundHwid(ctx);
            }
            if (ctx != null) {
                String curCert = computeApkCertSha256(ctx);
                if (cachedCertHash.isEmpty()) {
                    cachedCertHash = curCert;
                } else if (!curCert.isEmpty() && !curCert.equals(cachedCertHash)) {
                    runtimeClean = false;
                    NativeGuard.reportHoneypotTripped(true);
                    try { TeleportEngine.stopTeleport(); } catch (Throwable ignored) {}
                    NativeGuard.terminate();
                }
            }
        }, 0, 25, TimeUnit.SECONDS);
    }

    public static int getIntegrityOffset() {
        return runtimeClean ? 0 : 1;
    }

    private static boolean hasActiveTracerPid() {
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.FileReader(StrVault.d(47910, new byte[]{-110,-76,-60,-62,96,-110,-76,-99,-13,70,-49,68,-73,86,39,-125,75})))) {
            String line;
            String prefix = StrVault.d(51611, new byte[]{127,-114,93,-85,-9,18,52,65,125,-53});
            while ((line = br.readLine()) != null) {
                if (line.startsWith(prefix)) {
                    String val = line.substring(prefix.length()).trim();
                    return !val.isEmpty() && !val.equals(StrVault.m(1993795996, new byte[]{-71}));
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean hasInjectedHookInMaps() {
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.FileReader(StrVault.d(18469, new byte[]{46,-26,47,-47,57,-46,14,116,46,-87,58,-111,12,-74,-45})))) {
            String line;
            String m1 = StrVault.d(22262, new byte[]{109,124,65,98,-48,-125,97,114,-41,41,0});
            String m2 = StrVault.d(26055, new byte[]{-19,-103,75,94,88,90,18,-127,96,28,118,-80});
            String m3 = StrVault.d(29848, new byte[]{6,39,45,96,-45,-116,-48,96,7,80});
            String m4 = StrVault.d(33641, new byte[]{122,-125,-46,38,-24,35,-37,-109,64,71,-72,104});
            String m5 = StrVault.d(37434, new byte[]{86,60,43,50,65,109,-52,-22});
            String m6 = StrVault.d(41227, new byte[]{-40,-106,-26,89,-19,40,-8,-82,-5,73,-31});
            String m7 = StrVault.d(45020, new byte[]{65,119,-18,-104,-76,-90,-119});
            while ((line = br.readLine()) != null) {
                String low = line.toLowerCase(Locale.US);
                if (low.contains(m1) || low.contains(m2) || low.contains(m3)
                        || low.contains(m4) || low.contains(m5) || low.contains(m6) || low.contains(m7)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static void enforceAntiDebugAndFrida() {
        try {
            boolean activeThreat = Debug.isDebuggerConnected() || Debug.waitingForDebugger()
                    || hasActiveTracerPid() || hasInjectedHookInMaps();
            if (activeThreat || NativeGuard.checkHoneypotsTripped()) {
                runtimeClean = false;
                NativeGuard.reportHoneypotTripped(true);
                try { TeleportEngine.stopTeleport(); } catch (Throwable ignored) {}
                if (activeThreat) {
                    NativeGuard.terminate();
                }
            }
            int mask = NativeGuard.getLockMask();
            if (mask > 0 && ((mask & 128) == 0 || (mask & 256) == 0)) {
                runtimeClean = false;
                NativeGuard.reportHoneypotTripped(true);
                try { TeleportEngine.stopTeleport(); } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    public static void setVerifiedHwid(Context ctx, String hwid) {
        if (hwid == null || hwid.trim().isEmpty()) return;
        cachedHwid = hwid.trim().toLowerCase(Locale.US);
        if (ctx != null) {
            ctx.getSharedPreferences(StrVault.d(35552, new byte[]{32,-57,115,-104,40,51,-64,54,111,-93,29,119,-73,35,-83,26,-78,-102,31,61,62}), Context.MODE_PRIVATE)
                    .edit()
                    .putString(StrVault.d(39135, new byte[]{98,-86,-25,30,72,-69,12,45,-52,-121,3,-31,122,88,67,92,86,112}), cachedHwid)
                    .apply();
        }
    }

    public static String getHardwareBoundHwid(Context ctx) {
        if (cachedHwid != null && !cachedHwid.isEmpty()) {
            return cachedHwid;
        }
        if (ctx != null) {
            String bound = ctx.getSharedPreferences(StrVault.d(42718, new byte[]{-76,43,47,-38,-67,-96,-103,-18,-88,-69,-4,-97,13,82,-98,-5,108,-50,-127,86,-125}), Context.MODE_PRIVATE)
                    .getString(StrVault.d(46301, new byte[]{17,-31,90,65,96,84,-126,122,22,65,-52,-7,39,-60,-128,121,-13,76}), "");
            if (bound != null && bound.length() >= 8) {
                cachedHwid = bound.trim().toLowerCase(Locale.US);
                return cachedHwid;
            }
            try {
                String aid = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ANDROID_ID);
                if (aid != null && aid.length() >= 8) {
                    cachedHwid = aid.trim().toLowerCase(Locale.US);
                    return cachedHwid;
                }
            } catch (Throwable ignored) {}
        }

        try {
            UUID wUuid = new UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L);
            MediaDrm drm = new MediaDrm(wUuid);
            byte[] drmId = drm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) drm.close();
            else drm.release();
            if (drmId != null && drmId.length > 0) {
                byte[] digest = signWithTeeHmac(drmId);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(8, digest.length); i++) {
                    sb.append(String.format(StrVault.d(49884, new byte[]{-39,-117,-61,-117}), digest[i]));
                }
                cachedHwid = sb.toString();
                return cachedHwid;
            }
        } catch (Throwable ignored) {}

        cachedHwid = StrVault.d(53467, new byte[]{51,-15,25,-69,68,-18,-13,39,60,-91,-15});
        return cachedHwid;
    }

    public static String getApkSignatureHash(Context ctx) {
        if (!cachedCertHash.isEmpty()) return cachedCertHash;
        cachedCertHash = computeApkCertSha256(ctx);
        return cachedCertHash;
    }

    @SuppressWarnings("deprecation")
    private static String computeApkCertSha256(Context ctx) {
        if (ctx == null) return "";
        try {
            PackageManager pm = ctx.getPackageManager();
            String pkg = ctx.getPackageName();
            byte[] certBytes = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi.signingInfo != null) {
                    Signature[] sigs = pi.signingInfo.hasMultipleSigners()
                            ? pi.signingInfo.getApkContentsSigners()
                            : pi.signingInfo.getSigningCertificateHistory();
                    if (sigs == null || sigs.length == 0) {
                        sigs = pi.signingInfo.getApkContentsSigners();
                    }
                    if (sigs != null && sigs.length > 0) certBytes = sigs[0].toByteArray();
                }
            } else {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
                if (pi.signatures != null && pi.signatures.length > 0) {
                    certBytes = pi.signatures[0].toByteArray();
                }
            }
            if (certBytes != null) {
                MessageDigest md = MessageDigest.getInstance(StrVault.d(57050, new byte[]{-29,24,119,120,-35,-6,86}));
                byte[] d = md.digest(certBytes);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 8; i++) sb.append(String.format(StrVault.d(60633, new byte[]{20,31,56,112}), d[i]));
                return sb.toString();
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static byte[] signWithTeeHmac(byte[] data) throws Exception {
        KeyStore ks = KeyStore.getInstance(StrVault.d(6216, new byte[]{-101,75,-113,12,20,-87,77,-34,117,20,-67,-46,51,20,-73}));
        ks.load(null);
        String hmacAlias = StrVault.d(9799, new byte[]{-118,99,46,89,71,2,-70,71,17,-70,-84,-93,73,39,79,56,20,16,-96});
        SecretKey hmacKey;
        if (!ks.containsAlias(hmacAlias)) {
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, StrVault.d(13382, new byte[]{-121,56,-128,75,-43,-100,20,58,-94,4,93,114,73,21,106}));
            kg.init(new KeyGenParameterSpec.Builder(hmacAlias, KeyProperties.PURPOSE_SIGN).build());
            hmacKey = kg.generateKey();
        } else {
            hmacKey = ((KeyStore.SecretKeyEntry) ks.getEntry(hmacAlias, null)).getSecretKey();
        }
        Mac mac = Mac.getInstance(StrVault.d(16965, new byte[]{-89,-96,-39,-126,-63,123,119,12,-107,84}));
        mac.init(hmacKey);
        return mac.doFinal(data);
    }

    private static SecretKey openTeeAesVaultKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(StrVault.d(20548, new byte[]{98,-38,92,-9,73,47,49,37,-36,11,-92,-78,-72,-44,34}));
        ks.load(null);
        String aesAlias = StrVault.d(24131, new byte[]{96,-17,-122,-116,-9,48,-42,-3,0,-13,51,103,-69,-31,-98,35,16,-51,59});
        if (!ks.containsAlias(aesAlias)) {
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, StrVault.d(27714, new byte[]{-58,67,-56,5,102,70,48,37,-67,50,105,18,-126,50,-111}));
            kg.init(new KeyGenParameterSpec.Builder(
                    aesAlias,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
            return kg.generateKey();
        }
        return ((KeyStore.SecretKeyEntry) ks.getEntry(aesAlias, null)).getSecretKey();
    }

    public static void putSecurePref(Context ctx, String slotName, String value) {
        if (ctx == null || value == null) return;
        try {
            SecretKey secretKey = openTeeAesVaultKey();
            Cipher cipher = Cipher.getInstance(StrVault.d(31297, new byte[]{67,63,15,-23,112,19,104,-126,53,70,31,-103,-29,-14,25,122,35}));
            cipher.init(Cipher.ENCRYPT_MODE, secretKey);
            byte[] iv = cipher.getIV();
            byte[] enc = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            String combined = Base64.encodeToString(iv, Base64.NO_WRAP) + StrVault.k(326937470, 1120766304, new byte[]{3}) + Base64.encodeToString(enc, Base64.NO_WRAP);
            ctx.getSharedPreferences(StrVault.d(34880, new byte[]{-46,44,-18,-85,-59,73,-125,19,-31,20,127,40,-84,-32,-66,-26,-45}), Context.MODE_PRIVATE)
                    .edit().putString(sha256Hex(slotName), combined).apply();
        } catch (Throwable ignored) {}
    }

    public static String getSecurePref(Context ctx, String slotName) {
        if (ctx == null) return "";
        try {
            String raw = ctx.getSharedPreferences(StrVault.d(38463, new byte[]{39,-30,-53,-66,59,111,-19,14,-83,124,126,14,73,-14,-62,51,-120}), Context.MODE_PRIVATE)
                    .getString(sha256Hex(slotName), "");
            if (raw == null || !raw.contains(StrVault.m(690249400, new byte[]{43}))) return "";
            String[] parts = raw.split(StrVault.m(384003646, new byte[]{-54}), 2);
            byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
            byte[] enc = Base64.decode(parts[1], Base64.NO_WRAP);
            SecretKey secretKey = openTeeAesVaultKey();
            Cipher cipher = Cipher.getInstance(StrVault.d(42046, new byte[]{-9,-43,-88,-95,90,97,98,72,113,-58,14,-61,-59,-63,29,63,-100}));
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(enc), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    public static void issueVerifiedSessionToken(final Context ctx, final String licenseKey) {
        if (licenseKey == null || licenseKey.trim().length() < 5) return;
        final String clean = licenseKey.trim().toUpperCase(Locale.US);
        cachedVerifiedKey = clean;
        bgGuard.execute(() -> {
            try {
                startBackgroundGuard(ctx);
                putSecurePref(ctx, StrVault.d(45629, new byte[]{-22,-83,61,-75,-68,-112,77,88,52,120,-68,-41,15,-110,-48}), clean);
            } catch (Throwable ignored) {}
        });
    }

    public static boolean isSessionCryptographicallyValid(Context ctx) {
        return NativeGuard.isIntegrityOk() && NativeGuard.isSessionActive() && getVerifiedKey(ctx).length() >= 5 && runtimeClean;
    }

    public static String getVerifiedKey(Context ctx) {
        if (cachedVerifiedKey != null && cachedVerifiedKey.length() >= 5) return cachedVerifiedKey;
        if (ctx != null) {
            String k = getSecurePref(ctx, StrVault.d(49212, new byte[]{-91,96,-121,-45,-48,-50,-110,25,-67,-11,-48,69,-70,58,-1}));
            if (k != null && k.length() >= 5) {
                cachedVerifiedKey = k;
                return k;
            }
        }
        return cachedVerifiedKey != null ? cachedVerifiedKey : "";
    }

    public static void clearSessionToken(Context ctx) {
        cachedVerifiedKey = "";
        if (ctx != null) {
            ctx.getSharedPreferences(StrVault.d(52795, new byte[]{16,-15,-101,37,-76,-107,46,87,6,-66,39,-2,-28,31,117,-90,63}), Context.MODE_PRIVATE).edit().clear().apply();
        }
    }


    private static String sha256Hex(String in) throws Exception {
        MessageDigest md = MessageDigest.getInstance(StrVault.d(56378, new byte[]{-29,11,118,-91,78,-56,-34}));
        byte[] d = md.digest(in.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format(StrVault.d(59961, new byte[]{39,-73,119,-107}), b));
        return sb.toString();
    }
}
