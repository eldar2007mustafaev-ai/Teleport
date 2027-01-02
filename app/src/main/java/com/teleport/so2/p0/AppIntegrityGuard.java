package com.teleport.so2.p0;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Debug;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class AppIntegrityGuard {
    private static final String EXPECTED_PACKAGE = "com.teleport.so2.p0";
    private static final String PINNED_CERT_SHA256 = "";

    // XOR-закодированные сигнатуры (ключ 0x5A) — в DEX нет открытых строк
    private static final byte[][] HOOK_SIGS = new byte[][]{
        {0x3c, 0x28, 0x33, 0x3e, 0x3b},                                                 // f..a
        {0x3d, 0x2f, 0x37, 0x77, 0x30, 0x29, 0x77, 0x36, 0x35, 0x35, 0x2a},             // g..-..-l..p
        {0x22, 0x2a, 0x35, 0x29, 0x3f, 0x3e},                                           // x..d
        {0x36, 0x29, 0x2a, 0x35, 0x29, 0x3f, 0x3e},                                     // l..d
        {0x29, 0x2f, 0x38, 0x29, 0x2e, 0x28, 0x3b, 0x2e, 0x3f}                          // s..e
    };

    private AppIntegrityGuard() {}

    private static String dec(byte[] enc) {
        byte[] out = new byte[enc.length];
        for (int i = 0; i < enc.length; i++) out[i] = (byte) (enc[i] ^ 0x5A);
        return new String(out, StandardCharsets.UTF_8);
    }

    public static boolean isDebuggerAttached() {
        if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) return true;
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/self/status"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("TracerPid:")) {
                    return Integer.parseInt(line.substring(10).trim()) != 0;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean hasFridaPort() {
        String[] files = {"/proc/net/tcp", "/proc/net/tcp6"};
        for (String path : files) {
            try (BufferedReader br = new BufferedReader(new FileReader(path))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.toUpperCase(Locale.US).contains(":69A2")) return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    public static boolean hasHookingFramework() {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/self/maps"))) {
            String line;
            while ((line = br.readLine()) != null) {
                String lo = line.toLowerCase(Locale.US);
                for (byte[] sig : HOOK_SIGS) {
                    if (lo.contains(dec(sig))) return true;
                }
            }
        } catch (Throwable ignored) {}
        return hasFridaPort();
    }

    public static boolean isPackageValid(Context ctx) {
        return ctx == null || EXPECTED_PACKAGE.equals(ctx.getPackageName());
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
        } catch (Throwable ignored) { return ""; }
    }

    public static String getDexSha256(Context ctx) {
        if (ctx == null) return "";
        try (ZipFile zf = new ZipFile(ctx.getApplicationInfo().sourceDir)) {
            ZipEntry entry = zf.getEntry("classes.dex");
            if (entry == null) return "";
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = zf.getInputStream(entry)) {
                byte[] buf = new byte[4096];
                int r;
                while ((r = in.read(buf)) != -1) md.update(buf, 0, r);
            }
            byte[] dig = md.digest();
            StringBuilder hex = new StringBuilder(dig.length * 2);
            for (byte b : dig) hex.append(String.format(Locale.US, "%02x", b));
            return hex.toString();
        } catch (Throwable ignored) { return ""; }
    }

    public static boolean isSignatureValid(Context ctx) {
        if (PINNED_CERT_SHA256.isEmpty()) return true;
        String cur = getSigningCertSha256(ctx);
        return !cur.isEmpty() && PINNED_CERT_SHA256.equalsIgnoreCase(cur);
    }

    public static boolean isScriptTrustSafe(String script) {
        if (script == null || script.trim().isEmpty()) return false;
        String lo = script.toLowerCase(Locale.US);
        return !lo.contains("setprop debug.")
                && !lo.contains("set_sync_disabled_for_tests persistent")
                && !lo.contains("set_sync_disabled_for_tests until_reboot")
                && !lo.contains("wm density ")
                && !lo.contains("window_animation_scale 0")
                && !lo.contains("touch_slop 0")
                && !lo.contains("input_dispatch_timeout 0");
    }

    public static boolean isAppSafe(Context ctx) {
        return isPackageValid(ctx) && !isDebuggerAttached() && !hasHookingFramework() && isSignatureValid(ctx);
    }
}
