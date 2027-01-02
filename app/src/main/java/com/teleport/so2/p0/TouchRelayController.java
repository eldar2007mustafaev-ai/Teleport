package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class TouchRelayController {
    /** Safe input mode: the relay grabs the physical touchscreen and can
     * interfere with game buttons on OEM kernels. */
    private static final boolean TOUCH_RELAY_ENABLED = false;
    private static volatile boolean sUserRelayEnabled = false;
    private static volatile boolean sPresetAllowsRelay = true;
    private static volatile boolean sGyroNeedsRelay = false;
    public static void setGyroNeedsRelay(boolean needed) { sGyroNeedsRelay = needed; }
    public static boolean isGyroNeedsRelay() { return sGyroNeedsRelay; }
    public static void setUserRelayEnabled(boolean enabled) { if (true) return; sUserRelayEnabled = enabled; }
    public static boolean isUserRelayEnabled() { if (true) return false; return sUserRelayEnabled; }
    public static void setPresetAllowsRelay(boolean allowed) { sPresetAllowsRelay = allowed; }

    private static final String TMP_BIN     = StrVault.d(38144, new byte[]{-30,104,7,69,100,86,-48,71,-91,-96,-98,108,-71,76,-26,-16,109,-63,23,34,34,-13,-107,-118,71,20,1,-59});
    private static final String TMP_NEW     = StrVault.d(38173, new byte[]{26,-7,-25,-93,50,-86,-119,-78,-40,108,52,40,-49,-60,-37,49,-58,-46,-54,92,95,-73,75,92,14,-78,-126,-119,-115,-122,-69,0});
    private static final String TMP_PID     = StrVault.d(38202, new byte[]{-90,-62,-105,53,116,-85,95,-19,3,96,18,4,-28,-84,-116,66,50,63,76,-62,-24,40,-116,39,118,-41,83,105,69,-84});
    private static final String TMP_STAT    = StrVault.d(38231, new byte[]{-88,-93,-99,90,-11,95,-75,40,17,-72,-105,29,38,-72,-92,-61,2,60,-82,-40,-85,-119,-78,94,76,87,-91,-120,-90,79});
    private static final String TMP_CFG     = StrVault.d(38260, new byte[]{-22,-114,-118,-7,87,74,34,106,35,115,-47,-37,69,-90,73,-49,-66,113,43,85,60,-64,-11,63,59,-76,12,43,-27,94});
    private static final String TMP_ARMED   = StrVault.d(38318, new byte[]{-20,75,-120,-90,20,-63,122,96,-58,51,57,-86,107,-74,-35,13,-62,43,-25,68,-124,-102,-38,-3,0,32,-39,-56,28,48});
    private static final String TMP_CFG_NEW = StrVault.d(38289, new byte[]{88,-96,-122,-38,106,48,-98,-41,-35,93,36,-54,17,-50,-14,51,91,30,-20,29,99,28,-22,-10,56,78,89,-118,34,112,125,-36});

    private static final String TMP_VER     = StrVault.d(27458, new byte[]{73,-98,-100,-82,41,-33,69,86,44,77,-109,18,4,36,-59,-114,46,60,119,47,88,-15,80,24,-35,3,76,-51,-70,-124});

    private static final Object relayLock = new Object();
    private static volatile long deployedBinSize = -1L;
    private static volatile String activeMode = "";
    private static volatile String lastConfigBody = "";
    private static volatile boolean explicitStopRequested = false;

    private TouchRelayController() {}


    private static String shQuote(String s) {
        if (s == null) return StrVault.d(55706, new byte[]{-95,-76});
        return StrVault.m(363573831, new byte[]{-36}) + s.replace(StrVault.m(334837186, new byte[]{-48}), StrVault.d(59289, new byte[]{51,-50,113,-112,24})) + StrVault.k(1397181504, 1102563158, new byte[]{-111});
    }

    private static String findRelaySourcePath(Context ctx) {
        if (ctx == null || ctx.getApplicationInfo() == null) return "";
        String nativeDir = ctx.getApplicationInfo().nativeLibraryDir;
        if (nativeDir != null && !nativeDir.isEmpty()) {
            File f = new File(nativeDir, StrVault.d(53505, new byte[]{-28,-94,78,99,-66,107,-26,-100,112,-127,-77,28,-53,-24,75}));
            if (f.exists() && f.length() > 16384) return f.getAbsolutePath();
        }
        return "";
    }

    private static String pickDeviceAbi() {
        if (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) return Build.SUPPORTED_ABIS[0];
        return StrVault.d(4872, new byte[]{45,2,-39,-97,-119,10,55,123,-93});
    }

    private static String getExpectedRelayStamp(Context ctx) {
        long vc = 0L;
        long binLen = 0L;
        try {
            if (ctx != null) {
                @SuppressWarnings("deprecation")
                android.content.pm.PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
                if (pi != null) {
                    vc = (Build.VERSION.SDK_INT >= 28) ? pi.getLongVersionCode() : pi.versionCode;
                }
                String sp = findRelaySourcePath(ctx);
                if (!sp.isEmpty()) binLen = new File(sp).length();
            }
        } catch (Throwable ignored) {}
        return vc + ":" + binLen;
    }

    private static boolean deployVerifiedFile(String verifiedPath) {
        long sz = new File(verifiedPath).length();
        if (sz <= 16384) return false;
        if (sz == deployedBinSize) {
            String chk = ShizukuManager.execCommandOutput(StrVault.d(8455, new byte[]{-96,-4,-79,87,-35}) + TMP_BIN + StrVault.d(12038, new byte[]{112,-84,-76,109,-99,-88,77,-105,-95,-125,-10,-102,71}));
            if (chk.contains(StrVault.d(15621, new byte[]{66,57}))) return true;
        }
        String cmd = "umask 077; " + StrVault.d(19204, new byte[]{-126,47,-16,25,-102,105}) + shQuote(verifiedPath) + StrVault.m(1964466809, new byte[]{-1}) + TMP_NEW +
                StrVault.d(22787, new byte[]{-83,47,74,-112,101,-50,90,-16,-109,111,-33,73,-10,27}) + TMP_NEW +
                StrVault.d(26370, new byte[]{81,62,54,-86,-42,-11,64,28,-128,-126}) + TMP_NEW + StrVault.m(1967381202, new byte[]{-25}) + TMP_BIN +
                StrVault.d(29953, new byte[]{-116,-95,-2,-68,22,17,116,70,5}) + TMP_BIN + StrVault.d(33536, new byte[]{-125,-73,80,-83,9,71,-1,-31,-116,-16,112,-51,78,35,-84,6,-32,-108,1,8});
        String out = ShizukuManager.execCommandOutput(cmd);
        if (out.contains(StrVault.d(37119, new byte[]{-25,-13,101,-126,110,-70,-33,113,-61}))) {
            deployedBinSize = sz;
            return true;
        }
        return false;
    }

    private static boolean ensureBinaryDeployed(Context ctx) {
        String srcPath = findRelaySourcePath(ctx);
        if (!srcPath.isEmpty()) {
            if (!NativeGuard.verifyRelayBinary(srcPath)) return false;
            if (deployVerifiedFile(srcPath)) return true;
        }
        if (ctx != null && ctx.getApplicationInfo() != null && ctx.getApplicationInfo().sourceDir != null) {
            String apk = ctx.getApplicationInfo().sourceDir;
            String abi = pickDeviceAbi();
            File tmpCache = new File(ctx.getCacheDir(), StrVault.d(40702, new byte[]{44,60,36,62,106,-62,42,23,-85,-74,87,3,-86,94,9,-2,101,21,-7,80,60}));
            try (ZipFile zf = new ZipFile(apk)) {
                ZipEntry entry = zf.getEntry(StrVault.d(44285, new byte[]{17,62,87,-58}) + abi + StrVault.k(121446195, 750649790, new byte[]{-87}) + StrVault.d(53509, new byte[]{69,67,-82,29,-13,-11,66,-78,31,115,-22,-76,70,91,38}));
                if (entry == null) return false;
                try (InputStream is = zf.getInputStream(entry);
                     FileOutputStream fos = new FileOutputStream(tmpCache, false)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
                }
                if (!NativeGuard.verifyRelayBinary(tmpCache.getAbsolutePath())) {
                    tmpCache.delete();
                    return false;
                }
                long verifiedLen = tmpCache.length();
                tmpCache.delete();
                if (verifiedLen <= 16384) return false;
                // Secure zero-world-readable deploy: extract verified ELF directly from read-only APK under umask 077!
                String entryPath = StrVault.d(17802, new byte[]{47,-106,125,-100}) + abi + StrVault.d(21461, new byte[]{-42,75,16,37,32,-2,-59,-124,-42,-61,10,41,-127,-6,-94,-22});
                String apkExtractCmd = StrVault.d(25120, new byte[]{10,-94,122,19,14,-6,-13,62,71,24,-37,-9,-96,91,60,-124,61,-110,-51,-85}) + shQuote(apk) + StrVault.m(725737096, new byte[]{6}) + shQuote(entryPath)
                        + StrVault.d(28779, new byte[]{123,-60,109}) + TMP_NEW
                        + StrVault.d(32438, new byte[]{-7,106,-123,122,3,-8,-3,106,-71,94,-8,-47,-74,0}) + TMP_NEW
                        + StrVault.d(36097, new byte[]{100,-71,86,116,92,51,5,7,-41,57}) + TMP_NEW + StrVault.m(326166135, new byte[]{-46}) + TMP_BIN
                        + StrVault.d(39756, new byte[]{-104,73,86,79,-4,86,-40,26,62}) + TMP_BIN + StrVault.d(43415, new byte[]{-6,-40,72,-44,-31,-54,-31,-88,-64,16,107,94,17,44,35,-105,-2,-95,-5,-31});
                String out = ShizukuManager.execCommandOutput(apkExtractCmd);
                if (out != null && out.contains(StrVault.d(47074, new byte[]{-58,-47,-112,-47,89,-20,-55,-59,4}))) {
                    deployedBinSize = verifiedLen;
                    return true;
                }
                return false;
            } catch (Throwable ignored) {
                if (tmpCache.exists()) tmpCache.delete();
            }
        }
        return false;
    }

    static void pushLiveConfig(String cfgBody) {}

    static String startRelayWithConfig(Context ctx, String mode, String plainCfgBody) { return ""; }

    public static void markExplicitStopRequested() {
        explicitStopRequested = true;
    }

    static boolean isExplicitStopRequested() {
        return explicitStopRequested;
    }

    static String startRelay(Context ctx, String mode) { return ""; }

    static boolean isRelayDaemonAlive() { return false; }

    static void stopRelay() {
        explicitStopRequested = true;
        synchronized (relayLock) {
            activeMode = "";
            if (!ShizukuManager.isPermissionGranted()) return;
            // Explicit CMD_OFF command: disarm lockfile + SIGTERM daemon + clean state
            deployedBinSize = -1L;
            String cmd =
                    "umask 077; " + StrVault.d(53018, new byte[]{79,36,-77,-36,-98,-115}) + TMP_ARMED + StrVault.d(56601, new byte[]{-73,-39}) +
                    StrVault.d(60184, new byte[]{54,34,22,73,33,80,-3,-35}) + TMP_PID + StrVault.d(5767, new byte[]{75,19,-44,-78,73,90,-110,-71,-88,110,73,8,-19,-2,125,35,93}) + TMP_PID + StrVault.d(9350, new byte[]{59,-111,79,14,123,-62,-22,14,-13,-78,22,54,126,-98,-56}) +
                    StrVault.d(12933, new byte[]{-77,-127,32,86,-27,92,-1,-110,-103,113,95,-106,-104,27,-105,114,87,99,-83,-19,23,-25,-73,-117,-69,-61,25,80,-13,-99,-85,-107,-11,19,126,51,-63,-87,-50,12,54,95,68,-91,118,28,44,-45,85,-115,-40,7,70,75,-98,10,-83,114,-88,76,12,14,52,-57,-10,-80,70,30,-90,38,102,35,41,69,95,17,107,26,-16,103,33,98,47,-1,108,86,-4,87,-66,-7,111,-99,-1,123,35,-99,30,102,60,16,-21,6,-79,-100,-89,108,-115,-68,10,-64,-60,2,-104,-111,-45,-79,30,9,60,64,-52,-16,44,-62,-46,78,90,-41,29,-115,127,-57,-40,78,45,-113,-14,-3,-91,-54,-107,-2,85,86,47,-104,58,120,-68,-123,70,39,79,-5,126,38,17,1,-19,-112,110,-112,-70,-21,24,-20,-65,100,107,-40,-17,19,-68,-81,116,87,83,47,-42,-29,-2,102,99,55,-3,-93,43,-35,25,-53,-123,112,77,18,1,-37,74,-74,-116,-57,44,-33,99,71,32,-75,-83,-88,8,33,-74,-50,-111}) +
                    StrVault.d(53584, new byte[]{-92,-70,-119,35,-118,-46,79,90,-64,69,-38,-82,-37,108,-1,49,-52,-114,43,69,-78,67,0,106,36,-87,109,36,-113,-94,-30,58,98,-39,-87,-29,124,103,37,-51,-49,-117,78,108,-46,-93,-12,-79,39,-86,28,87,-1,75,86,113,-79,-116,-52,-56,78,-19,53,-103,-24,92,94,-8,-4,-83,12,-47,-83,9,68,-34,-2,-108,3,4,-46,-19,-21,59,-125,-69,112,88,52,48,76,-10,-88,-78,-88,114,29,73,23,108,123,-57,9,57,-127,10,29,-106,123,-109,95,-47,-94,-86,-1,-22,57,-39,-101,57,67,-100}) +
                    StrVault.d(16516, new byte[]{31,-73,-116,-60,-79,32}) + TMP_PID + StrVault.m(1024349742, new byte[]{-68}) + TMP_STAT + StrVault.k(1486959290, 1875152423, new byte[]{-83})
                    + "rm -f " + TMP_BIN + " " + TMP_NEW + " " + TMP_VER + " " + TMP_CFG + " " + TMP_CFG_NEW + " " + TMP_ARMED + " " + TMP_PID + " " + TMP_STAT + ";";
            ShizukuManager.execCommand(cmd);
        }
    }
}
