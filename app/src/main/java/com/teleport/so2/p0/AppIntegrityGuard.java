package com.teleport.so2.p0;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Debug;
import java.io.BufferedReader;
import java.io.FileReader;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Защита самого приложения Teleport:
 * - анти-отладчик (JDWP + TracerPid)
 * - детект фреймворков хукинга (Frida / Xposed / LSPosed) в /proc/self/maps
 * - проверка SHA-256 сертификата подписи APK (анти-репак)
 * - санитайзер .sh перед запуском (гарантирует отсутствие грязных команд)
 */
public final class AppIntegrityGuard {
    // После финального релиза впиши сюда SHA-256 своего релизного ключа (пусто = проверка без блокировки)
    private static final String PINNED_CERT_SHA256 = "";

    private AppIntegrityGuard() {}

    public static boolean isDebuggerAttached() {
        if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) return true;
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/self/status"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("TracerPid:")) {
                    int pid = Integer.parseInt(line.substring(10).trim());
                    return pid != 0;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean hasHookingFramework() {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/self/maps"))) {
            String line;
            while ((line = br.readLine()) != null) {
                String lo = line.toLowerCase(Locale.US);
                if (lo.contains("frida") || lo.contains("gum-js-loop")
                        || lo.contains("xposed") || lo.contains("lsposed")
                        || lo.contains("substrate")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    @SuppressWarnings("deprecation")
    public static String getSigningCertSha256(Context ctx) {
        if (ctx == null) return "";
        try {
            PackageManager pm = ctx.getPackageManager();
            String pkg = ctx.getPackageName();
            Signature[] sigs = null;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi.signingInfo != null) {
                    sigs = pi.signingInfo.hasMultipleSigners()
                            ? pi.signingInfo.getApkContentsSigners()
                            : pi.signingInfo.getSigningCertificateHistory();
                }
            } else {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
                sigs = pi.signatures;
            }
            if (sigs == null || sigs.length == 0) return "";
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(sigs[0].toByteArray());
            StringBuilder hex = new StringBuilder(dig.length * 2);
            for (byte b : dig) hex.append(String.format(Locale.US, "%02x", b));
            return hex.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean isSignatureValid(Context ctx) {
        if (PINNED_CERT_SHA256.isEmpty()) return true;
        String cur = getSigningCertSha256(ctx);
        return !cur.isEmpty() && PINNED_CERT_SHA256.equalsIgnoreCase(cur);
    }

    public static boolean isScriptTrustSafe(String script) {
        if (script == null || script.trim().isEmpty()) return false;
        String lo = script.toLowerCase(Locale.US);
        // Жёсткий запрет на любые команды, которые ломают экран или роняют траст
        return !lo.contains("setprop debug.")
                && !lo.contains("set_sync_disabled_for_tests persistent")
                && !lo.contains("set_sync_disabled_for_tests until_reboot")
                && !lo.contains("wm density ")
                && !lo.contains("window_animation_scale 0")
                && !lo.contains("touch_slop 0")
                && !lo.contains("input_dispatch_timeout 0");
    }

    public static boolean isAppSafe(Context ctx) {
        return !isDebuggerAttached() && !hasHookingFramework() && isSignatureValid(ctx);
    }
}
