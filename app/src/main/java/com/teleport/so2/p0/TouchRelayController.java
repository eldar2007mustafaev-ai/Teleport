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
        String cmd = StrVault.d(19204, new byte[]{-126,47,-16,25,-102,105}) + shQuote(verifiedPath) + StrVault.m(1964466809, new byte[]{-1}) + TMP_NEW +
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

    static void pushLiveConfig(String cfgBody) {
        if (cfgBody == null || cfgBody.isEmpty()) return;
        String encrypted = NativeGuard.encryptRelayConfig(cfgBody);
        if (encrypted == null || !encrypted.startsWith(StrVault.d(53520, new byte[]{-69,116,54,88,-102,-30,101,-48}))) return;
        lastConfigBody = encrypted;
        if (!ShizukuManager.isPermissionGranted()) return;
        synchronized (relayLock) {
            String cmd = StrVault.d(47868, new byte[]{-47,48,38,-53,64,-12,33,122,113,93}) + shQuote(encrypted) + StrVault.d(51451, new byte[]{-19,-12,109}) + TMP_CFG_NEW +
                    StrVault.d(55034, new byte[]{-127,9,-23,67,-3,-64,-39,51,121,10,-35,-75,49,-87}) + TMP_CFG_NEW +
                    StrVault.d(58617, new byte[]{-52,18,-101,75,127,-98,53,81,20,-22}) + TMP_CFG_NEW + StrVault.k(295383995, 269136661, new byte[]{22}) + TMP_CFG + StrVault.d(4200, new byte[]{-20,-20}) +
                    StrVault.d(7783, new byte[]{30,-18,63,-21,83,83,-54,44}) + TMP_PID + StrVault.d(11366, new byte[]{-93,76,-58,122,45,86,-18,-65,13,112,-118,-32,-118,-97,-50,-9,38}) + TMP_PID + StrVault.d(14949, new byte[]{110,12,-91,40,-21,36,124,100,12,-26,98,106,-117,101,89}) +
                    StrVault.d(18532, new byte[]{84,61,-23,-124,-50,-54,-85,-126,-120,21,-71,54,110,-107,-75,-40,0,-82,91,-6,123,-84,-29,20,122,74,8,70,11,-1,-18,-100,-121,-31,-50,-20,18,-84,-85,-104,-25,-113,-13,107,125,-21,66,-86,-102,-22,73,53,5,-126,-39,77,18,77,-3,92,-101,85,74,-95,-77});
            ShizukuManager.execCommand(cmd);
        }
    }

    static String startRelayWithConfig(Context ctx, String mode, String plainCfgBody) {
        if (plainCfgBody != null && !plainCfgBody.isEmpty()) {
            String encrypted = NativeGuard.encryptRelayConfig(plainCfgBody);
            if (encrypted != null && encrypted.startsWith(StrVault.d(53520, new byte[]{-69,116,54,88,-102,-30,101,-48}))) {
                lastConfigBody = encrypted;
            }
        }
        return startRelay(ctx, mode);
    }

    public static void markExplicitStopRequested() {
        explicitStopRequested = true;
    }

    public static void clearExplicitStopRequested() {
        explicitStopRequested = false;
    }

    static void ensureRelayStoppedQuietly() {
        synchronized (relayLock) {
            activeMode = "";
            if (!ShizukuManager.isPermissionGranted()) return;
            String cmd =
                    "rm -f " + TMP_ARMED + "; " +
                    "if [ -f " + TMP_PID + " ]; then P=$(cat " + TMP_PID + " 2>/dev/null); " +
                    "[ -n \"$P\" ] && kill -TERM \"$P\" 2>/dev/null; fi; " +
                    "rm -f " + TMP_PID + " " + TMP_STAT;
            ShizukuManager.execCommand(cmd);
        }
    }

    static boolean isExplicitStopRequested() {
        return explicitStopRequested;
    }

    static String startRelay(Context ctx, String mode) {
        explicitStopRequested = false;
        if (ctx == null || !ShizukuManager.isPermissionGranted()) return "";
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) return StrVault.d(52777, new byte[]{-93,9,-25,-71,37,-4,-103,97,-71,-16,-66,-1,-44,78,-125,59,-124,-70,-78,-90,35,59,-42,-91,12,89,111,-7,57,-122});
        String cleanMode = StrVault.d(22115, new byte[]{-60,-24,-107,112,-88,103,30}).equals(mode) ? StrVault.d(25698, new byte[]{-41,65,-103,-80,-104,-62,53}) : StrVault.d(29281, new byte[]{111,70,-92,-122,-22});
        String expectedTag = StrVault.d(56350, new byte[]{119,-100,70,97,-118,-46,106}).equals(cleanMode) ? StrVault.d(59923, new byte[]{0,68,-81,102,-26,33,50,74}) : StrVault.d(5496, new byte[]{-3,80,66,-70,-48,-21,116,49});
        synchronized (relayLock) {
            // Single atomic shell roundtrip: write latest encrypted config + signal/check existing daemon!
            StringBuilder probeCmd = new StringBuilder();
            if (!lastConfigBody.isEmpty()) {
                probeCmd.append(StrVault.d(32864, new byte[]{118,80,35,-80,-43,19,-91,-47,-68,-93})).append(shQuote(lastConfigBody)).append(StrVault.d(36447, new byte[]{-71,-4,-6})).append(TMP_CFG_NEW)
                        .append(StrVault.d(40030, new byte[]{26,-31,-116,88,104,-57,-75,51,14,-105,91,-63,-29,-70})).append(TMP_CFG_NEW)
                        .append(StrVault.d(43613, new byte[]{-89,82,80,78,112,-125,89,25,103,-52})).append(TMP_CFG_NEW).append(StrVault.m(1773354783, new byte[]{-20})).append(TMP_CFG).append(StrVault.d(47196, new byte[]{76,-87}));
            }
            final String expectedStamp = getExpectedRelayStamp(ctx);
            probeCmd.append(StrVault.d(52144, new byte[]{0,14,-74,117,9,-120,-101,-115,22,63})).append(TMP_ARMED).append(StrVault.d(28985, new byte[]{107,-60,62,-34,-69,58,-99,100,65,-72,16,13,29,55})).append(TMP_ARMED)
                    .append(StrVault.d(63038, new byte[]{19,-114,-5,-3,43,-120,70,68,-115,83})).append(TMP_VER).append(StrVault.d(22533, new byte[]{78,11,33,92,-15,-1,94,30,-11,-69,-126,-86,-128,16,120,76,-103,-128,-101,-102,106,113,-125,-60,79,41,11})).append(shQuote(expectedStamp))
                    .append(StrVault.d(45918, new byte[]{-83,85,-5,-59,108,-84,2,-97,124,82,-102})).append(TMP_PID).append(StrVault.d(54727, new byte[]{95,-82,-3,-14,-55,-109,-20,118,28,-13,30,80,5,-7,23,-108,68})).append(TMP_PID)
                    .append(StrVault.d(26309, new byte[]{61,76,5,-78,48,114,54,-87,43,-86,22,71,66,-93,11,107,-44,57,-41,-41,-1,-88,-55,-43,118,105,33,-25,-40,9,-125,-93,94,-35,-72,-28,28,-126,-46,-89,-87,-14,33,106,48,123,-47,-4,-121,127,-111,-89,2,-124,-37,110,-96,27,-15,-120,-106,-14,-3,-109,49,83,4,88,120,-39,95,-45,43,-8,13,83,90,55,9,58,109,-53,-65,86,-54,-71,-96,3,-16,-37,-26,22,92,7,-4,-75,39})).append(TMP_STAT).append(StrVault.d(39943, new byte[]{-80,37,49,75,106,-62,-72,17,23,46,104,-54,-66,7,-15,72,86,-124,-55,108}));
            String aliveCheck = ShizukuManager.execCommandOutput(probeCmd.toString());
            if (aliveCheck.startsWith("{")
                    && aliveCheck.contains(StrVault.d(2669, new byte[]{-1,-24,58,-1,-124,-56}))
                    && aliveCheck.contains(StrVault.d(21562, new byte[]{-2,58,-119,-93,77,19,109,119,57,-36,-113,89,84,-123,24,-116,-23}))
                    && aliveCheck.contains(StrVault.d(40243, new byte[]{87,-11,-110,95,-123,120}))
                    && aliveCheck.contains(expectedTag)) {
                activeMode = cleanMode;
                return aliveCheck;
            }
            // APK version or binary size changed -> force fresh deploy & daemon restart!
            deployedBinSize = -1L;
            if (!ensureBinaryDeployed(ctx)) return StrVault.d(25026, new byte[]{-44,-103,-42,34,78,0,-61,-91,-100,110,126,-128,-70,-11,17,-59,-119,71,-44,-4,-114,-65,93,-62,-54,-24,12,7,-123,126,74,29,73,114,-4,125,115,69});

            String hostLibPath = "";
            try {
                String nd = (ctx.getApplicationInfo() != null) ? ctx.getApplicationInfo().nativeLibraryDir : "";
                if (nd != null && !nd.isEmpty()) {
                    File hf = new File(nd, StrVault.d(53568, new byte[]{98,67,-95,18,13,109,-73,-110,20}));
                    if (hf.exists() && hf.length() > 16384) hostLibPath = hf.getAbsolutePath();
                }
            } catch (Throwable ignored) {}
            String libArg = hostLibPath.isEmpty() ? "" : (StrVault.d(28609, new byte[]{122,-91,-22,-119,22,60,-56}) + shQuote(hostLibPath));

            String lastOut = "";
            for (int attempt = 0; attempt < 2; attempt++) {
                String launchToken = NativeGuard.issueRelayLaunchToken(cleanMode);
                if (launchToken == null || (!launchToken.startsWith(StrVault.d(53536, new byte[]{58,40,-116,-89,-34})) && !launchToken.startsWith(StrVault.d(53552, new byte[]{69,19,104,-114,106})))) {
                    return StrVault.d(32192, new byte[]{35,40,15,22,-53,53,104,-112,-63,57,-100,20,-33,-31,-24,1,-21,-97,85,-121,51,46,-16,93,-77,-91,-128,-95,18,-71,48,-63,27,-59,33,-117});
                }
                String launchCmd =
                        StrVault.d(42986, new byte[]{104,28,85,-51,56,-126,-79,98,14,91}) + shQuote(expectedStamp) + StrVault.d(2158, new byte[]{-11,49,-111}) + TMP_VER + StrVault.d(1381, new byte[]{87,27,100,-84,83,120,-92,83,67,-126,11,-21,-73,41}) + TMP_VER + StrVault.d(21968, new byte[]{-24,-71}) +
                        StrVault.d(35775, new byte[]{-80,-128,21,44,11,61,49,0}) + TMP_PID + StrVault.d(39358, new byte[]{86,62,120,-105,117,-39,-15,-69,-94,-113,-17,-48,24,19,37,-98,-41}) + TMP_PID + StrVault.d(42941, new byte[]{-124,114,-117,40,51,122,-96,-99,-73,117,31,-86,98,-84,60}) +
                        StrVault.d(46524, new byte[]{126,119,67,-125,-55,3,55,-106,98,1,-100,54,69,74,95,-57,68,15,31,-115,-7,83,125,30,-31,-125,-89,117,60,41,51,121,-111,-117,12,77,6,-29,8,75,-84,124,-126,-88,80,68,-77,-99,-7,30,-104,-15,-69,-89,-66,-66,84,-90,65,-89,12,-127,108,-94,60,16,-113,47,-115,67,11,11,2,-13,1,31,55,-48,119,35,-120,-68,90,52,-71,-22,17,104,26,-44,-29,97,-35,14,48,66,-128,-24,-123,-104,91,96,44,-128,91,38,-80,115,-7,-23,-77,-49,9,-123,-18,-60,123,114,-31,101,46,27,37,-22,107,16,-91,-87,-30,38,-11,-68,100,88,32,-77,122,-110,-48,47,26,93,39,-91,-102,39,47,-28,67,-28,38,-125,105,69,23,-36,-1,74,20,-3,54,-63,3,82,-128,-50,-57,121,98,89,39,-67,90,1,-34,-106,115,122,126,28,37,-92,-51,-85,-126,-34,93,-4,-47,-94,44,-25,-1,88,117,-19,-85,-111,-14,64,-107,59,108,5,-76,9,60,58,103,-99,-12,-108,-18}) +
                        StrVault.d(53584, new byte[]{-92,-70,-119,35,-118,-46,79,90,-64,69,-38,-82,-37,108,-1,49,-52,-114,43,69,-78,67,0,106,36,-87,109,36,-113,-94,-30,58,98,-39,-87,-29,124,103,37,-51,-49,-117,78,108,-46,-93,-12,-79,39,-86,28,87,-1,75,86,113,-79,-116,-52,-56,78,-19,53,-103,-24,92,94,-8,-4,-83,12,-47,-83,9,68,-34,-2,-108,3,4,-46,-19,-21,59,-125,-69,112,88,52,48,76,-10,-88,-78,-88,114,29,73,23,108,123,-57,9,57,-127,10,29,-106,123,-109,95,-47,-94,-86,-1,-22,57,-39,-101,57,67,-100}) +
                        StrVault.d(50107, new byte[]{85,-48,-40,-25,-28,78,-27,42,-60,-20}) + TMP_ARMED + StrVault.d(53690, new byte[]{-81,84,70,-30,-33,-5,125,-7,-57,29,-35,-84,47,-96}) + TMP_ARMED + StrVault.d(57273, new byte[]{-31,29,-38,-83,-60,-111,11,117}) + TMP_STAT + StrVault.k(219687574, 1598946324, new byte[]{5}) + TMP_PID + StrVault.d(60856, new byte[]{99,12}) +
                        StrVault.d(6439, new byte[]{37,127,31,-93,-127,73,19,-114,-57,-38,75,-51,54,-61}) + shQuote(launchToken) + StrVault.d(10022, new byte[]{1,-84,78}) + TMP_BIN + StrVault.d(13605, new byte[]{-12,-26,11,-55,0,103,59,-69,107,-40,-73,102,-99,120,33,105,-56}) + cleanMode + libArg;
                String out = ShizukuManager.execCommandOutput(launchCmd);
                if (!out.startsWith(StrVault.m(264435155, new byte[]{76}))) {
                    out = ShizukuManager.execCommandOutput(StrVault.d(17188, new byte[]{-120,-97,-102,78}) + TMP_STAT + StrVault.d(20771, new byte[]{44,-60,-104,-27,-22,24,-35,31,-41,-38,-14,-69}));
                }
                lastOut = out;
                if (out != null && out.contains(StrVault.d(24354, new byte[]{17,3,-85,94,3,2}))) {
                    activeMode = cleanMode;
                    return out;
                }
                if (attempt == 0) {
                    deployedBinSize = -1L;
                    ensureBinaryDeployed(ctx);
                    try { Thread.sleep(220L); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                }
            }
            activeMode = cleanMode;
            return lastOut != null ? lastOut : "";
        }
    }

    static String readRelayStatusJson() {
        if (!ShizukuManager.isPermissionGranted()) {
            return "{\"ok\":false,\"relay_live\":false,\"state\":\"NO_SHIZUKU\"}";
        }
        synchronized (relayLock) {
            String cmd = "if [ -f " + TMP_PID + " ]; then P=$(cat " + TMP_PID + " 2>/dev/null); "
                    + "if [ -n \"$P\" ] && kill -0 \"$P\" 2>/dev/null; then "
                    + "if [ -f " + TMP_STAT + " ]; then cat " + TMP_STAT + " 2>/dev/null; "
                    + "else echo '{\"ok\":true,\"relay_live\":true,\"status\":\"LIVE\"}'; fi; "
                    + "else echo '{\"ok\":false,\"relay_live\":false,\"status\":\"STOPPED\"}'; fi; "
                    + "else echo '{\"ok\":false,\"relay_live\":false,\"status\":\"STOPPED\"}'; fi";
            String out = ShizukuManager.execCommandOutput(cmd);
            if (out != null) {
                int idx = out.indexOf('{');
                if (idx >= 0) return out.substring(idx).trim();
            }
            return "{\"ok\":false,\"relay_live\":false,\"status\":\"STOPPED\"}";
        }
    }

    static boolean isRelayDaemonAlive() {
        if (explicitStopRequested) return false;
        if (!ShizukuManager.isPermissionGranted()) return false;
        synchronized (relayLock) {
            if (explicitStopRequested) return false;
            String chk = ShizukuManager.execCommandOutput(
                    StrVault.d(27937, new byte[]{-126,-2,10,89,114,9,123,82}) + TMP_ARMED + StrVault.d(31520, new byte[]{88,87,-122,-65,124,125,65,-2,24,-124,-94}) + TMP_PID + StrVault.d(35103, new byte[]{-77,-6,-15,72,79,-102,47,-104,113}) +
                    StrVault.d(38686, new byte[]{-72,-105,2,39,-110,-93,-116,59}) + TMP_PID + StrVault.d(42269, new byte[]{-51,-109,96,104,-45,-124,63,-62,33,24,100,-21,-26,-82,59}) +
                    StrVault.d(45852, new byte[]{92,-77,30,124,113,-110,-84,28,-40,44,-21,117,-111,92,-43,-34,33,38,18,-89,69,125,-99,-23,16,59,19,-63,-111,-102,-45,45,-121,81,-101,-49,-84,1,109,60,-114,100,60,91,-30,39,-27,-111,88,24,-13,-85,12,-22,17,-41,7,-25,-18,89,13,-62,-80,30,-103,119,-124,31,31,-18,-97,16,-46})
            );
            return chk != null && chk.contains(StrVault.d(49435, new byte[]{0,-24,-104,127,117,87,103,31,-7,-43,93}));
        }
    }

    static void stopRelay() {
        explicitStopRequested = true;
        synchronized (relayLock) {
            activeMode = "";
            if (!ShizukuManager.isPermissionGranted()) return;
            // Explicit CMD_OFF command: disarm lockfile + SIGTERM daemon + clean state
            String cmd =
                    StrVault.d(53018, new byte[]{79,36,-77,-36,-98,-115}) + TMP_ARMED + StrVault.d(56601, new byte[]{-73,-39}) +
                    StrVault.d(60184, new byte[]{54,34,22,73,33,80,-3,-35}) + TMP_PID + StrVault.d(5767, new byte[]{75,19,-44,-78,73,90,-110,-71,-88,110,73,8,-19,-2,125,35,93}) + TMP_PID + StrVault.d(9350, new byte[]{59,-111,79,14,123,-62,-22,14,-13,-78,22,54,126,-98,-56}) +
                    StrVault.d(12933, new byte[]{-77,-127,32,86,-27,92,-1,-110,-103,113,95,-106,-104,27,-105,114,87,99,-83,-19,23,-25,-73,-117,-69,-61,25,80,-13,-99,-85,-107,-11,19,126,51,-63,-87,-50,12,54,95,68,-91,118,28,44,-45,85,-115,-40,7,70,75,-98,10,-83,114,-88,76,12,14,52,-57,-10,-80,70,30,-90,38,102,35,41,69,95,17,107,26,-16,103,33,98,47,-1,108,86,-4,87,-66,-7,111,-99,-1,123,35,-99,30,102,60,16,-21,6,-79,-100,-89,108,-115,-68,10,-64,-60,2,-104,-111,-45,-79,30,9,60,64,-52,-16,44,-62,-46,78,90,-41,29,-115,127,-57,-40,78,45,-113,-14,-3,-91,-54,-107,-2,85,86,47,-104,58,120,-68,-123,70,39,79,-5,126,38,17,1,-19,-112,110,-112,-70,-21,24,-20,-65,100,107,-40,-17,19,-68,-81,116,87,83,47,-42,-29,-2,102,99,55,-3,-93,43,-35,25,-53,-123,112,77,18,1,-37,74,-74,-116,-57,44,-33,99,71,32,-75,-83,-88,8,33,-74,-50,-111}) +
                    StrVault.d(53584, new byte[]{-92,-70,-119,35,-118,-46,79,90,-64,69,-38,-82,-37,108,-1,49,-52,-114,43,69,-78,67,0,106,36,-87,109,36,-113,-94,-30,58,98,-39,-87,-29,124,103,37,-51,-49,-117,78,108,-46,-93,-12,-79,39,-86,28,87,-1,75,86,113,-79,-116,-52,-56,78,-19,53,-103,-24,92,94,-8,-4,-83,12,-47,-83,9,68,-34,-2,-108,3,4,-46,-19,-21,59,-125,-69,112,88,52,48,76,-10,-88,-78,-88,114,29,73,23,108,123,-57,9,57,-127,10,29,-106,123,-109,95,-47,-94,-86,-1,-22,57,-39,-101,57,67,-100}) +
                    StrVault.d(16516, new byte[]{31,-73,-116,-60,-79,32}) + TMP_PID + StrVault.m(1024349742, new byte[]{-68}) + TMP_STAT + StrVault.k(1486959290, 1875152423, new byte[]{-83});
            ShizukuManager.execCommand(cmd);
        }
    }
}
