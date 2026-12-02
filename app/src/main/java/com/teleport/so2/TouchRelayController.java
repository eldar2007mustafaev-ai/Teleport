package com.teleport.so2;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class TouchRelayController {

    private static final String TMP_BIN     = StrVault.d(38144, new byte[]{-30,104,7,69,100,86,-48,71,-91,-96,-98,108,-71,76,-26,-16,-116,110,-58,34,-14,-72,-89,70,-75,-86});
    private static final String TMP_NEW     = StrVault.d(38173, new byte[]{26,-7,-25,-93,50,-86,-119,-78,-40,108,52,40,-49,-60,-37,49,71,125,-29,92,-113,92,25,64,124,52,-107,-73,46,-101});
    private static final String TMP_PID     = StrVault.d(38202, new byte[]{-90,-62,-105,53,116,-85,95,-19,3,96,18,4,-28,-84,-116,66,-101,80,-75,-62,-104,43,54,-69,-116,81,-44,-75,-38,72});
    private static final String TMP_STAT    = StrVault.d(38231, new byte[]{-88,-93,-99,90,-11,95,-75,40,17,-72,-105,29,38,-72,-92,-61,91,-93,31,-40,91,-126,-56,-62,38,1,-94,-49,-40,-87,-119});
    private static final String TMP_CFG     = StrVault.d(38260, new byte[]{-22,-114,-118,-7,87,74,34,106,35,115,-47,-37,69,-90,73,-49,31,-2,90,85,-20,59,-65,123,-55,50,75,-52,-3,74});
    private static final String TMP_CFG_NEW = StrVault.d(38289, new byte[]{88,-96,-122,-38,106,48,-98,-41,-35,93,36,-54,17,-50,-14,51,-86,-15,-99,29,-77,103,-40,-78,-70,56,62,29,58,-100,125,-36,47,-118});

    private static final Object relayLock = new Object();
    private static volatile long deployedBinSize = -1L;
    private static volatile String activeMode = "";
    private static volatile String lastConfigBody = "";

    private TouchRelayController() {}

    private static String shQuote(String s) {
        if (s == null) return "''";
        return "'" + s.replace("'", "'\"'\"'") + "'";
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
        return "arm64-v8a";
    }

    private static boolean deployVerifiedFile(String verifiedPath) {
        long sz = new File(verifiedPath).length();
        if (sz <= 16384) return false;
        if (sz == deployedBinSize) {
            String chk = ShizukuManager.execCommandOutput("[ -x " + TMP_BIN + " ] && echo OK");
            if (chk.contains("OK")) return true;
        }
        String cmd = "cp -f " + shQuote(verifiedPath) + " " + TMP_NEW +
                " && chmod 700 " + TMP_NEW +
                " && mv -f " + TMP_NEW + " " + TMP_BIN +
                " && [ -x " + TMP_BIN + " ] && echo DEPLOY_OK";
        String out = ShizukuManager.execCommandOutput(cmd);
        if (out.contains("DEPLOY_OK")) {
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
            File tmpCache = new File(ctx.getCacheDir(), "tp_relay_verified.bin");
            try (ZipFile zf = new ZipFile(apk)) {
                ZipEntry entry = zf.getEntry("lib/" + abi + "/" + StrVault.d(53509, new byte[]{69,67,-82,29,-13,-11,66,-78,31,115,-22,-76,70,91,38}));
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
                tmpCache.setReadable(true, false);
                boolean ok = deployVerifiedFile(tmpCache.getAbsolutePath());
                tmpCache.delete();
                return ok;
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
            String cmd = "printf %s " + shQuote(encrypted) + " > " + TMP_CFG_NEW +
                    " && chmod 644 " + TMP_CFG_NEW +
                    " && mv -f " + TMP_CFG_NEW + " " + TMP_CFG + "; " +
                    "if [ -f " + TMP_PID + " ]; then P=$(cat " + TMP_PID + " 2>/dev/null); " +
                    "if [ -n \"$P\" ]; then kill -USR1 \"$P\" 2>/dev/null || true; fi; fi;";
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

    static String startRelay(Context ctx, String mode) {
        if (ctx == null || !ShizukuManager.isPermissionGranted()) return "";
        if (!NativeGuard.isSessionActive()) return "{\"ok\":false,\"status\":\"SESSION_REQUIRED\"}";
        String cleanMode = "raw1to1".equals(mode) ? "raw1to1" : "razor";
        String expectedTag = "raw1to1".equals(cleanMode) ? "\"RAW_1_1\"" : "\"RAZOR_2X_STOP\"";
        synchronized (relayLock) {
            // Single atomic shell roundtrip: write latest encrypted config + signal/check existing daemon!
            StringBuilder probeCmd = new StringBuilder();
            if (!lastConfigBody.isEmpty()) {
                probeCmd.append("printf %s ").append(shQuote(lastConfigBody)).append(" > ").append(TMP_CFG_NEW)
                        .append(" && chmod 644 ").append(TMP_CFG_NEW)
                        .append(" && mv -f ").append(TMP_CFG_NEW).append(" ").append(TMP_CFG).append("; ");
            }
            probeCmd.append("if [ -f ").append(TMP_PID).append(" ]; then P=$(cat ").append(TMP_PID).append(" 2>/dev/null); ")
                    .append("if [ -n \"$P\" ] && kill -0 \"$P\" 2>/dev/null; then kill -USR1 \"$P\" 2>/dev/null; cat ")
                    .append(TMP_STAT).append(" 2>/dev/null; fi; fi");
            String aliveCheck = ShizukuManager.execCommandOutput(probeCmd.toString());
            if (aliveCheck.startsWith("{")
                    && aliveCheck.contains("\"LIVE\"")
                    && aliveCheck.contains("\"engine\":\"rust_libs\"")
                    && aliveCheck.contains("\"ver\":106")
                    && aliveCheck.contains(expectedTag)) {
                activeMode = cleanMode;
                return aliveCheck;
            }
            if (!ensureBinaryDeployed(ctx)) return "{\"ok\":false,\"status\":\"RELAY_TAMPERED\"}";

            String hostLibPath = "";
            try {
                String nd = (ctx.getApplicationInfo() != null) ? ctx.getApplicationInfo().nativeLibraryDir : "";
                if (nd != null && !nd.isEmpty()) {
                    File hf = new File(nd, StrVault.d(53568, new byte[]{98,67,-95,18,13,109,-73,-110,20}));
                    if (hf.exists() && hf.length() > 16384) hostLibPath = hf.getAbsolutePath();
                }
            } catch (Throwable ignored) {}
            String libArg = hostLibPath.isEmpty() ? "" : (" --lib=" + shQuote(hostLibPath));

            String lastOut = "";
            for (int attempt = 0; attempt < 2; attempt++) {
                String launchToken = NativeGuard.issueRelayLaunchToken(cleanMode);
                if (launchToken == null || (!launchToken.startsWith(StrVault.d(53536, new byte[]{58,40,-116,-89,-34})) && !launchToken.startsWith(StrVault.d(53552, new byte[]{69,19,104,-114,106})))) {
                    return "{\"ok\":false,\"status\":\"TOKEN_DENIED\"}";
                }
                String launchCmd =
                        "if [ -f " + TMP_PID + " ]; then P=$(cat " + TMP_PID + " 2>/dev/null); " +
                        "if [ -n \"$P\" ]; then kill -TERM \"$P\" 2>/dev/null; if kill -0 \"$P\" 2>/dev/null; then (sleep 0.15 2>/dev/null || usleep 150000 2>/dev/null || true); fi; kill -0 \"$P\" 2>/dev/null && kill -9 \"$P\" 2>/dev/null; fi; fi; " +
                        StrVault.d(53584, new byte[]{-92,-70,-119,35,-118,-46,79,90,-64,69,67,113,-94,108,-113,50,38,-22,81,59,-113,-39,10,67,66,-49,51,50,-41,-28,-20,103,86,-119,5,-65,-125,122,49,98,-105,-117,78,108,-46,102,-12,-69,-59,-43,14,-79,109,15,1,68,14,-57,111,78,-7,-33,-50,-20,11,63,-43,-77,-126,116,-4,-127,-83,-47,102,-25,-65,-54,13,80}) +
                        "rm -f " + TMP_STAT + " " + TMP_PID + "; " +
                        "printf '%s\\n' " + shQuote(launchToken) + " | " + TMP_BIN + " --daemon --mode=" + cleanMode + libArg;
                String out = ShizukuManager.execCommandOutput(launchCmd);
                if (!out.startsWith("{")) {
                    out = ShizukuManager.execCommandOutput("cat " + TMP_STAT + " 2>/dev/null");
                }
                lastOut = out;
                if (out != null && out.contains("\"LIVE\"")) {
                    activeMode = cleanMode;
                    return out;
                }
                if (attempt == 0) {
                    try { Thread.sleep(250L); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                }
            }
            activeMode = cleanMode;
            return lastOut != null ? lastOut : "";
        }
    }

    static void stopRelay() {
        synchronized (relayLock) {
            activeMode = "";
            if (!ShizukuManager.isPermissionGranted()) return;
            String cmd =
                    "if [ -f " + TMP_PID + " ]; then P=$(cat " + TMP_PID + " 2>/dev/null); " +
                    "if [ -n \"$P\" ]; then kill -TERM \"$P\" 2>/dev/null; if kill -0 \"$P\" 2>/dev/null; then (sleep 0.1 2>/dev/null || usleep 100000 2>/dev/null || true); fi; kill -0 \"$P\" 2>/dev/null && kill -9 \"$P\" 2>/dev/null; fi; fi; " +
                    StrVault.d(53584, new byte[]{-92,-70,-119,35,-118,-46,79,90,-64,69,67,113,-94,108,-113,50,38,-22,81,59,-113,-39,10,67,66,-49,51,50,-41,-28,-20,103,86,-119,5,-65,-125,122,49,98,-105,-117,78,108,-46,102,-12,-69,-59,-43,14,-79,109,15,1,68,14,-57,111,78,-7,-33,-50,-20,11,63,-43,-77,-126,116,-4,-127,-83,-47,102,-25,-65,-54,13,80}) +
                    "rm -f " + TMP_PID + " " + TMP_STAT + ";";
            ShizukuManager.execCommand(cmd);
        }
    }
}
