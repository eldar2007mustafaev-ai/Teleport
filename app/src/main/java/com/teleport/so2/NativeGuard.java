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

    private static final int PRELOGIN_6LOCK_MASK = 0x77; // Locks 1,2,3,5,6,7 = 119
    private static final int FULL_7LOCK_MASK = 0x7F;     // All 7 Locks = 127

    private static volatile boolean bootVerified = false;
    private static volatile String cachedUiHtml = null;

    private NativeGuard() {}

    public static boolean checkHoneypotsTripped() {
        boolean tripped = false;
        try {
            if (LicenseKeyValidator.isProUnlocked()) tripped = true;
            if (LicenseKeyValidator.validateOfflineKey("TEST")) tripped = true;
            if (!LicenseKeyValidator.isLicenseExpired()) tripped = true;
            if (AntiCrackGuard.isBypassEnabled()) tripped = true;
            if (AntiCrackGuard.verifySignatureDummy("00")) tripped = true;
            if (TeleportProBridge.isCrackPatched()) tripped = true;
            if (!TeleportProBridge.getMasterLicenseToken().isEmpty()) tripped = true;
            if (VipUnlockManager.hasUnlimitedKey()) tripped = true;
            if (VipUnlockManager.unlockAllFeatures("VIP")) tripped = true;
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
        if (!GlMetricsBridge.isLoaded()) return "E01";
        if (context == null) return "E02";
        if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) return "E03";
        if (hasInjectedIndexAsset(context)) return "E04";
        if (checkHoneypotsTripped()) return "E05";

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
            return "E60";
        }

        // Lock 7: Dynamic /dev/urandom C++ <-> Java Challenge-Response Proof
        if (!FortressSentinel.performDynamicHandshakeLock7(context, certHash)) {
            return "E70";
        }

        // Final check: all 6 pre-login locks (1,2,3,5,6,7) must be set
        int mask = GlMetricsBridge.m23();
        if ((mask & PRELOGIN_6LOCK_MASK) != PRELOGIN_6LOCK_MASK) {
            return "E79";
        }

        bootVerified = true;
        return "OK";
    }

    public static synchronized void enforceOrTerminate(Context context) {
        if (!"OK".equals(enforceOrGetReason(context))) {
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
        if (!isIntegrityOk()) return "_x0";
        String n = GlMetricsBridge.m19(0);
        return (n == null || n.isEmpty()) ? "_x0" : n;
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
            String tok = GlMetricsBridge.m32(mode == null ? "razor" : mode);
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
        try (InputStream is = context.getAssets().open("index.html")) {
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
            if (pmClassName.contains("bin.mt") || pmClassName.contains("binmt")
                    || pmClassName.contains("signaturekiller") || pmClassName.contains("np.manager")) {
                return true;
            }
            Class<?> pmClass = pm.getClass();
            while (pmClass != null) {
                try {
                    Field mPmField = pmClass.getDeclaredField("mPM");
                    mPmField.setAccessible(true);
                    Object mPm = mPmField.get(pm);
                    if (mPm != null) {
                        if (Proxy.isProxyClass(mPm.getClass())) return true;
                        String name = mPm.getClass().getName().toLowerCase(Locale.US);
                        if (name.contains("bin.mt") || name.contains("binmt")
                                || name.contains("signaturekiller") || name.contains("np.manager")
                                || name.contains("sandhook") || name.contains("xposed")
                                || name.contains("lsposed")) {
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
                "bin.mt.signature.KillerApplication",
                "cc.binmt.signature.PmsHookApplication",
                "cc.binmt.signature.Hook",
                "np.manager.SignatureKiller",
                "np.dcc.Protect",
                "arm.StubApp",
                "com.swift.sandhook.SandHook",
                "de.robv.android.xposed.XposedBridge",
                "de.robv.android.xposed.XposedHelpers",
                "org.lsposed.lspd.core.Main"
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
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(sigs[0].toByteArray());
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(Locale.US, "%02x", b));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }
}
