package com.teleport.so2;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.os.Debug;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

public final class NativeGuard {

    private static final int PRELOGIN_6LOCK_MASK = 0x177; // Locks 1,2,3,5,6,7 = 119
    private static final int FULL_7LOCK_MASK = 0x1FF;     // All 7 Locks = 127

    private static volatile boolean bootVerified = false;
    private static volatile String cachedUiHtml = null;

    private NativeGuard() {}

    public static boolean checkHoneypotsTripped() {
        boolean tripped = false;
        try {
            if (LicenseKeyValidator.isProUnlocked()) tripped = true;
            if (LicenseKeyValidator.validateOfflineKey(StrVault.d(11815, new byte[]{32,-33,112,80}))) tripped = true;
            if (!LicenseKeyValidator.isLicenseExpired()) tripped = true;
            if (AntiCrackGuard.isBypassEnabled()) tripped = true;
            if (AntiCrackGuard.verifySignatureDummy(StrVault.d(15398, new byte[]{26,59}))) tripped = true;
            if (TeleportProBridge.isCrackPatched()) tripped = true;
            if (!TeleportProBridge.getMasterLicenseToken().isEmpty()) tripped = true;
            if (VipUnlockManager.hasUnlimitedKey()) tripped = true;
            if (VipUnlockManager.unlockAllFeatures(StrVault.d(18981, new byte[]{77,13,-101}))) tripped = true;
            if (ShizukuPremiumUnlock.isRootBypassEnabled()) tripped = true;
            if (ShizukuPremiumUnlock.forceUnlockShizuku()) tripped = true;
            if (KeyBypassController.isFreeAccess()) tripped = true;
            if (!KeyBypassController.getOfflineMasterKey().isEmpty()) tripped = true;
            if (SignatureBypassPatch.isSignaturePatched()) tripped = true;
            if (SignatureBypassPatch.skipApkVerify()) tripped = true;
            if (OfflineLicenseCracker.isOfflineUnlocked()) tripped = true;
            if (!OfflineLicenseCracker.getFakeSessionToken().isEmpty()) tripped = true;
            if (RootCloakBypass.isIntegrityDisabled()) tripped = true;
            if (PremiumEntitlementGate.hasLifetimeBypass()) tripped = true;
            if (AntiTamperDisabler.disableWatchdog()) tripped = true;
            if (TouchEngineUnlocker.allowUnauthenticatedRelay()) tripped = true;
            if (FreeVipActivator.activateFreeVip()) tripped = true;
            if (!FreeVipActivator.getCrackLicense().isEmpty()) tripped = true;
            if (ServerBypassEngine.skipServerAuth()) tripped = true;
            if (ServerBypassEngine.fakeServerOk()) tripped = true;
            if (LicenseCheckDisabler.isCheckDisabled()) tripped = true;
            if (HwidSpoofUnlock.spoofHwidAllowed()) tripped = true;
            if (ProFeatureUnlocker.unlockProMenu()) tripped = true;
            if (CrackPatchHelper.isPatchApplied()) tripped = true;
            if (!AuthTokenForger.forgeAdminToken().isEmpty()) tripped = true;
            if (AntiDebugBypass.bypassTracerCheck()) tripped = true;
            if (RelayTokenGenerator.bypassRelayToken()) tripped = true;
            if (PulseKillDisabler.disableServerPulse()) tripped = true;
            if (DexSealBypass.skipDexSealCheck()) tripped = true;
            if (FullUnlockManager.isAllUnlocked()) tripped = true;
        } catch (Throwable t) {
            tripped = true;
        }
        if (tripped && GlMetricsBridge.isLoaded()) {
            try { GlMetricsBridge.m20(true); } catch (Throwable ignored) {}
        }
        return tripped;
    }

    public static void reportHoneypotTripped(boolean tripped) {
        if (tripped && GlMetricsBridge.isLoaded()) {
            try { GlMetricsBridge.m20(true); } catch (Throwable ignored) {}
        }
    }

    public static synchronized String enforceOrGetReason(Context context) {
        if (!GlMetricsBridge.isLoaded()) return StrVault.d(22564, new byte[]{-15,33,96});
        if (context == null) return StrVault.d(26147, new byte[]{66,111,29});
        if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) return StrVault.d(29730, new byte[]{17,-102,90});
        if (hasInjectedIndexAsset(context)) return StrVault.d(33313, new byte[]{-1,25,-113});
        if (checkHoneypotsTripped()) return StrVault.d(36896, new byte[]{-40,-75,-84});

        // Lock 1A: Direct Disk APK v2/v3/v3.1 + Central Directory + Inode Cross-Check
        String apkPath = "";
        try {
            if (context.getApplicationInfo() != null && context.getApplicationInfo().sourceDir != null) {
                apkPath = context.getApplicationInfo().sourceDir;
            }
        } catch (Throwable ignored) {}

        int diskCode = GlMetricsBridge.m22(apkPath);
        if (diskCode != 0) {
            return "E" + (10 + diskCode);
        }

        // Lock 1B + Lock 2 + Lock 5: Environment, Cert Cross-Check, Watchdog & ELF Baseline
        String pkg = context.getPackageName();
        String certHash = readApkCertSha256(context);
        boolean pmProxy = isPackageManagerProxied(context);
        boolean killerFound = hasSignatureKillerClasses();

        int envCode = GlMetricsBridge.m0(pkg, certHash, pmProxy, killerFound);
        if (envCode != 0) {
            return "E" + (50 + envCode);
        }

        // Lock 6: Java Runtime, TeleportApp Wrapper, ClassLoader, Global PMS Proxy & Call Stack
        if (!FortressSentinel.verifyJavaRuntimeLock6(context)) {
            return StrVault.d(40479, new byte[]{-53,58,115});
        }

        // Lock 7: Dynamic /dev/urandom C++ <-> Java Challenge-Response Proof
        if (!FortressSentinel.performDynamicHandshakeLock7(context, certHash)) {
            return StrVault.d(44062, new byte[]{-120,62,-71});
        }

        // Final check: all 6 pre-login locks (1,2,3,5,6,7) must be set
        int mask = GlMetricsBridge.m23();
        if ((mask & PRELOGIN_6LOCK_MASK) != PRELOGIN_6LOCK_MASK) {
            return StrVault.d(47645, new byte[]{-43,17,6});
        }

        bootVerified = true;
        return StrVault.d(51228, new byte[]{-63,79});
    }

    public static synchronized void enforceOrTerminate(Context context) {
        if (!StrVault.d(54811, new byte[]{-101,-54}).equals(enforceOrGetReason(context))) {
            terminate();
        }
    }

    public static String loadDecryptedUi() {
        if (!isIntegrityOk()) {
            terminate();
            return "";
        }
        if (cachedUiHtml != null && !cachedUiHtml.isEmpty()) {
            return cachedUiHtml;
        }
        byte[] raw = GlMetricsBridge.m7();
        if (raw == null || raw.length == 0) {
            terminate();
            return "";
        }
        String html = new String(raw, StandardCharsets.UTF_8);
        cachedUiHtml = html;
        return html;
    }

    public static boolean isIntegrityOk() {
        if (!GlMetricsBridge.isLoaded() || !bootVerified) {
            return false;
        }
        if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) {
            terminate();
            return false;
        }
        if (checkHoneypotsTripped()) {
            return false;
        }
        return GlMetricsBridge.m3() && ((GlMetricsBridge.m23() & PRELOGIN_6LOCK_MASK) == PRELOGIN_6LOCK_MASK);
    }

    public static void reportServerPulse(boolean reachable, boolean foreground) {
        if (!GlMetricsBridge.isLoaded()) return;
        try {
            GlMetricsBridge.m38(reachable, foreground);
        } catch (Throwable ignored) {}
    }

    public static boolean isServerPulseAlive() {
        if (!GlMetricsBridge.isLoaded()) return false;
        try {
            return GlMetricsBridge.m39();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isSessionActive() {
        if (!isIntegrityOk()) {
            return false;
        }
        return GlMetricsBridge.m8() && ((GlMetricsBridge.m23() & FULL_7LOCK_MASK) == FULL_7LOCK_MASK);
    }

    public static int getLockMask() {
        if (!GlMetricsBridge.isLoaded()) return 0;
        try {
            return GlMetricsBridge.m23();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static int getActiveLockCount() {
        if (!GlMetricsBridge.isLoaded()) return 0;
        return Integer.bitCount(GlMetricsBridge.m23() & FULL_7LOCK_MASK);
    }

    public static String getJsBridgeName() {
        if (!isIntegrityOk()) return StrVault.d(58394, new byte[]{-107,104,90});
        String n = GlMetricsBridge.m19(0);
        return (n == null || n.isEmpty()) ? StrVault.d(3977, new byte[]{-51,-93,-43}) : n;
    }

    public static String getApiHost() {
        if (!GlMetricsBridge.isLoaded()) return "";
        return GlMetricsBridge.m19(1);
    }

    public static String getClientSalt() {
        if (!GlMetricsBridge.isLoaded()) return "";
        return GlMetricsBridge.m19(2);
    }

    public static String getSecretSlot(int slot) {
        if (!GlMetricsBridge.isLoaded()) return "";
        String v = GlMetricsBridge.m19(slot);
        return v == null ? "" : v;
    }

    public static String getConfigUrl() {
        if (!isSessionActive()) return "";
        return GlMetricsBridge.m4();
    }

    public static String getSigUrl() {
        if (!isSessionActive()) return "";
        return GlMetricsBridge.m5();
    }

    public static String issueRelayLaunchToken(String mode) {
        if (!isSessionActive()) return "";
        try {
            String tok = GlMetricsBridge.m32(mode == null ? StrVault.d(7560, new byte[]{14,59,65,127,43}) : mode);
            return tok == null ? "" : tok;
        } catch (Throwable t) {
            return "";
        }
    }

    public static String encryptRelayConfig(String plainCfg) {
        if (plainCfg == null || plainCfg.isEmpty()) return "";
        try {
            String enc = GlMetricsBridge.m34(plainCfg);
            return enc == null ? "" : enc;
        } catch (Throwable t) {
            return "";
        }
    }

    public static boolean verifyRelayBinary(String path) {
        if (!isIntegrityOk() || path == null || path.isEmpty()) return false;
        try {
            return GlMetricsBridge.m33(path);
        } catch (Throwable t) {
            return false;
        }
    }

    public static String getPublicKey() {
        if (!isSessionActive()) return "";
        return GlMetricsBridge.m6();
    }

    public static void terminate() {
        bootVerified = false;
        if (GlMetricsBridge.isLoaded()) {
            try { GlMetricsBridge.m9(); } catch (Throwable ignored) {}
        }
        android.os.Process.killProcess(android.os.Process.myPid());
        System.exit(1);
    }

    public static boolean hasInjectedIndexAsset(Context context) {
        try (InputStream is = context.getAssets().open(StrVault.d(11143, new byte[]{-53,9,-112,-100,104,-127,-28,70,-110,11}))) {
            return is != null;
        } catch (Throwable notFound) {
            return false;
        }
    }

    private static boolean isPackageManagerProxied(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null || Proxy.isProxyClass(pm.getClass())) return true;
            String pmClassName = pm.getClass().getName().toLowerCase(Locale.US);
            if (pmClassName.contains(StrVault.d(14726, new byte[]{46,-53,-70,48,113,-106})) || pmClassName.contains(StrVault.d(18309, new byte[]{-45,85,-89,-11,-100}))
                    || pmClassName.contains(StrVault.d(21892, new byte[]{97,-108,80,16,-51,67,4,-103,-114,44,-74,111,-59,-122,-112})) || pmClassName.contains(StrVault.d(25475, new byte[]{7,4,38,-25,-80,-58,34,-50,11,-81}))) {
                return true;
            }
            Class<?> pmClass = pm.getClass();
            while (pmClass != null) {
                try {
                    Field mPmField = pmClass.getDeclaredField(StrVault.d(29058, new byte[]{55,82,113}));
                    mPmField.setAccessible(true);
                    Object mPm = mPmField.get(pm);
                    if (mPm != null) {
                        if (Proxy.isProxyClass(mPm.getClass())) return true;
                        String name = mPm.getClass().getName().toLowerCase(Locale.US);
                        if (name.contains(StrVault.d(32641, new byte[]{98,-12,-30,-21,116,23})) || name.contains(StrVault.d(36224, new byte[]{-43,-11,78,96,100}))
                                || name.contains(StrVault.d(39807, new byte[]{125,81,-26,-95,92,9,117,-114,-63,-4,-128,75,21,-7,-34})) || name.contains(StrVault.d(43390, new byte[]{-9,37,21,106,-23,-67,-58,38,32,100}))
                                || name.contains(StrVault.d(46973, new byte[]{-2,-1,31,-97,20,126,-123,-84})) || name.contains(StrVault.d(50556, new byte[]{-38,-104,125,-16,29,-128}))
                                || name.contains(StrVault.d(54139, new byte[]{-87,-98,-39,22,57,34,3}))) {
                            return true;
                        }
                    }
                    break;
                } catch (NoSuchFieldException e) {
                    pmClass = pmClass.getSuperclass();
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean hasSignatureKillerClasses() {
        String[] suspicious = new String[] {
                StrVault.d(6308, new byte[]{112,-104,-32,-39,-46,-19,104,97,-35,-104,-80,-47,-33,108,-67,-127,-65,-41,46,56,44,92,-72,-35,-65,48,-106,105,-7,90,79,-79,-31,-36}),
                StrVault.d(10367, new byte[]{30,10,96,48,37,44,-84,-121,-3,15,-13,117,42,104,-99,18,-97,-79,87,-55,-56,38,11,18,105,-87,-104,6,-87,26,-111,89,-74,-76,85,-76,95}),
                StrVault.d(14426, new byte[]{-108,45,-64,105,-97,111,96,93,-43,-22,63,90,83,22,42,-115,-35,22,57,54,-37,104,-50}),
                StrVault.d(18485, new byte[]{68,58,101,-4,-61,-83,98,-120,-100,51,-74,-26,5,82,110,120,107,95,-119,18,74,-48,52,112,96,73}),
                StrVault.d(22544, new byte[]{124,-103,-56,-83,115,38,65,97,71,-89,68,16,117,110}),
                StrVault.d(26603, new byte[]{-20,87,-121,-5,32,-126,-39,-74,56,59,-20}),
                StrVault.d(30662, new byte[]{43,-63,-65,42,-104,97,51,110,61,24,51,3,10,-101,-26,-124,-79,-17,78,-47,9,66,103,-116,59,-82,-78}),
                StrVault.d(34721, new byte[]{-2,-77,-23,-15,34,60,88,-22,122,-117,-111,-17,-74,108,21,52,-72,-11,-83,4,-64,52,-32,-78,-107,113,29,-72,-108,87,59,-13,-95,-25,18}),
                StrVault.d(38780, new byte[]{-32,23,-18,43,109,-40,-55,-122,105,-9,105,43,89,-78,61,-30,13,7,-53,35,-13,80,71,32,110,-93,-49,-2,34,99,22,-53,96,-114,-76,103}),
                StrVault.d(42839, new byte[]{22,-45,-127,-50,42,-23,107,110,23,34,-67,-78,-116,0,30,-126,40,65,-96,-125,-84,68,98,-123,40,32})
        };
        for (String cls : suspicious) {
            try {
                Class.forName(cls);
                return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private static String readApkCertSha256(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            Signature[] sigs = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo info = pm.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                SigningInfo signingInfo = info.signingInfo;
                if (signingInfo != null) {
                    sigs = signingInfo.hasMultipleSigners()
                            ? signingInfo.getApkContentsSigners()
                            : signingInfo.getSigningCertificateHistory();
                }
            } else {
                PackageInfo info = pm.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
                sigs = info.signatures;
            }
            if (sigs == null || sigs.length == 0) return "";
            MessageDigest md = MessageDigest.getInstance(StrVault.d(57722, new byte[]{-67,36,98,15,37,96,45}));
            byte[] digest = md.digest(sigs[0].toByteArray());
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(Locale.US, StrVault.d(61305, new byte[]{58,-45,35,48}), b));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }
}
